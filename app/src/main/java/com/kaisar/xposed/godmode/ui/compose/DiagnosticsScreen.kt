package com.kaisar.xposed.godmode.ui.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kaisar.xposed.godmode.BuildConfig
import com.kaisar.xposed.godmode.R
import com.kaisar.xposed.godmode.ipc.LibXposedScope
import com.kaisar.xposed.godmode.ipc.RuleServiceContract
import com.kaisar.xposed.godmode.ipc.ServiceConnection
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.TopAppBar

@Composable
fun DiagnosticsScreen(host: AppHost) {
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.diagnostics_title),
                largeTitle = stringResource(R.string.diagnostics_title),
                scrollBehavior = scrollBehavior,
                navigationIcon = { BackIconButton { host.pop() } },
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
        }
    }
}
