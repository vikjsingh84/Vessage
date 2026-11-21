param([switch]$NoUpdate, [switch]$Clean)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$src = Join-Path $root 'llama.cpp'
$out = Join-Path $root 'build-android'
$jni = Join-Path $root 'app\src\main\jniLibs\arm64-v8a'

$sdk = (Get-Content "$root\local.properties" | Where-Object { $_ -like 'sdk.dir=*' }) -replace '^sdk.dir=', '' -replace '\\\\', '\' -replace '/', '\'
$ndk = Get-ChildItem (Join-Path $sdk 'ndk') -Directory | Sort-Object { [version]$_.Name } | Select-Object -Last 1
$cmakeDir = Get-ChildItem (Join-Path $sdk 'cmake') -Directory | Sort-Object { [version]$_.Name } | Select-Object -Last 1
$cmake = Join-Path $cmakeDir.FullName 'bin\cmake.exe'
$ninja = Join-Path $cmakeDir.FullName 'bin\ninja.exe'

if (-not (Test-Path $src)) {
    git clone --depth 1 https://github.com/ggml-org/llama.cpp.git $src
    if ($LASTEXITCODE -ne 0) { throw "llama.cpp clone failed" }
} elseif (-not $NoUpdate) {
    git -C $src fetch --depth 1 origin master
    git -C $src reset --hard FETCH_HEAD
    if ($LASTEXITCODE -ne 0) { throw "llama.cpp update failed" }
}

if ($Clean -and (Test-Path $out)) { Remove-Item $out -Recurse -Force }
$bin = Join-Path $out 'bin'
if (Test-Path $bin) { Get-ChildItem $bin -Filter '*.so' | Remove-Item -Force }

& $cmake -S $src -B $out -G Ninja "-DCMAKE_MAKE_PROGRAM=$ninja" `
    "-DCMAKE_TOOLCHAIN_FILE=$($ndk.FullName)\build\cmake\android.toolchain.cmake" `
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_shared -DCMAKE_BUILD_TYPE=Release `
    -DBUILD_SHARED_LIBS=ON -DGGML_BACKEND_DL=ON -DGGML_CPU_ALL_VARIANTS=ON `
    -DGGML_VULKAN=OFF -DCMAKE_CXX_FLAGS= `
    -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF -DLLAMA_OPENSSL=OFF `
    -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_APP=OFF `
    '-DCMAKE_EXE_LINKER_FLAGS=-Wl,-rpath,$ORIGIN'
if ($LASTEXITCODE -ne 0) { throw "CMake configure failed" }

& $cmake --build $out --config Release --target llama-server -j $env:NUMBER_OF_PROCESSORS
if ($LASTEXITCODE -ne 0) { throw "Native build failed" }

if (Test-Path $jni) { Get-ChildItem $jni | Remove-Item -Force }
New-Item -ItemType Directory -Force $jni | Out-Null
Get-ChildItem (Join-Path $out 'bin') -Filter '*.so' | Copy-Item -Destination $jni
Copy-Item (Join-Path $out 'bin\llama-server') (Join-Path $jni 'libllama-server.so')
Copy-Item (Join-Path $ndk.FullName 'toolchains\llvm\prebuilt\windows-x86_64\sysroot\usr\lib\aarch64-linux-android\libc++_shared.so') $jni
$gpu = Get-ChildItem $jni -Filter 'libggml-*.so' | Where-Object { $_.Name -notmatch '^libggml-(base|cpu)' }
if ($gpu) { throw "Unexpected GPU backend libraries: $($gpu.Name -join ', ')" }

$strip = Join-Path $ndk.FullName 'toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-strip.exe'
Get-ChildItem $jni -Filter '*.so' | ForEach-Object { & $strip --strip-unneeded $_.FullName }

$build = (git -C $src describe --tags --always) 2>$null
Set-Content (Join-Path $root 'app\src\main\assets\llama-build.txt') $build -NoNewline
Write-Host "llama.cpp $build -> $jni" -ForegroundColor Green
