package com.kaisar.xposed.godmode.ui.compose

import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.preference.PreferenceManager
import com.kaisar.xposed.godmode.BuildConfig
import com.kaisar.xposed.godmode.CrashHandler
import com.kaisar.xposed.godmode.GodModeApplication
import com.kaisar.xposed.godmode.R
import com.kaisar.xposed.godmode.ipc.LibXposedScope
import com.kaisar.xposed.godmode.ipc.RuleServiceContract
import com.kaisar.xposed.godmode.ipc.ServiceConnection
import com.kaisar.xposed.godmode.rule.ActRules
import com.kaisar.xposed.godmode.rule.RuleRecord
import com.kaisar.xposed.godmode.ui.EditModeController
import com.kaisar.xposed.godmode.ui.model.SharedViewModel
import com.kaisar.xposed.godmode.util.Clipboard
import com.kaisar.xposed.godmode.util.TaskExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils
import io.github.libxposed.service.XposedService

/** 页面共享宿主：数据 + 导航 + 反馈入口。标 @Stable 让子页面跳过无谓重组。 */
@androidx.compose.runtime.Stable
class AppHost(
    val vm: SharedViewModel,
    val context: Context,
    val snackbarHostState: SnackbarHostState,
    val showMessage: (String) -> Unit,
    val push: (String) -> Unit,
    val pop: () -> Unit,
    val showDialog: (DialogSpec) -> Unit,
)

/** 全局对话框描述。 */
sealed interface DialogSpec {
    data class Confirm(val title: String, val message: String, val onConfirm: () -> Unit) : DialogSpec
    data class Info(val title: String, val message: String) : DialogSpec
    data class Crash(val info: String) : DialogSpec
}

/** 与 SharedViewModel#updateRuleRecordList 同序（timestamp 升序拍平）。 */
fun flattenSorted(actRules: ActRules?): List<RuleRecord> {
    val list = ArrayList<RuleRecord>()
    actRules?.values?.forEach { list.addAll(it) }
    list.sortWith { a, b -> a.timestamp.compareTo(b.timestamp) }
    return list
}

@Composable
fun ChevronIcon(modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(R.drawable.ic_miuix_chevron_right),
        contentDescription = null,
        modifier = modifier.size(20.dp),
        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
    )
}

@Composable
fun BackIconButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(R.drawable.ic_miuix_back),
            contentDescription = "返回",
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
fun GodModeApp() {
    val context = LocalContext.current
    val viewModel: SharedViewModel = viewModel()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val showMessage: (String) -> Unit = { message ->
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    // 路由栈保存为 "\n" 分隔的字符串；tab 路由为 tab:apps / tab:rules / tab:settings
    var stack by rememberSaveable { mutableStateOf("tab:apps") }
    val routes = stack.split('\n')
    val currentRoute = routes.lastOrNull() ?: "tab:apps"
    val currentTab = when (currentRoute) {
        "tab:apps" -> 0
        "tab:rules" -> 1
        "tab:settings" -> 2
        else -> -1
    }

    val push: (String) -> Unit = { route ->
        if (currentRoute != route) stack = stack + "\n" + route
    }
    val pop: () -> Unit = {
        val index = stack.lastIndexOf('\n')
        stack = if (index > 0) stack.substring(0, index) else "tab:apps"
    }
    val selectTab: (Int) -> Unit = { index ->
        val tab = when (index) {
            0 -> "tab:apps"
            1 -> "tab:rules"
            else -> "tab:settings"
        }
        if (stack != tab) stack = tab
    }

    var dialog by remember { mutableStateOf<DialogSpec?>(null) }

    val appRulesState = viewModel.appRules.observeState()
    val actRulesState = viewModel.actRules.observeState()
    val selectedPackageState = viewModel.selectedPackage.observeState()

    val appRules = appRulesState.value
    val actRules = actRulesState.value ?: emptyList()
    val selectedPackage = selectedPackageState.value

    val appsListState = rememberLazyListState()
    val rulesListState = rememberLazyListState()
    val host = remember(viewModel, context, snackbarHostState) {
        AppHost(
            vm = viewModel,
            context = context,
            snackbarHostState = snackbarHostState,
            showMessage = { message -> showMessage(message) },
            push = { route -> push(route) },
            pop = { pop() },
            showDialog = { spec -> dialog = spec },
        )
    }

    val defaults = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    val masterKey = stringResource(R.string.pref_key_master)
    var masterEnabled by remember { mutableStateOf(defaults.getBoolean(masterKey, false)) }
    var masterSwitchEnabled by remember { mutableStateOf(true) }

    val themeDarkKey = stringResource(R.string.pref_key_theme_system_dark)
    val themeDynamicKey = stringResource(R.string.pref_key_theme_dynamic)
    var themeFollowSystemDark by remember { mutableStateOf(defaults.getBoolean(themeDarkKey, false)) }
    var themeDynamic by remember { mutableStateOf(defaults.getBoolean(themeDynamicKey, false)) }

    // 用默认 SharedPreferences 的变更监听同步主开关（通知栏/磁贴也能改它）与外观设置
    DisposableEffect(defaults, masterKey, themeDarkKey, themeDynamicKey) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                masterKey -> masterEnabled = sp.getBoolean(key, false)
                themeDarkKey -> themeFollowSystemDark = sp.getBoolean(key, false)
                themeDynamicKey -> themeDynamic = sp.getBoolean(key, false)
            }
        }
        defaults.registerOnSharedPreferenceChangeListener(listener)
        onDispose { defaults.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    // 规则服务就绪探测：先加载规则，等一会儿仍拿不到快照就按服务状态给出明确提示
    var initialLoadSettled by remember { mutableStateOf(false) }
    var pendingUpdateTips by remember { mutableStateOf(false) }
    var loadErrorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val crashInfo = CrashHandler.getLastCrashInfo(GodModeApplication.getApplication())
        if (crashInfo != null) {
            dialog = DialogSpec.Crash(crashInfo)
            return@LaunchedEffect
        }
        viewModel.loadAppRules()
        val settingsSp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val previousVersionCode = settingsSp.getInt("version_code", 0)
        if (previousVersionCode != BuildConfig.VERSION_CODE) {
            settingsSp.edit().putInt("version_code", BuildConfig.VERSION_CODE).apply()
            pendingUpdateTips = true
        }
    }

    // 规则是否真的加载出来，决定弹更新提示还是弹服务不可用提示
    LaunchedEffect(appRules, pendingUpdateTips) {
        if (appRules != null) {
            if (!initialLoadSettled) {
                initialLoadSettled = true
                loadErrorMessage = null
            }
            if (pendingUpdateTips) {
                pendingUpdateTips = false
                dialog = DialogSpec.Info(
                    title = context.getString(R.string.welcome_title),
                    message = context.getString(R.string.update_tips),
                )
            }
        } else if (!initialLoadSettled) {
            // 给服务连接一点时间（读取为 IO 线程，首次连接含 3 次重试，约 240ms 起）
            delay(3000)
            if (appRulesState.value == null) {
                initialLoadSettled = true
                val serviceClient = ServiceConnection.getDefault()
                val serviceState = serviceClient.serviceState
                val reason = serviceClient.serviceFailureMessage
                val message = when {
                    serviceState == RuleServiceContract.REBOOT_REQUIRED ->
                        reason ?: context.getString(R.string.rule_service_reboot_required)

                    reason.isNullOrEmpty() -> context.getString(R.string.not_active_module)
                    else -> context.getString(R.string.not_active_module_with_reason, reason)
                }
                masterSwitchEnabled = serviceState != RuleServiceContract.REBOOT_REQUIRED
                loadErrorMessage = message
                dialog = DialogSpec.Info(
                    title = context.getString(R.string.hey_guy),
                    message = message,
                )
                pendingUpdateTips = false
            }
        }
    }

    val retryLoadRules: () -> Unit = {
        loadErrorMessage = null
        initialLoadSettled = false
        viewModel.loadAppRules()
    }

    // 规则失效/刷新后重新填充当前选中包的详情数据
    LaunchedEffect(selectedPackage, appRules) {
        if (!selectedPackage.isNullOrEmpty() && appRules != null) {
            viewModel.updateRuleRecordList(selectedPackage)
        }
    }

    val rulesSet: Set<String> = remember(appRules) {
        appRules?.filterValues { act -> act.values.any { it.isNotEmpty() } }?.keys?.toSet() ?: emptySet()
    }
    val rulesCounts: Map<String, Int> = remember(appRules) {
        appRules?.mapValues { e -> e.value.values.sumOf { it.size } } ?: emptyMap()
    }

    // LSPosed 作用域集合与框架摘要（libxposed IXposedService；服务未就绪时为 null）
    var scopeSet by remember { mutableStateOf<Set<String>?>(null) }
    var lspSummary by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(currentRoute) {
        if (currentRoute == "tab:apps") {
            // 现代模块 uid 启动时 LSPosed 会下发 IXposedService binder，这里等它到达
            var tries = 0
            while (!LibXposedScope.isReady() && tries < 50) {
                delay(200)
                tries++
            }
            if (LibXposedScope.isReady()) {
                lspSummary = LibXposedScope.frameworkSummary()
                scopeSet = LibXposedScope.refresh()
            } else {
                lspSummary = null
                scopeSet = null
            }
        }
    }

    val onMasterChange: (Boolean) -> Unit = { checked ->
        val client = ServiceConnection.getDefault()
        if (!client.hasLight()) {
            val reason = client.serviceFailureMessage
            val message = if (reason.isNullOrEmpty()) {
                context.getString(R.string.not_active_module)
            } else {
                context.getString(R.string.not_active_module_with_reason, reason)
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        } else {
            defaults.edit().putBoolean(masterKey, checked).apply()
            masterEnabled = checked
            if (!checked) {
                val appContext = context.applicationContext
                TaskExecutor.executeIo { EditModeController.setEditModeEnabled(appContext, false) }
            }
            EditModeController.startNotificationService(context)
        }
    }

    // 点击「待激活」：经 libxposed 102 requestScope() 触发 LSPosed 作用域申请通知
    val requestScope: (String) -> Unit = { packageName ->
        if (LibXposedScope.isReady()) {
            LibXposedScope.requestScope(packageName, object : XposedService.OnScopeEventListener {
                override fun onScopeRequestApproved(approved: List<String>) {
                    scope.launch { scopeSet = LibXposedScope.getScope() }
                    showMessage("已激活：" + approved.joinToString("、"))
                }

                override fun onScopeRequestFailed(message: String) {
                    showMessage("作用域申请失败：" + message)
                }
            })
            showMessage("已发送作用域申请，请在通知栏点击「允许」")
        } else if (LspScope.openModuleScopePage(context, context.packageName, 0)) {
            showMessage("LSPosed 作用域服务未就绪，已打开模块页，请在「作用域」中勾选")
        } else {
            showMessage("未找到 LSPosed 管理器")
        }
    }

    // 点击「编辑」：开启总开关与编辑模式后启动目标应用
    val editAndLaunch: (String) -> Unit = { packageName ->
        val client = ServiceConnection.getDefault()
        if (!client.hasLight()) {
            val reason = client.serviceFailureMessage
            val message = if (reason.isNullOrEmpty()) {
                context.getString(R.string.not_active_module)
            } else {
                context.getString(R.string.not_active_module_with_reason, reason)
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        } else {
            defaults.edit().putBoolean(masterKey, true).apply()
            masterEnabled = true
            EditModeController.startNotificationService(context)
            EditModeController.setEditModeEnabled(context, true)
            if (!launchApp(context, packageName)) {
                showMessage("无法启动 $packageName")
            }
        }
    }

    val bottomBar: @Composable () -> Unit = {
        if (currentTab >= 0) {
            MainBottomBar(currentTab, selectTab)
        }
    }

    val darkTheme = themeFollowSystemDark && isSystemInDarkTheme()
    GodModeTheme(dark = darkTheme, dynamic = themeDynamic) {
        BackHandler(enabled = routes.size > 1) { pop() }

        when {
            currentRoute == "tab:apps" -> AppsTab(
                host = host,
                scopeSet = scopeSet,
                rulesSet = rulesSet,
                rulesCounts = rulesCounts,
                lspSummary = lspSummary,
                onRequestScope = requestScope,
                editAndLaunch = editAndLaunch,
                listState = appsListState,
                bottomBar = bottomBar,
            )

            currentRoute == "tab:rules" -> HomeScreen(
                host = host,
                appRules = appRules,
                loadError = loadErrorMessage,
                onRetryLoad = retryLoadRules,
                listState = rulesListState,
                bottomBar = bottomBar,
            )

            currentRoute == "tab:settings" -> SettingsScreen(
                host = host,
                masterEnabled = masterEnabled,
                masterSwitchEnabled = masterSwitchEnabled,
                onMasterChange = onMasterChange,
                onOpenAbout = { push("about") },
                onOpenGuide = { push("guide") },
                onOpenDiagnostics = { push("diagnostics") },
                bottomBar = bottomBar,
            )

            currentRoute == "about" -> AboutScreen(host = host)
            currentRoute == "guide" -> GuideScreen(host = host)
            currentRoute == "diagnostics" -> DiagnosticsScreen(host = host)

            currentRoute.startsWith("list:") -> RuleListScreen(
                host = host,
                packageName = currentRoute.removePrefix("list:"),
                allRules = actRules,
            )

            currentRoute.startsWith("details:") -> {
                val parts = currentRoute.removePrefix("details:").split(':')
                val packageName = parts.getOrElse(0) { "" }
                val index = parts.getOrNull(1)?.toIntOrNull() ?: 0
                RuleDetailsScreen(
                    host = host,
                    packageName = packageName,
                    index = index,
                    rules = actRules,
                )
            }

            else -> AppsTab(
                host = host,
                scopeSet = scopeSet,
                rulesSet = rulesSet,
                rulesCounts = rulesCounts,
                lspSummary = lspSummary,
                onRequestScope = requestScope,
                editAndLaunch = editAndLaunch,
                listState = appsListState,
                bottomBar = bottomBar,
            )
        }

        GlobalDialog(host = host, dialog = dialog, onDismiss = { dialog = null })
        // miuix 0.9.5 的 OverlayDialog/Popup 通过 LocalDialogStates 队列渲染，
        // 根节点必须放一个 MiuixPopupHost，否则弹窗状态写入后不会出现在界面上。
        MiuixPopupUtils.MiuixPopupHost()
    }
}

@Composable
private fun GlobalDialog(host: AppHost, dialog: DialogSpec?, onDismiss: () -> Unit) {
    when (dialog) {
        null -> Unit

        is DialogSpec.Info -> OverlayDialog(
            show = true,
            title = dialog.title,
            summary = dialog.message,
            onDismissRequest = onDismiss,
            onDismissFinished = onDismiss,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = host.context.getString(android.R.string.ok),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }

        is DialogSpec.Confirm -> OverlayDialog(
            show = true,
            title = dialog.title,
            summary = dialog.message,
            onDismissRequest = onDismiss,
            onDismissFinished = onDismiss,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = host.context.getString(android.R.string.cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = host.context.getString(android.R.string.ok),
                    onClick = {
                        dialog.onConfirm()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }

        is DialogSpec.Crash -> OverlayDialog(
            show = true,
            title = host.context.getString(R.string.hey_guy),
            summary = host.context.getString(R.string.crash_tip) + dialog.info,
            onDismissRequest = onDismiss,
            onDismissFinished = onDismiss,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = host.context.getString(R.string.dialog_btn_copy),
                    onClick = {
                        Clipboard.putContent(host.context, dialog.info)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = host.context.getString(android.R.string.ok),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}
