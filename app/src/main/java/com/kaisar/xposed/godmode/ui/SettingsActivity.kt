package com.kaisar.xposed.godmode.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.kaisar.xposed.godmode.R
import com.kaisar.xposed.godmode.engine.core.PlatformCapabilities
import com.kaisar.xposed.godmode.ui.compose.GodModeApp

/**
 * 设置界面入口：纯 Miuix (Compose) 实现。
 *
 * 原先的 AppCompatActivity + PreferenceFragment + Navigation 结构已整体替换为
 * 单 Activity + Compose 状态导航，业务数据仍通过 [com.kaisar.xposed.godmode.ui.model.SharedViewModel]
 * 与规则服务交互。
 */
class SettingsActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            startNotificationService()
            if (!granted) {
                Toast.makeText(this, R.string.notification_permission_denied, Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { GodModeApp() }
    }

    override fun onStart() {
        super.onStart()
        requestNotificationPermission()
    }

    private fun requestNotificationPermission() {
        if (PlatformCapabilities.canRequestNotificationPermission()) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        startNotificationService()
    }

    private fun startNotificationService() {
        EditModeController.startNotificationService(this)
    }
}
