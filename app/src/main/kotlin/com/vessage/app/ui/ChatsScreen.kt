package com.vessage.app.ui

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vessage.app.AppViewModel
import com.vessage.app.data.ChatSummary

@Composable
fun ChatsScreen(vm: AppViewModel) {
    val t = LocalTokens.current
    var confirm by remember { mutableStateOf<ChatSummary?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Masthead("Chats", "Saved on this phone only. Incognito chats are never saved.") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppButton("New chat", { vm.newChat() }, Modifier.weight(1f))
                AppButton("Incognito", { vm.newChat(isIncognito = true) }, Modifier.weight(1f), kind = ButtonKind.Ghost)
            }
        }
        item { Notice(vm.notice) }
        if (vm.chats.isEmpty()) item { Empty("No saved chats yet.") }
        items(vm.chats, key = { it.id }) { c ->
            Tile(onClick = { vm.openChat(c.id) }, padding = PaddingValues(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(c.title, color = t.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (System.currentTimeMillis() - c.updated < DateUtils.MINUTE_IN_MILLIS) "Just now" else DateUtils.getRelativeTimeSpanString(c.updated).toString(), color = t.secondary, fontSize = 13.sp)
                            if (c.id == vm.chatId) Pill("Open", Tone.Tint)
                        }
                        if (c.model.isNotBlank()) Text(c.model, color = t.tertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(
                        Icons.Filled.Delete, "Delete chat", tint = t.accent,
                        modifier = Modifier.clickable { confirm = c }.padding(12.dp).size(22.dp),
                    )
                }
            }
        }
        if (vm.chats.isNotEmpty()) item {
            AppButton("Delete all chats", { confirmAll = true }, Modifier.padding(top = 8.dp), kind = ButtonKind.Danger)
        }
    }
    confirm?.let { c ->
        Confirm("Delete chat?", "\"${c.title}\" will be removed from this phone.", { vm.deleteChat(c.id); confirm = null }, { confirm = null })
    }
    if (confirmAll) {
        Confirm("Delete all chats?", "All ${vm.chats.size} saved chats will be removed from this phone.", { vm.deleteAllChats(); confirmAll = false }, { confirmAll = false })
    }
}

@Composable
private fun Confirm(title: String, text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val t = LocalTokens.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = t.material,
        title = { Text(title, color = t.label) },
        text = { Text(text, color = t.secondary) },
        confirmButton = { TextButton(onConfirm) { Text("Delete", color = t.accent) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = t.tint) } },
    )
}
