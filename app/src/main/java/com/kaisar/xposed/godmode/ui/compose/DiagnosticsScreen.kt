package com.kaisar.xposed.godmode.ui.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaisar.xposed.godmode.BuildConfig
import com.kaisar.xposed.godmode.R
import com.kaisar.xposed.godmode.ipc.LibXposedScope
import com.kaisar.xposed.godmode.ipc.RuleReader
import com.kaisar.xposed.godmode.ipc.RuleServiceContract
import com.kaisar.xposed.godmode.ipc.ServiceConnection
import com.kaisar.xposed.godmode.util.Clipboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun DiagnosticsScreen(host: AppHost) {
    val context = host.context
    val scrollBehavior = MiuixScrollBehavior()

    val lsposed = remember {
        try {
            if (LibXposedScope.isReady()) {
                LibXposedScope.frameworkSummary() ?: "已连接"
            } else {
                "未激活：模块未启用或 LSPosed 服务未连接"
            }
        } catch (t: Throwable) {
            "未知"
        }
    }
    val scope: Set<String> = remember {
        try { LibXposedScope.refresh() ?: LibXposedScope.getScope() } catch (t: Throwable) { emptySet() }
    }
    val client = remember { ServiceConnection.getDefault() }
    val serviceState = remember { client.serviceState }
    val serviceText = remember {
        when (serviceState) {
            RuleServiceContract.READY -> "已就绪"
            RuleServiceContract.STARTING -> "启动中"
            RuleServiceContract.FAILED -> "失败" + (client.serviceFailureMessage?.let { "（$it）" } ?: "")
            else -> "状态 $serviceState"
        }
    }
    val appRules = host.vm.appRules.value
    val appCount = appRules?.count { it.value.values.any { list -> list.isNotEmpty() } } ?: 0
    val ruleTotal = appRules?.values?.sumOf { act -> act.values.sumOf { it.size } } ?: 0
    val version = BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")"

    var logs by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(refresh) {
        loading = true
        logs = withContext(Dispatchers.IO) {
            try {
                RuleReader.getDefault().getRecentLogs(200)
            } catch (t: Throwable) {
                null
            }
        }
        loading = false
    }

    val copyAll = {
        val sb = StringBuilder()
        sb.append("模块版本: ").append(version).append('\n')
        sb.append("LSPosed: ").append(lsposed).append('\n')
        sb.append("作用域: ").append(scope.size).append(" 个\n")
        sb.append("规则服务: ").append(serviceText).append('\n')
        sb.append("规则应用数: ").append(appCount).append('\n')
        sb.append("规则总数: ").append(ruleTotal).append('\n')
        if (!logs.isNullOrEmpty()) sb.append("\n--- 最近日志 ---\n").append(logs)
        val ok = Clipboard.putContent(context, sb.toString())
        host.showMessage(context.getString(if (ok) R.string.diagnostics_copy_done else R.string.snack_bar_msg_copy_failed))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.diagnostics_title),
                largeTitle = stringResource(R.string.diagnostics_title),
                scrollBehavior = scrollBehavior,
                navigationIcon = { BackIconButton { host.pop() } },
                actions = {
                    IconButton(onClick = { copyAll() }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_miuix_more),
                            contentDescription = stringResource(R.string.diagnostics_copy_action),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(host.snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .padding(padding),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            item(key = "env_title") { SmallTitle(stringResource(R.string.settings_section_diagnostics)) }
            item(key = "env_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    BasicComponent(title = stringResource(R.string.diagnostics_module_version), summary = version)
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(title = stringResource(R.string.diagnostics_lsposed), summary = lsposed)
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.diagnostics_scope_count),
                        summary = scope.size.toString(),
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(title = stringResource(R.string.diagnostics_service), summary = serviceText)
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(title = stringResource(R.string.diagnostics_app_count), summary = appCount.toString())
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(title = stringResource(R.string.diagnostics_rule_total), summary = ruleTotal.toString())
                }
            }

            item(key = "log_title") { SmallTitle(stringResource(R.string.diagnostics_recent_logs)) }
            item(key = "log_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    BasicComponent(
                        title = stringResource(R.string.diagnostics_log_refresh),
                        summary = when {
                            loading -> stringResource(R.string.diagnostics_log_loading)
                            logs.isNullOrEmpty() -> stringResource(R.string.diagnostics_log_empty)
                            else -> ""
                        },
                        onClick = { refresh += 1 },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    Text(
                        text = logs?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.diagnostics_log_empty),
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                    )
                }
            }
        }
    }
}
