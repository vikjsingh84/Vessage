package com.vessage.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vessage.app.AppViewModel
import com.vessage.app.Message
import com.vessage.app.Tab
import com.vessage.app.data.ImageCodec
import com.vessage.app.data.RemoteModel
import com.vessage.app.engine.Engine
import com.vessage.app.engine.EngineState
import java.io.File

@Composable
fun ChatScreen(vm: AppViewModel) {
    val t = LocalTokens.current
    val state by Engine.state.collectAsState()
    val list = rememberLazyListState()
    val last = vm.messages.lastOrNull()
    LaunchedEffect(vm.messages.size, last?.content?.length, last?.thinking?.length) {
        if (vm.messages.isNotEmpty()) list.scrollToItem(vm.messages.size - 1, Int.MAX_VALUE)
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Chat", color = t.label, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.2).sp)
                if (vm.incognito) Pill("Incognito", Tone.Purple, Modifier.padding(start = 10.dp))
            }
            val server = vm.remote
            if (server != null) ServerBar(vm, server) else EngineBar(vm, state)
            if (server == null && vm.activeModel.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Thinking", color = t.secondary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Segmented(
                        listOf("off" to "Off", "on" to "On"),
                        if (vm.profile.effort == "off") "off" else "on", { vm.setThinkingOn(it == "on") }, Modifier.width(140.dp),
                        enabled = !vm.generating && state !is EngineState.Loading,
                    )
                }
            }
            Notice(vm.notice)
        }
        if (vm.messages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Empty(
                    when {
                        vm.remote == null && state !is EngineState.Ready -> "Load a model to start chatting."
                        vm.incognito -> "Incognito chat. Nothing here is saved."
                        else -> "Ask anything."
                    },
                )
            }
        } else {
            LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(vm.messages) { Bubble(it) }
            }
        }
        Composer(vm, enabled = vm.remote != null || (state as? EngineState.Ready)?.model == vm.profile.model.let { File(it).name })
    }
}

@Composable
private fun ServerBar(vm: AppViewModel, server: RemoteModel) {
    val t = LocalTokens.current
    Tile(padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(server.label, color = t.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { vm.tab = Tab.Models })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill("Server", Tone.Purple)
                    Text(server.host, color = t.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.width(104.dp)) { AppButton("Disconnect", { vm.stopRemote() }, kind = ButtonKind.Ghost) }
        }
    }
}

@Composable
private fun EngineBar(vm: AppViewModel, engine: EngineState) {
    val t = LocalTokens.current
    val model = vm.profile.model.takeIf { it.isNotBlank() }?.let { File(it).name } ?: "No model selected"
    val state = when {
        engine is EngineState.Ready && engine.model != model -> EngineState.Stopped
        engine is EngineState.Loading && engine.model != model -> EngineState.Stopped
        else -> engine
    }
    Tile(padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(model, color = t.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable(enabled = vm.activeModel.isNotBlank()) { vm.editing = vm.activeModel })
                when (state) {
                    EngineState.Stopped -> Pill("Not loaded")
                    is EngineState.Loading -> Pill("Loading", Tone.Amber)
                    is EngineState.Ready -> Pill("Ready", Tone.Green)
                    is EngineState.Failed -> Text(state.message, color = t.accent, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    is EngineState.Unloaded -> Text(state.reason, color = t.secondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.width(104.dp)) {
                when (state) {
                    EngineState.Stopped, is EngineState.Failed, is EngineState.Unloaded -> AppButton("Load", { vm.load() })
                    is EngineState.Loading -> AppButton("Cancel", { vm.unload() }, kind = ButtonKind.Ghost)
                    is EngineState.Ready -> AppButton("Unload", { vm.unload() }, kind = ButtonKind.Danger)
                }
            }
        }
    }
}

@Composable
private fun Bubble(m: Message) {
    val t = LocalTokens.current
    val mine = m.role == "user"
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        if (m.thinking.isNotEmpty()) Thinking(m.thinking, done = m.content.isNotEmpty())
        if (m.images.isNotEmpty()) Row(Modifier.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            m.images.forEach { Thumbnail(it, 120.dp, 14.dp) }
        }
        if (m.content.isNotEmpty() || (m.thinking.isEmpty() && m.images.isEmpty())) {
            SelectionContainer {
                val shown = remember(m.content, mine) {
                    if (mine || m.content.isEmpty()) AnnotatedString(m.content.ifEmpty { "…" }) else renderMarkdown(m.content, t.tint, t.fill)
                }
                Text(
                    shown,
                    color = if (mine) t.onTint else t.label,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (mine) t.tint else t.material)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        if (m.stats.isNotEmpty()) Text(m.stats, color = t.tertiary, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp, start = 6.dp))
    }
}

@Composable
private fun Thumbnail(b64: String, size: Dp, corner: Dp) {
    val bmp = remember(b64) { ImageCodec.decode(b64)?.asImageBitmap() } ?: return
    Image(bmp, null, Modifier.size(size).clip(RoundedCornerShape(corner)), contentScale = ContentScale.Crop)
}

@Composable
private fun Thinking(text: String, done: Boolean) {
    val t = LocalTokens.current
    val scroll = rememberScrollState()
    LaunchedEffect(text.length) { scroll.scrollTo(scroll.maxValue) }
    Column(
        Modifier
            .widthIn(max = 320.dp)
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(t.fill)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(if (done) "Thought" else "Thinking…", color = t.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(
            text.trim(), color = t.secondary, fontSize = 14.sp, lineHeight = 20.sp,
            modifier = Modifier.padding(top = 6.dp).height(60.dp).verticalScroll(scroll),
        )
    }
}

@Composable
private fun Composer(vm: AppViewModel, enabled: Boolean) {
    val t = LocalTokens.current
    val text = vm.draft
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let(vm::addImage) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (vm.pendingImages.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            vm.pendingImages.toList().forEach { b64 ->
                Box {
                    Thumbnail(b64, 64.dp, 12.dp)
                    Box(
                        Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(t.fillStrong).clickable { vm.pendingImages.remove(b64) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Close, "Remove image", tint = t.onTint, modifier = Modifier.size(14.dp)) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(t.material).clickable(enabled = enabled) { vm.picking = true; picker.launch("image/*") },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Add, "Attach image", tint = if (enabled) t.tint else t.tertiary, modifier = Modifier.size(22.dp)) }
            Box(
                Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(t.material).padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (text.isEmpty()) Text(if (enabled) "Message" else "Load a model first", color = t.tertiary, fontSize = 16.sp)
                BasicTextField(
                    value = text, onValueChange = { vm.draft = it }, enabled = enabled,
                    textStyle = TextStyle(color = t.label, fontSize = 16.sp), cursorBrush = SolidColor(t.tint),
                    maxLines = 6, modifier = Modifier.fillMaxWidth(),
                )
            }
            val busy = vm.generating
            val ready = text.isNotBlank() || vm.pendingImages.isNotEmpty()
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(if (enabled && (busy || ready)) t.tint else t.fillStrong)
                    .clickable(enabled = enabled) { if (busy) vm.stopGenerating() else vm.send() },
                contentAlignment = Alignment.Center,
            ) { Icon(if (busy) Icons.Filled.Close else Icons.AutoMirrored.Filled.Send, if (busy) "Stop" else "Send", tint = t.onTint, modifier = Modifier.size(20.dp)) }
        }
    }
}
