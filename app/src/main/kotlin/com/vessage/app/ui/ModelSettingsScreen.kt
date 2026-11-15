package com.vessage.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vessage.app.AppViewModel
import com.vessage.app.data.Profile
import com.vessage.app.data.command
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.vessage.app.engine.Engine
import com.vessage.app.engine.EngineState
import java.io.File

@Composable
fun ModelSettingsScreen(vm: AppViewModel, path: String) {
    val t = LocalTokens.current
    BackHandler { vm.editing = null }
    val p = vm.profiles[path] ?: Profile(model = path)
    fun set(next: Profile) = vm.updateProfile(next)
    val engine by Engine.state.collectAsState()
    val loaded = (engine as? EngineState.Ready)?.model == File(path).name
    var version by remember { mutableStateOf(0) }
    val projectors = vm.models.filter { it.isProjector }
    val drafts = vm.models.filter { !it.isProjector && it.file.absolutePath != path }

    key(version) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("‹ Models", color = t.tint, fontSize = 17.sp, modifier = Modifier.clickable { vm.editing = null }.padding(vertical = 6.dp))
            Masthead("Model settings")
            Text(File(path).name, color = t.secondary, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (loaded) item { Notice("Unload and load the model again to apply changes.", error = false) }
        item {
            Section("Model") {
                Label("Vision projector (--mmproj)")
                ChipRow {
                    Chip("None", p.mmproj.isBlank()) { set(p.copy(mmproj = "", autoMmproj = false)); if (loaded) vm.load() }
                    projectors.forEach { m -> Chip(m.name, p.mmproj == m.file.absolutePath) { set(p.copy(mmproj = m.file.absolutePath, autoMmproj = true)); if (loaded) vm.load() } }
                }
                Choice("Projector device (--mmproj-device)", listOf("" to "Default", "none" to "CPU"), p.mmprojDevice) { set(p.copy(mmprojDevice = it)) }
                Toggle("Keep projector on CPU (--no-mmproj-offload)", p.noMmprojOffload) { set(p.copy(noMmprojOffload = it)) }
                Toggle("Jinja chat template (--jinja)", p.jinja) { set(p.copy(jinja = it)) }
                TextSetting("Chat template override (--chat-template)", p.chatTemplate) { set(p.copy(chatTemplate = it)) }
                Choice("Load mode (--load-mode)", listOf("" to "Auto", "mmap" to "mmap", "mlock" to "mlock", "none" to "None"), p.loadMode) { set(p.copy(loadMode = it)) }
            }
        }
        item {
            Section("Context") {
                IntSetting("Context size (-c)", p.ctxSize) { set(p.copy(ctxSize = it)) }
                IntSetting("Batch (-b)", p.batch) { set(p.copy(batch = it)) }
                IntSetting("Micro batch (-ub)", p.ubatch) { set(p.copy(ubatch = it)) }
                IntSetting("Parallel slots (-np)", p.parallel) { set(p.copy(parallel = it)) }
                IntSetting("Keep tokens (--keep)", p.keep) { set(p.copy(keep = it)) }
                Toggle("Context shift (--context-shift)", p.contextShift) { set(p.copy(contextShift = it)) }
                IntSetting("Cache reuse (--cache-reuse)", p.cacheReuse) { set(p.copy(cacheReuse = it)) }
                IntSetting("Max reply tokens (-n)", p.nPredict) { set(p.copy(nPredict = it)) }
            }
        }
        item {
            Section("CPU / GPU") {
                IntSetting("Threads (-t)", p.threads, "Auto (${vm.bigCores})") { set(p.copy(threads = it)) }
                IntSetting("Batch threads (-tb)", p.threadsBatch, "Same as threads") { set(p.copy(threadsBatch = it)) }
                Choice("Device (-dev)", listOf("none" to "CPU") + vm.gpuDevices.orEmpty().map { it.first to "GPU (${it.first})" } + ("" to "Auto"), p.device) { set(p.copy(device = it)) }
                Choice("GPU / CPU split", listOf("" to "Off", "layers" to "By layers", "tensor" to "By tensor"), p.split) { set(p.copy(split = it)) }
                if (p.split == "layers") {
                    IntSetting("GPU layers (-ngl)", p.gpuLayers) { set(p.copy(gpuLayers = it)) }
                    IntSetting("MoE layers on CPU (-ncmoe)", p.cpuMoe) { set(p.copy(cpuMoe = it)) }
                    Toggle("All MoE experts on CPU (--cpu-moe)", p.cpuMoeAll) { set(p.copy(cpuMoeAll = it)) }
                }
                if (p.split == "tensor") {
                    IntSetting("GPU layers (-ngl)", p.gpuLayers, "All") { set(p.copy(gpuLayers = it)) }
                    Choice(
                        "Tensors on CPU (-ot)",
                        listOf("blk\\..*\\.ffn_.*=CPU" to "Feed-forward", "\\.ffn_.*_exps\\.=CPU" to "MoE experts", "blk\\..*\\.attn_.*=CPU" to "Attention"),
                        p.overrideTensor,
                    ) { set(p.copy(overrideTensor = it)) }
                    TextSetting("Override tensor (-ot)", p.overrideTensor) { set(p.copy(overrideTensor = it)) }
                }
                Choice("Flash attention (-fa)", listOf("" to "Default", "on" to "On", "off" to "Off", "auto" to "Auto"), p.flashAttn) { set(p.copy(flashAttn = it)) }
            }
        }
        item {
            Section("KV cache") {
                val types = listOf("" to "Default", "f16" to "f16", "q8_0" to "q8_0", "q4_0" to "q4_0")
                Choice("K cache type (-ctk)", types, p.cacheK) { set(p.copy(cacheK = it)) }
                Choice("V cache type (-ctv)", types, p.cacheV) { set(p.copy(cacheV = it)) }
            }
        }
        item {
            Section("Speculative decoding") {
                Label("Type (--spec-type)")
                ChipRow {
                    listOf("" to "None", "draft-mtp" to "MTP", "ngram-mod" to "ngram-mod", "ngram-simple" to "ngram-simple", "ngram-map-k" to "ngram-map-k", "ngram-cache" to "ngram-cache", "draft-simple" to "Draft model")
                        .forEach { (v, l) -> Chip(l, p.specType == v) { set(p.copy(specType = v)) } }
                }
                Label("Draft model (-md)")
                ChipRow {
                    Chip("None", p.draftModel.isBlank()) { set(p.copy(draftModel = "")) }
                    drafts.forEach { m -> Chip(m.name, p.draftModel == m.file.absolutePath) { set(p.copy(draftModel = m.file.absolutePath)) } }
                }
                TextSetting("Max draft tokens (--spec-draft-n-max)", p.draftMax, KeyboardType.Decimal) { set(p.copy(draftMax = it)) }
                TextSetting("Min draft tokens (--spec-draft-n-min)", p.draftMin, KeyboardType.Decimal) { set(p.copy(draftMin = it)) }
            }
        }
        item {
            Section("Sampling") {
                FloatSetting("Temperature (--temp)", p.temp) { set(p.copy(temp = it)) }
                IntSetting("Top K (--top-k)", p.topK) { set(p.copy(topK = it)) }
                FloatSetting("Top P (--top-p)", p.topP) { set(p.copy(topP = it)) }
                FloatSetting("Min P (--min-p)", p.minP) { set(p.copy(minP = it)) }
                FloatSetting("Repeat penalty (--repeat-penalty)", p.repeatPenalty) { set(p.copy(repeatPenalty = it)) }
                IntSetting("Repeat last N (--repeat-last-n)", p.repeatLastN) { set(p.copy(repeatLastN = it)) }
                FloatSetting("Presence penalty (--presence-penalty)", p.presencePenalty) { set(p.copy(presencePenalty = it)) }
                FloatSetting("Frequency penalty (--frequency-penalty)", p.frequencyPenalty) { set(p.copy(frequencyPenalty = it)) }
                IntSetting("Seed (-s)", p.seed) { set(p.copy(seed = it)) }
            }
        }
        item {
            Section("Reasoning") {
                Choice("Reasoning format (--reasoning-format)", listOf("" to "Default", "auto" to "Auto", "deepseek" to "DeepSeek", "none" to "None"), p.reasoningFormat) { set(p.copy(reasoningFormat = it)) }
                IntSetting("Reasoning budget (--reasoning-budget)", p.reasoningBudget) { set(p.copy(reasoningBudget = it)) }
            }
        }
        item {
            Section("Extra arguments") {
                TextSetting("Any other llama-server flags", p.extraArgs) { set(p.copy(extraArgs = it)) }
            }
        }
        item {
            val clipboard = LocalClipboardManager.current
            var pasted by remember { mutableStateOf("") }
            var bad by remember { mutableStateOf(false) }
            Section("Command line") {
                Label("Paste a llama-server command to fill in all settings above")
                Field(pasted, { pasted = it; bad = false }, placeholder = "llama serve -m … -c 131072 …", invalid = bad)
                AppButton("Apply command", { if (vm.applyCommand(pasted)) { pasted = ""; version++ } else bad = true }, kind = ButtonKind.Secondary, enabled = pasted.isNotBlank())
                AppButton("Copy current settings as command", { clipboard.setText(AnnotatedString(p.command())) }, kind = ButtonKind.Ghost)
            }
        }
        item { AppButton("Reset to recommended defaults", { set(Profile(model = path, mmproj = p.mmproj)); version++ }, kind = ButtonKind.Danger) }
    }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Tile {
        SectionTitle(title)
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = LocalTokens.current.secondary, fontSize = 14.sp)
}

@Composable
private fun Choice(label: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label(label)
        Segmented(options, selected, onSelect)
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, color = LocalTokens.current.label, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Segmented(listOf("off" to "Off", "on" to "On"), if (value) "on" else "off", { onChange(it == "on") }, Modifier.weight(.6f))
    }
}

@Composable
private fun TextSetting(label: String, value: String, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    Field(value, onChange, label = label, placeholder = "Default", keyboard = keyboard)
}

@Composable
private fun IntSetting(label: String, value: Int?, hint: String = "Default", onChange: (Int?) -> Unit) {
    var text by remember { mutableStateOf(value?.toString().orEmpty()) }
    val bad = text.isNotBlank() && text.trim().toIntOrNull() == null
    Field(
        text, { text = it; if (it.isBlank()) onChange(null) else it.trim().toIntOrNull()?.let(onChange) },
        label = label, placeholder = hint, keyboard = KeyboardType.Number, invalid = bad,
    )
}

@Composable
private fun FloatSetting(label: String, value: Float?, onChange: (Float?) -> Unit) {
    var text by remember { mutableStateOf(value?.toString().orEmpty()) }
    val bad = text.isNotBlank() && text.trim().toFloatOrNull() == null
    Field(
        text, { text = it; if (it.isBlank()) onChange(null) else it.trim().toFloatOrNull()?.let(onChange) },
        label = label, placeholder = "Default", keyboard = KeyboardType.Decimal, invalid = bad,
    )
}
