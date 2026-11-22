package com.vessage.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vessage.app.AppViewModel
import com.vessage.app.Tab
import com.vessage.app.R
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource

@Composable
fun VessageApp(vm: AppViewModel, onDark: (Boolean) -> Unit) {
    val dark = resolveDark(vm.theme)
    var splash by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(1500); splash = false }
    SideEffect { onDark(splash || dark) }
    if (splash) { VessageTheme(true) { Backdrop { Splash() } }; return }
    VessageTheme(dark) {
        Backdrop {
            val insets = WindowInsets.systemBars.union(WindowInsets.ime)
            Column(Modifier.fillMaxSize().windowInsetsPadding(insets)) {
                BackHandler(enabled = vm.editing == null && vm.tab != Tab.Chat) { vm.tab = Tab.Chat }
                Box(Modifier.weight(1f)) {
                    val edit = vm.editing
                    if (edit != null) ModelSettingsScreen(vm, edit) else
                    when (vm.tab) {
                        Tab.Chat -> ChatScreen(vm)
                        Tab.Chats -> ChatsScreen(vm)
                        Tab.Hub -> HubScreen(vm)
                        Tab.Models -> ModelsScreen(vm)
                        Tab.Settings -> SettingsScreen(vm)
                    }
                    Menu(vm, Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun Menu(vm: AppViewModel, modifier: Modifier) {
    val t = LocalTokens.current
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(t.material).clickable { open = true },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Menu, "Menu", tint = t.label, modifier = Modifier.size(24.dp)) }
        DropdownMenu(open, { open = false }, containerColor = t.material) {
            MenuItem("New chat", Icons.Filled.Add) { open = false; vm.newChat() }
            MenuItem("Incognito chat", Icons.Filled.Lock) { open = false; vm.newChat(isIncognito = true) }
            MenuItem("Hub", Icons.Filled.Search) { open = false; vm.tab = Tab.Hub }
            MenuItem("Models", Icons.Filled.List) { open = false; vm.tab = Tab.Models }
            MenuItem("Settings", Icons.Filled.Settings) { open = false; vm.tab = Tab.Settings }
            if (vm.chats.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = t.separator)
                Text("Recent chats", color = t.secondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                vm.chats.take(10).forEach { c ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                c.title, color = if (c.id == vm.chatId) t.tint else t.label, fontSize = 15.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp),
                            )
                        },
                        onClick = { open = false; vm.openChat(c.id) },
                    )
                }
                if (vm.chats.size > 10) MenuItem("All chats (${vm.chats.size})", Icons.Filled.DateRange) { open = false; vm.tab = Tab.Chats }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    val t = LocalTokens.current
    DropdownMenuItem(
        text = { Text(label, color = t.label, fontSize = 16.sp) },
        leadingIcon = { Icon(icon, label, tint = t.tint) },
        onClick = onClick,
    )
}

@Composable
private fun Splash() {
    val t = LocalTokens.current
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars).padding(bottom = 48.dp)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(120.dp).clip(CircleShape)) {
                Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.fillMaxSize())
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
            }
            Text("Vessage", color = t.label, fontSize = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.2).sp, modifier = Modifier.padding(top = 20.dp))
        }
    }
}
