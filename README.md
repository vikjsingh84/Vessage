# Vessage

[![license](https://img.shields.io/badge/license-MIT%20%2B%20Commercial-blue.svg)](#license)

Run large language models privately on your Android phone. Vessage bundles
[llama.cpp](https://github.com/ggml-org/llama.cpp) and runs GGUF models on the device, with
Vulkan GPU acceleration and a CPU fallback.

## Features

- **Chat** with local GGUF models, with markdown rendering, links and a system prompt.
- **Images**: send photos to vision models. Vision projectors (`mmproj`) are linked to their
  model automatically by embedding size.
- **Thinking**: turn reasoning on or off for models that support it.
- **Web search**: optional online search tools the model can use during a chat.
- **Model hub**: browse and download GGUF models from Hugging Face, with verified and
  resumable downloads in the background. Split models are grouped together.
- **Your own models**: load GGUF files you already have from any folder on the phone.
- **Per-model settings**: device (Vulkan GPU or CPU), GPU/CPU split, context, sampling,
  KV cache type, speculative decoding (MTP with an n-gram fallback, or a draft model) and
  extra llama-server arguments.
- **OpenAI-compatible server**: other devices on your network can use the loaded model
  through `http://<phone-ip>:8080/v1`, with an optional API key.
- Unloads the model when idle or when you leave the app.

## Requirements

- An Android 10 (API 29) or newer phone with a 64-bit ARM CPU (`arm64-v8a`).
- Enough free RAM for the model you load.

## Building

Requires JDK 17, the Android SDK with an NDK and CMake (path in `local.properties` as
`sdk.dir=...`), and Visual Studio Build Tools with "Desktop development with C++" for the
Vulkan shader build.

Build llama.cpp for Android (clones llama.cpp and the Vulkan headers on the first run):

```powershell
./build-native.ps1             # update llama.cpp and build
./build-native.ps1 -NoUpdate   # build without updating
./build-native.ps1 -Clean      # clean native build
```

Build the app and copy the APKs to `dist/`:

```powershell
./build.ps1
```

### Signing

To sign release builds with your own key, create `keystore.properties` in the project root:

```
storeFile=vessage.jks
storePassword=...
keyAlias=...
keyPassword=...
```

## Attribution

Vessage uses [llama.cpp](https://github.com/ggml-org/llama.cpp) (MIT License). Models are
downloaded from [Hugging Face](https://huggingface.co) and keep their own licenses.

## License

Vessage is dual licensed:

- **[MIT License](LICENSE)**: free for personal, open source and commercial use, with
  attribution and no warranty.
- **[Commercial License](COMMERCIAL-LICENSE.md)**: for use without attribution, with
  warranty, support or custom terms.

Contributions are accepted under the MIT License.
