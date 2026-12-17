package com.kaisar.xposed.godmode.ui.compose

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * LSPosed 管理器深链（兜底入口）：
 * 正常路径下作用域由 libxposed 102 的 IXposedService.requestScope/getScope 完成，
 * 这里仅在 XposedService 尚未连接时打开管理器里本模块的页面（module://<pkg>:<userId>）。
 */
object LspScope {

    private const val MANAGER_PACKAGE = "org.lsposed.manager"

    fun openModuleScopePage(context: Context, modulePackage: String, userId: Int = 0): Boolean {
        val deep = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("module://$modulePackage:$userId"),
        ).apply {
            setPackage(MANAGER_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(deep)
            return true
        } catch (_: Throwable) {
            // fallthrough
        }
        try {
            val launch = context.packageManager.getLaunchIntentForPackage(MANAGER_PACKAGE) ?: return false
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            return true
        } catch (_: Throwable) {
            return false
        }
    }
}
