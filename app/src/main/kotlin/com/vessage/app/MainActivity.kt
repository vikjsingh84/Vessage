package com.vessage.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.vessage.app.ui.VessageApp

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    private fun applyBars(dark: Boolean) {
        val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION") val screen = windowManager.defaultDisplay
        val mode = screen.supportedModes
            .filter { it.physicalWidth == screen.mode.physicalWidth && it.physicalHeight == screen.mode.physicalHeight }
            .minByOrNull { kotlin.math.abs(it.refreshRate - 60f) }
        window.attributes = window.attributes.apply {
            preferredRefreshRate = 60f
            if (mode != null) preferredDisplayModeId = mode.modeId
        }
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        setContent { VessageApp(vm, onDark = ::applyBars) }
    }

    override fun onResume() {
        super.onResume()
        vm.picking = false
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.leftApp()
    }
}
