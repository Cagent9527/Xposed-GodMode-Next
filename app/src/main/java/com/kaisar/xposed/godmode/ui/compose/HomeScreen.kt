package com.kaisar.xposed.godmode.ui.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaisar.xposed.godmode.R
import com.kaisar.xposed.godmode.rule.AppRules
import com.kaisar.xposed.godmode.rule.RuleRecord
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AppIcon(image: ImageBitmap?, size: androidx.compose.ui.unit.Dp) {
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            modifier = Modifier.size(size).clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.Fit,
        )
    } else {
        Box(
            modifier = Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(MiuixTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.mipmap.ic_god),
                contentDescription = null,
                modifier = Modifier.size(size * 0.62f),
                tint = MiuixTheme.colorScheme.onSurfaceContainerVariant,
            )
        }
    }
}

@Composable
fun HomeScreen(
    host: AppHost,
    appRules: AppRules?,
    loadError: String?,
    onRetryLoad: () -> Unit,
    listState: LazyListState,
    bottomBar: @Composable () -> Unit = {},
) {
    val scrollBehavior = MiuixScrollBehavior()
    val rulesTitle = stringResource(R.string.title_app_rule)
    var query by remember { mutableStateOf(TextFieldValue("")) }

    // 全局规则搜索：跨 App 匹配别名 / 文本 / 控件类名 / 资源名
    val searchResults = remember(appRules, query.text) {
        val keyword = query.text.trim()
        if (keyword.isEmpty() || appRules == null) emptyList<Pair<String, RuleRecord>>()
        else appRules.entries.flatMap { (pkg, actRules) ->
            flattenSorted(actRules)
                .filter { rule -> ruleMatchesKeyword(rule, keyword) }
                .map { rule -> pkg to rule }
        }.sortedByDescending { it.second.timestamp }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = rulesTitle,
                largeTitle = rulesTitle,
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = bottomBar,
        snackbarHost = { SnackbarHost(host.snackbarHostState) },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .padding(padding),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            if (appRules != null && appRules.isNotEmpty()) {
                item(key = "rules_search") {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        label = stringResource(R.string.rule_list_search_hint_global),
                        useLabelAsPlaceholder = true,
                        cornerRadius = 18.dp,
                        insideMargin = androidx.compose.ui.unit.DpSize(22.dp, 16.dp),
                        trailingIcon = if (query.text.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { query = TextFieldValue("") },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_miuix_clear),
                                        contentDescription = stringResource(R.string.ui_clear),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            if (query.text.isNotBlank() && appRules != null) {
                if (searchResults.isEmpty()) {
                    item(key = "rules_search_empty") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            BasicComponent(
                                title = stringResource(R.string.rule_list_no_match),
                                summary = stringResource(R.string.rule_list_no_match_desc),
                            )
                            TextButton(
                                text = stringResource(R.string.rule_list_clear_filter),
                                onClick = { query = TextFieldValue("") },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                    }
                } else {
                    items(
                        items = searchResults,
                        key = { (pkg, rule) -> "sr:" + pkg + ":" + rule.slotKey(pkg).toString() },
                    ) { (pkg, rule) ->
                        RuleSearchResultCard(host = host, packageName = pkg, rule = rule, appRules = appRules)
                    }
                }
            } else {
            item(key = "rules_title") {
                SmallTitle(stringResource(R.string.pref_header_app_rules))
            }
            when {
                appRules == null -> item(key = "rules_loading") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        BasicComponent(
                            title = stringResource(R.string.pref_header_app_rules),
                            summary = loadError ?: stringResource(R.string.rules_loading),
                            onClick = if (loadError != null) onRetryLoad else null,
                            endActions = {
                                if (loadError != null) {
                                    Text(
                                        text = "重试",
                                        color = MiuixTheme.colorScheme.primary,
                                        fontSize = 14.sp,
                                    )
                                }
                            },
                        )
                    }
                }

                appRules.isEmpty() -> item(key = "rules_empty") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        BasicComponent(
                            title = stringResource(R.string.pref_header_app_rules),
                            summary = stringResource(R.string.rules_empty_desc),
                        )
                    }
                }

                else -> {
                    val entries = appRules.entries.sortedBy { it.key }
                    items(items = entries, key = { it.key }) { entry ->
                        val packageName = entry.key
                        AppRuleCard(
                            host = host,
                            packageName = packageName,
                            rules = flattenSorted(entry.value),
                        )
                    }
                }
            }
            }
        }
    }
}

private fun ruleMatchesKeyword(rule: RuleRecord, keyword: String): Boolean {
    return listOfNotNull(
        rule.alias,
        rule.getText(),
        rule.getViewClass(),
        rule.getResourceName(),
        rule.getActivityClass(),
    ).any { it.contains(keyword, ignoreCase = true) }
}

@Composable
private fun RuleSearchResultCard(
    host: AppHost,
    packageName: String,
    rule: RuleRecord,
    appRules: AppRules,
) {
    val context = host.context
    val label = rememberAppLabel(packageName)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp),
        onClick = {
            val rules = flattenSorted(appRules[packageName])
            val index = rules.indexOfFirst {
                it.slotKey(it.packageName) == rule.slotKey(packageName)
            }
            if (index >= 0) {
                host.vm.updateSelectedPackage(packageName)
                host.vm.updateRuleRecordList(packageName)
                host.push("details:$packageName:$index")
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(
                text = label + " · " + ruleTitle(context, rule),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(2.dp))
            Text(
                text = ruleSummary(context, rule),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AppRuleCard(host: AppHost, packageName: String, rules: List<RuleRecord>) {
    val icon = rememberAppIcon(packageName)
    val label = rememberAppLabel(packageName)
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        onClick = {
            host.vm.updateSelectedPackage(packageName)
            host.vm.updateRuleRecordList(packageName)
            host.push("list:$packageName")
        },
        onLongPress = { showDeleteConfirm = true },
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(icon, 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = label,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.size(2.dp))
                    val removeCount = rules.count { it.isRemoveRule() }
                    val modifyCount = rules.size - removeCount
                    Text(
                        text = stringResource(R.string.album_section_count_format, rules.size)
                            + " · 移除 " + removeCount + " / 修改 " + modifyCount,
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Text(
                    text = stringResource(R.string.rule_list_view_all),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.primary,
                )
                Spacer(Modifier.size(4.dp))
                ChevronIcon()
            }
            if (rules.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(
                        items = rules,
                        key = { index, rule -> rule.slotKey(rule.packageName).toString() + "#" + index },
                    ) { _, rule ->
                        RuleThumbCard(
                            host = host,
                            packageName = packageName,
                            rule = rule,
                            sortedRules = rules,
                        )
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        OverlayDialog(
            show = true,
            title = stringResource(R.string.hey_guy),
            summary = stringResource(R.string.confirm_delete_rules_longpress, packageName),
            onDismissRequest = { showDeleteConfirm = false },
            onDismissFinished = { showDeleteConfirm = false },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = stringResource(android.R.string.cancel),
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(android.R.string.ok),
                    onClick = {
                        showDeleteConfirm = false
                        val count = rules.size
                        if (host.vm.deleteAppRules(packageName)) {
                            host.showMessage(
                                host.context.getString(
                                    R.string.snack_bar_msg_deleted_app_format,
                                    packageName,
                                    count,
                                ),
                            )
                        } else {
                            host.showMessage(host.context.getString(R.string.snack_bar_msg_revert_rule_fail))
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

@Composable
private fun RuleThumbCard(
    host: AppHost,
    packageName: String,
    rule: RuleRecord,
    sortedRules: List<RuleRecord>,
) {
    val bitmap = rememberRuleBitmap(rule.imagePath, 360)
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.size(128.dp),
        onClick = { openRuleDetailsFromHome(host, packageName, rule, sortedRules) },
        onLongPress = { showDeleteConfirm = true },
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Icon(
                    painter = painterResource(R.mipmap.ic_god),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                )
            }
        }
    }

    if (showDeleteConfirm) {
        OverlayDialog(
            show = true,
            title = stringResource(R.string.hey_guy),
            summary = stringResource(R.string.album_confirm_delete_rule),
            onDismissRequest = { showDeleteConfirm = false },
            onDismissFinished = { showDeleteConfirm = false },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = stringResource(android.R.string.cancel),
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(android.R.string.ok),
                    onClick = {
                        showDeleteConfirm = false
                        if (host.vm.deleteRule(rule)) {
                            host.showMessage(host.context.getString(R.string.snack_bar_msg_deleted_rule))
                        } else {
                            host.showMessage(host.context.getString(R.string.snack_bar_msg_revert_rule_fail))
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

private fun openRuleDetailsFromHome(
    host: AppHost,
    packageName: String,
    rule: RuleRecord,
    sortedRules: List<RuleRecord>,
) {
    var index = -1
    for (i in sortedRules.indices) {
        val candidate = sortedRules[i]
        if (candidate.slotKey(candidate.packageName) == rule.slotKey(rule.packageName)) {
            index = i
            break
        }
    }
    if (index < 0) return
    host.vm.updateSelectedPackage(packageName)
    host.vm.updateRuleRecordList(packageName)
    host.push("details:$packageName:$index")
}
