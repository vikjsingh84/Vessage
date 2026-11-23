package com.vessage.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vessage.app.AppViewModel
import androidx.compose.runtime.remember
import com.vessage.app.data.HubFile
import com.vessage.app.data.HubModel
import com.vessage.app.data.Profile
import com.vessage.app.data.fitFor
import com.vessage.app.data.formatBytes
import java.io.File

@Composable
fun HubScreen(vm: AppViewModel) {
    val t = LocalTokens.current
    val open = vm.hubModel
    BackHandler(enabled = open != null) { vm.closeHubModel() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (open == null) {
            item { Masthead("Hub", "Search Hugging Face for GGUF models") }
            item {
                Tile {
                    Field(vm.hubQuery, { vm.hubQuery = it }, label = "Search", placeholder = "qwen, llama, gemma…")
                    Box(Modifier.padding(top = 12.dp)) { AppButton("Search", { vm.searchHub() }, enabled = !vm.hubBusy && vm.hubQuery.isNotBlank()) }
                }
            }
            item { Notice(vm.notice, error = !vm.notice.startsWith("Downloaded")) }
            if (vm.hubBusy) item { Loading() }
            items(vm.hubResults, key = { it.id }) { ResultRow(vm, it) }
        } else {
            item {
                Text("‹ Results", color = t.tint, fontSize = 17.sp, modifier = Modifier.clickable { vm.closeHubModel() }.padding(vertical = 6.dp))
                Masthead(open.id.substringAfter('/'), open.id.substringBefore('/'))
            }
            item { Notice(vm.notice, error = !vm.notice.startsWith("Downloaded")) }
            if (vm.downloadName != null) item { DownloadBar(vm) }
            if (vm.hubBusy) item { Loading() }
            items(vm.hubFiles, key = { it.name }) { FileRow(vm, it) }
        }
    }
}

@Composable
private fun ResultRow(vm: AppViewModel, m: HubModel) {
    val t = LocalTokens.current
    Tile(onClick = { vm.openHubModel(m) }) {
        Text(m.id.substringAfter('/'), color = t.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(m.id.substringBefore('/'), color = t.secondary, fontSize = 13.sp)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("${compact(m.downloads)} downloads")
            Pill("${compact(m.likes)} likes")
        }
    }
}

@Composable
private fun DownloadBar(vm: AppViewModel) {
    val t = LocalTokens.current
    Tile {
        Text("Downloading ${vm.downloadName?.substringAfterLast('/')}", color = t.label, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val total = vm.downloadTotal.coerceAtLeast(1)
        LinearProgressIndicator(progress = { vm.downloadDone / total.toFloat() }, color = t.tint, trackColor = t.fill, modifier = Modifier.padding(vertical = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${formatBytes(vm.downloadDone)} of ${formatBytes(vm.downloadTotal)}", color = t.secondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Box(Modifier.width(104.dp)) { AppButton("Cancel", { vm.cancelDownload() }, kind = ButtonKind.Ghost) }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun FileRow(vm: AppViewModel, f: HubFile) {
    val t = LocalTokens.current
    val local = remember(vm.models) { vm.models.flatMap { m -> m.parts.map { it.name } }.toSet() }
    val have = f.parts.all { p -> p.path.substringAfterLast('/') in local }
    val ctx = (vm.profile.takeIf { it.model.isNotBlank() } ?: Profile()).ctxSize ?: 5120
    Tile {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(File(f.name).name, color = t.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(formatBytes(f.size))
                    if (f.parts.size > 1) Pill("${f.parts.size} parts")
                    if (f.isProjector) Pill("Vision projector", Tone.Purple)
                    else FitPill(fitFor(f.size, 0, ctx, vm.totalRam), "Fits your phone")
                    if (have) Pill("Downloaded", Tone.Tint)
                }
            }
            Box(Modifier.width(104.dp)) {
                if (!have) AppButton("Download", { vm.download(f) }, kind = ButtonKind.Secondary, enabled = vm.downloadName == null)
            }
        }
    }
}

private fun compact(n: Long): String = when {
    n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0)
    n >= 1_000 -> "%.1fK".format(n / 1_000.0)
    else -> n.toString()
}
