package com.vessage.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vessage.app.AppViewModel
import com.vessage.app.data.ChatSummary

val PinIcon: ImageVector by lazy {
    ImageVector.Builder("Pin", 24.dp, 24.dp, 24f, 24f).addPath(
        addPathNodes("M16,9V4h1c0.55,0 1,-0.45 1,-1s-0.45,-1 -1,-1H7C6.45,2 6,2.45 6,3s0.45,1 1,1h1v5c0,1.66 -1.34,3 -3,3v2h5.97v7l1,1l1,-1v-7H19v-2C17.34,12 16,10.66 16,9z"),
        fill = SolidColor(Color.Black),
    ).build()
}

@Composable
fun ChatActions(vm: AppViewModel, chat: ChatSummary, modifier: Modifier = Modifier) {
    val t = LocalTokens.current
    var open by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Box(modifier) {
        Icon(
            Icons.Filled.MoreVert, "Chat options", tint = t.label,
            modifier = Modifier.clip(CircleShape).clickable { open = true }.padding(10.dp).size(24.dp),
        )
        DropdownMenu(open, { open = false }, containerColor = t.material) {
            Action(if (chat.pinned) "Unpin" else "Pin", PinIcon, t.label) { open = false; vm.togglePin(chat.id) }
            Action("Rename", Icons.Filled.Edit, t.label) { open = false; renaming = true }
            Action("Delete", Icons.Filled.Delete, t.accent) { open = false; deleting = true }
        }
    }
    if (renaming) {
        var name by remember { mutableStateOf(chat.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            containerColor = t.material,
            title = { Text("Rename chat", color = t.label) },
            text = { Field(name, { name = it }, placeholder = "Chat name") },
            confirmButton = {
                TextButton({ vm.renameChat(chat.id, name); renaming = false }, enabled = name.isNotBlank()) {
                    Text("Save", color = if (name.isNotBlank()) t.tint else t.tertiary)
                }
            },
            dismissButton = { TextButton({ renaming = false }) { Text("Cancel", color = t.secondary) } },
        )
    }
    if (deleting) {
        ConfirmDelete("Delete chat?", "\"${chat.title}\" will be removed from this phone.", { vm.deleteChat(chat.id); deleting = false }, { deleting = false })
    }
}

@Composable
private fun Action(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, color = color, fontSize = 16.sp) },
        leadingIcon = { Icon(icon, label, tint = color) },
        onClick = onClick,
    )
}

@Composable
fun ConfirmDelete(title: String, text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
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
