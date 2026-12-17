package com.kaisar.xposed.godmode.ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/**
 * Miuix 主题（HyperOS 风格）：
 * - 默认浅色；
 * - [dark] 为 true 时用深色配色；
 * - [dynamic] 为 true 时跟随系统壁纸动态取色（Monet）。
 */
@Composable
fun GodModeTheme(
    dark: Boolean = false,
    dynamic: Boolean = false,
    content: @Composable () -> Unit,
) {
    val mode = when {
        dynamic && dark -> ColorSchemeMode.MonetDark
        dynamic -> ColorSchemeMode.MonetLight
        dark -> ColorSchemeMode.Dark
        else -> ColorSchemeMode.Light
    }
    val controller = remember(mode) { ThemeController(colorSchemeMode = mode) }
    MiuixTheme(controller = controller, content = content)
}
