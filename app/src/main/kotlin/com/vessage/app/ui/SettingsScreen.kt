package com.vessage.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vessage.app.AppViewModel
import com.vessage.app.data.Device
import com.vessage.app.data.formatBytes
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val t = LocalTokens.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Masthead("Settings") }
        item {
            Tile {
                SectionTitle("Appearance")
                Segmented(listOf("system" to "System", "light" to "Light", "dark" to "Dark"), vm.theme, vm::changeTheme)
            }
        }
        item {
            Tile {
                SectionTitle("Power and memory")
                Text("Unload the model when idle", color = t.secondary, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                Segmented(
                    listOf("0" to "Never", "5" to "5 min", "10" to "10 min", "30" to "30 min"),
                    vm.unloadIdle.toString(), { vm.changeUnloadIdle(it.toInt()) },
                )
                Text("Unload when leaving the app", color = t.secondary, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                Segmented(
                    listOf("off" to "Off", "on" to "On"),
                    if (vm.unloadBackground) "on" else "off", { vm.changeUnloadBackground(it == "on") },
                )
                Text(
                    "Unloading stops the engine, frees its memory and lets the phone cool down.",
                    color = t.tertiary, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
        item {
            Tile {
                SectionTitle("Server")
                Text("Let other devices on your network use the loaded model through the OpenAI-compatible API.", color = t.secondary, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                Segmented(
                    listOf("local" to "This phone only", "network" to "Network"),
                    if (vm.serverExpose) "network" else "local", { vm.changeServerExpose(it == "network") },
                )
                var port by remember { mutableStateOf(vm.serverPort.toString()) }
                Box(Modifier.padding(top = 12.dp)) {
                    Field(
                        port, { port = it; it.trim().toIntOrNull()?.takeIf { n -> n in 1024..65535 }?.let(vm::changeServerPort) },
                        label = "Port", placeholder = "8080", keyboard = KeyboardType.Number,
                        invalid = port.trim().toIntOrNull()?.let { it !in 1024..65535 } ?: true,
                    )
                }
                Box(Modifier.padding(top = 12.dp)) {
                    Field(vm.apiKey, vm::changeApiKey, label = "API key", placeholder = "Optional")
                }
                Text(
                    if (vm.serverExpose) "Address: http://${Device.localAddress() ?: "this phone's IP"}:${vm.serverPort}/v1" else "Address: http://127.0.0.1:${vm.serverPort}/v1",
                    color = t.tertiary, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp),
                )
                Text("Changes apply the next time you load a model.", color = t.tertiary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        item {
            val context = LocalContext.current
            Tile {
                SectionTitle("Model storage")
                Segmented(
                    listOf("app" to "App storage", "phone" to "Phone folder"),
                    if (vm.modelsDir.isBlank()) "app" else "phone",
                    { vm.changeModelsDir(if (it == "app") "" else PHONE_DIR) },
                )
                var path by remember(vm.modelsDir) { mutableStateOf(vm.modelsDir) }
                if (vm.modelsDir.isNotBlank()) Box(Modifier.padding(top = 12.dp)) {
                    Field(path, { path = it }, label = "Folder", placeholder = PHONE_DIR)
                }
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                    val doc = uri?.let { DocumentsContract.getTreeDocumentId(it) } ?: return@rememberLauncherForActivityResult
                    val volume = doc.substringBefore(':')
                    val rel = doc.substringAfter(':', "")
                    val root = if (volume == "primary") Environment.getExternalStorageDirectory().absolutePath else "/storage/$volume"
                    vm.changeModelsDir(if (rel.isBlank()) root else "$root/$rel")
                }
                Box(Modifier.padding(top = 12.dp)) {
                    AppButton("Browse folder", { vm.picking = true; picker.launch(null) }, kind = ButtonKind.Secondary)
                }
                if (vm.modelsDir.isNotBlank() && path.isNotBlank() && path != vm.modelsDir) Box(Modifier.padding(top = 12.dp)) {
                    AppButton("Use this folder", { vm.changeModelsDir(path) }, kind = ButtonKind.Secondary)
                }
                Text("Models are read from ${vm.store.dir.absolutePath}", color = t.tertiary, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                if (vm.modelsDir.isNotBlank() && Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
                    Text("Folders outside the app need access to all files.", color = t.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))
                    AppButton("Allow access", {
                        vm.picking = true
                        context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")))
                    }, kind = ButtonKind.Secondary)
                }
            }
        }
        item {
            Tile {
                SectionTitle("Chat")
                Field(vm.systemPrompt, { vm.systemPrompt = it }, label = "System prompt", placeholder = "Optional")
            }
        }
        item {
            Tile {
                SectionTitle("About")
                Wire("Engine", "llama.cpp ${vm.llamaBuild}".trim())
                Wire("Memory", formatBytes(vm.totalRam))
                Wire("Performance cores", vm.bigCores.toString())
                Text("Vessage 0.1.0", color = t.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
private const val PHONE_DIR = "/storage/emulated/0/Vessage/models"
