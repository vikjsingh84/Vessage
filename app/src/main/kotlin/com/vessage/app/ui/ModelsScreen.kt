package com.vessage.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vessage.app.AppViewModel
import com.vessage.app.engine.Engine
import com.vessage.app.engine.EngineState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.vessage.app.data.LocalModel
import com.vessage.app.data.Profile
import com.vessage.app.data.fitFor
import com.vessage.app.data.formatBytes

@Composable
fun ModelsScreen(vm: AppViewModel) {
    val t = LocalTokens.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::import) }
    LaunchedEffect(Unit) { vm.refreshModels() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Masthead("Models", "${formatBytes(vm.totalRam)} RAM · ${vm.bigCores} performance cores") }
        item {
            Tile {
                Text("Already have GGUF files?", color = t.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Import them from your phone, or copy them over USB to ${vm.store.dir.absolutePath}",
                    color = t.secondary, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                val progress = vm.importProgress
                if (progress != null) {
                    LinearProgressIndicator(progress = { progress }, color = t.tint, trackColor = t.fill, modifier = Modifier.padding(vertical = 8.dp))
                    Text("Importing ${(progress * 100).toInt()}%", color = t.secondary, fontSize = 13.sp)
                } else {
                    AppButton("Import GGUF", { vm.picking = true; picker.launch(arrayOf("*/*")) }, kind = ButtonKind.Secondary)
                }
            }
        }
        item { Notice(vm.notice) }
        if (vm.models.isEmpty()) item { Empty("No models yet.") }
        items(vm.models, key = { it.file.absolutePath }) { ModelRow(vm, it) }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ModelRow(vm: AppViewModel, m: LocalModel) {
    val t = LocalTokens.current
    val p = vm.profile
    val path = m.file.absolutePath
    val selected = path == p.model || path == p.mmproj
    Tile {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(m.name, color = t.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(formatBytes(m.size))
                    if (m.isProjector) Pill("Vision projector", Tone.Purple)
                    else FitPill(fitFor(m.size, 0, (vm.profiles[path] ?: Profile()).ctxSize ?: 4096, vm.totalRam))
                    if (selected) Pill("In use", Tone.Tint)
                }
            }
            Box(Modifier.width(96.dp)) {
                if (selected && m.isProjector) AppButton("Remove", { vm.clearProjector() }, kind = ButtonKind.Ghost)
                else if (!selected) AppButton(if (m.isProjector) "Use" else "Load", { vm.useModel(m) }, kind = ButtonKind.Secondary)
                else if (!m.isProjector) {
                    val state by Engine.state.collectAsState()
                    if (state is EngineState.Ready || state is EngineState.Loading) AppButton("Unload", { vm.unload() }, kind = ButtonKind.Ghost)
                    else AppButton("Load", { vm.useModel(m) }, kind = ButtonKind.Secondary)
                }
            }
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            if (!m.isProjector) Text("Settings", color = t.tint, fontSize = 14.sp, modifier = Modifier.clickable { vm.editing = path })
            if (!selected) Text("Delete", color = t.accent, fontSize = 14.sp, modifier = Modifier.clickable { vm.deleteModel(m) })
        }
    }
}
