package com.kaisar.xposed.godmode.ui.compose

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import androidx.preference.PreferenceManager
import com.kaisar.xposed.godmode.BuildConfig
import com.kaisar.xposed.godmode.R
import com.kaisar.xposed.godmode.engine.util.GmConstants
import com.kaisar.xposed.godmode.engine.util.Logger
import com.kaisar.xposed.godmode.rule.RuleRecord
import com.kaisar.xposed.godmode.ui.model.SharedViewModel
import com.kaisar.xposed.godmode.util.AppInfoHelper
import com.kaisar.xposed.godmode.util.Clipboard
import com.google.gson.Gson
import org.json.JSONArray
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Arrays
import java.util.Locale

private const val TAG = "RuleListScreen"

private enum class RuleFilter(val titleRes: Int) {
    All(R.string.menu_filter_all),
    Remove(R.string.menu_filter_remove),
    Modify(R.string.menu_filter_modify),
}

private enum class RuleSort(val titleRes: Int) {
    TimeDesc(R.string.menu_sort_time_desc),
    TimeAsc(R.string.menu_sort_time_asc),
    Type(R.string.menu_sort_type),
}

private sealed interface PendingDelete {
    data class Single(val rule: RuleRecord) : PendingDelete
    data class Batch(val count: Int, val rules: List<RuleRecord>, val deleteAll: Boolean) : PendingDelete
}

@Composable
fun RuleListScreen(host: AppHost, packageName: String, allRules: List<RuleRecord>) {
    val context = host.context
    val scrollBehavior = MiuixScrollBehavior()

    var filter by remember(packageName) { mutableStateOf(RuleFilter.All) }
    var sort by remember(packageName) { mutableStateOf(RuleSort.TimeDesc) }
    var query by remember(packageName) { mutableStateOf(TextFieldValue("")) }
    var showFilterDialog by remember { mutableStateOf(false) }
    var showActionDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }
    var pendingBackup by remember { mutableStateOf<List<RuleRecord>>(emptyList()) }
    // 单条规则的 ⋮ 操作菜单、多选模式与选中集合、JSON 导出队列
    var actionRule by remember { mutableStateOf<RuleRecord?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    val selectedKeys = remember { mutableStateMapOf<String, Boolean>() }
    var pendingJson by remember { mutableStateOf<List<RuleRecord>>(emptyList()) }

    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        val rules = pendingBackup
        pendingBackup = emptyList()
        if (uri == null) return@rememberLauncherForActivityResult
        if (rules.isEmpty()) {
            host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
            return@rememberLauncherForActivityResult
        }
        host.vm.backupRules(
            uri,
            packageName,
            rules,
            object : SharedViewModel.ResultCallback {
                override fun onSuccess(count: Int) {
                    host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_success, count))
                }

                override fun onFailure(e: Exception) {
                    host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
                }
            },
        )
    }

    val jsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val rules = pendingJson
        pendingJson = emptyList()
        if (uri != null && rules.isNotEmpty()) {
            val ok = try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(rulesToJson(rules).toByteArray(Charsets.UTF_8))
                    true
                } ?: false
            } catch (e: Exception) {
                false
            }
            host.showMessage(
                context.getString(
                    if (ok) R.string.rule_list_export_json_done else R.string.rule_list_export_json_failed,
                ),
            )
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = try {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        } catch (e: Exception) { null }
        if (text.isNullOrBlank()) {
            host.showMessage(context.getString(R.string.rule_list_import_failed))
            return@rememberLauncherForActivityResult
        }
        host.vm.importRules(text, object : SharedViewModel.ResultCallback {
            override fun onSuccess(count: Int) {
                host.showMessage(context.getString(R.string.rule_list_import_done, count))
            }
            override fun onFailure(e: Exception) {
                host.showMessage(e.message ?: context.getString(R.string.rule_list_import_failed))
            }
        })
    }

    val filtered = remember(allRules, filter, sort, query.text) {
        val keyword = query.text.trim()
        val list = when (filter) {
            RuleFilter.All -> allRules.toList()
            RuleFilter.Remove -> allRules.filter { it.isRemoveRule() }
            RuleFilter.Modify -> allRules.filter { it.isModifyRule() }
        }.filter { rule ->
            if (keyword.isEmpty()) true else {
                listOfNotNull(
                    rule.alias,
                    rule.getText(),
                    rule.getViewClass(),
                    rule.getResourceName(),
                    rule.getActivityClass(),
                ).any { it.contains(keyword, ignoreCase = true) }
            }
        }
        when (sort) {
            RuleSort.TimeDesc -> list.sortedByDescending { it.timestamp }
            RuleSort.TimeAsc -> list.sortedBy { it.timestamp }
            RuleSort.Type -> list.sortedWith(
                compareBy({ if (it.isRemoveRule()) 0 else 1 }, { it.timestamp }),
            )
        }
    }

    // 列表清空（例如删除全部规则）后自动返回上一页
    LaunchedEffect(allRules.isEmpty()) {
        if (allRules.isEmpty()) host.pop()
    }

    // 首次进入提示长按删除
    LaunchedEffect(packageName) {
        val sp = PreferenceManager.getDefaultSharedPreferences(context)
        val key = context.getString(R.string.pref_key_hint_longpress_delete)
        if (!sp.getBoolean(key, false)) {
            sp.edit().putBoolean(key, true).apply()
            host.showMessage("长按规则可进入多选批量操作")
        }
    }

    val launchBackup = {
        if (filtered.isEmpty()) {
            host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
        } else {
            pendingBackup = filtered.toList()
            try {
                backupLauncher.launch(AppInfoHelper.generateBackupFilename(context, packageName))
            } catch (e: Exception) {
                Logger.w(TAG, "backupRules: launch failed for " + packageName, e)
                pendingBackup = emptyList()
                host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
            }
        }
    }

    val requestDelete = {
        if (filtered.isEmpty()) {
            host.showMessage(context.getString(R.string.snack_bar_msg_revert_rule_fail))
        } else if (filter == RuleFilter.All) {
            if (allRules.isEmpty()) {
                host.showMessage(context.getString(R.string.snack_bar_msg_revert_rule_fail))
            } else {
                pendingDelete = PendingDelete.Batch(allRules.size, allRules.toList(), true)
            }
        } else {
            pendingDelete = PendingDelete.Batch(filtered.size, filtered.toList(), false)
        }
    }

    val title = stringResource(filter.titleRes) + " (" + filtered.size + ")"
    val selectedRules = filtered.filter { selectedKeys[it.slotKey(it.packageName).toString()] == true }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedKeys.clear()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = if (selectionMode) context.getString(R.string.rule_list_selected_count, selectedRules.size) else title,
                largeTitle = if (selectionMode) context.getString(R.string.rule_list_selected_count, selectedRules.size) else title,
                subtitle = packageName,
                scrollBehavior = scrollBehavior,
                navigationIcon = { BackIconButton { host.pop() } },
                actions = {
                    if (selectionMode) {
                        Text(
                            text = stringResource(
                                if (selectedRules.size == filtered.size && filtered.isNotEmpty()) R.string.rule_list_clear_selection
                                else R.string.rule_list_select_all,
                            ),
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable {
                                    if (selectedRules.size == filtered.size && filtered.isNotEmpty()) {
                                        selectedKeys.clear()
                                    } else {
                                        filtered.forEach {
                                            selectedKeys[it.slotKey(it.packageName).toString()] = true
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    } else {
                        IconButton(onClick = { showFilterDialog = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_filter),
                                contentDescription = stringResource(R.string.filter_dialog_title),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        IconButton(onClick = { importLauncher.launch("application/json") }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_add),
                                contentDescription = stringResource(R.string.rule_list_import),
                                modifier = Modifier.size(24.dp),
                            )
                        }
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
            contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
        ) {
            item(key = "search") {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    label = stringResource(R.string.rule_list_search_hint),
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
            if (selectionMode) {
                item(key = "multi_bar") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            MultiActionButton(
                                text = stringResource(R.string.rule_list_delete_selected),
                                enabled = selectedRules.isNotEmpty(),
                            ) {
                                pendingDelete = PendingDelete.Batch(
                                    selectedRules.size, selectedRules.toList(), false,
                                )
                            }
                            MultiActionButton(
                                text = stringResource(R.string.rule_list_backup_selected),
                                enabled = selectedRules.isNotEmpty(),
                            ) {
                                pendingBackup = selectedRules.toList()
                                try {
                                    backupLauncher.launch(
                                        AppInfoHelper.generateBackupFilename(context, packageName),
                                    )
                                } catch (e: Exception) {
                                    pendingBackup = emptyList()
                                    host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
                                }
                            }
                            MultiActionButton(
                                text = stringResource(R.string.rule_list_export_selected_json),
                                enabled = selectedRules.isNotEmpty(),
                            ) {
                                pendingJson = selectedRules.toList()
                                try {
                                    jsonLauncher.launch(
                                        AppInfoHelper.generateBackupFilename(context, packageName)
                                            .removeSuffix(".zip") + ".json",
                                    )
                                } catch (e: Exception) {
                                    pendingJson = emptyList()
                                    host.showMessage(context.getString(R.string.rule_list_export_json_failed))
                                }
                            }
                            MultiActionButton(
                                text = stringResource(R.string.rule_list_enable_selected),
                                enabled = selectedRules.isNotEmpty(),
                            ) {
                                val count = host.vm.setRulesEnabled(selectedRules.toList(), true)
                                host.showMessage(context.getString(R.string.rule_list_enable_done, count))
                            }
                            MultiActionButton(
                                text = stringResource(R.string.rule_list_disable_selected),
                                enabled = selectedRules.isNotEmpty(),
                            ) {
                                val count = host.vm.setRulesEnabled(selectedRules.toList(), false)
                                host.showMessage(context.getString(R.string.rule_list_disable_done, count))
                            }
                            MultiActionButton(
                                text = stringResource(R.string.rule_list_copy_selected),
                                enabled = selectedRules.isNotEmpty(),
                            ) {
                                val text = selectedRules.joinToString("\n\n") { ruleInfoText(context, it) }
                                val ok = Clipboard.putContent(context, text)
                                host.showMessage(
                                    context.getString(
                                        if (ok) R.string.snack_bar_msg_rule_copied else R.string.snack_bar_msg_copy_failed,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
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
                            onClick = {
                                filter = RuleFilter.All
                                query = TextFieldValue("")
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = filtered,
                    key = { index, rule -> rule.slotKey(rule.packageName).toString() + "#" + index },
                ) { _, rule ->
                    val key = rule.slotKey(rule.packageName).toString()
                    RuleRowCard(
                        host = host,
                        packageName = packageName,
                        rule = rule,
                        allRules = allRules,
                        selectionMode = selectionMode,
                        selected = selectedKeys[key] == true,
                        onToggleSelect = {
                            if (selectedKeys[key] == true) selectedKeys.remove(key) else selectedKeys[key] = true
                        },
                        onAction = { actionRule = rule },
                        onToggleEnabled = { enabled ->
                            if (enabled != rule.isEnabled()) {
                                host.vm.updateRule(rule.withEnabled(enabled))
                                host.showMessage(context.getString(R.string.rule_list_rule_enabled_updated))
                            }
                        },
                        onLongPress = {
                            selectionMode = true
                            selectedKeys[key] = true
                        },
                    )
                }
            }
        }
    }

    if (showFilterDialog) {
        OverlayDialog(
            show = true,
            title = stringResource(R.string.filter_dialog_title),
            onDismissRequest = { showFilterDialog = false },
            onDismissFinished = { showFilterDialog = false },
        ) {
            Column {
                RuleFilter.values().forEachIndexed { index, option ->
                    if (index > 0) HorizontalDivider()
                    BasicComponent(
                        title = stringResource(option.titleRes),
                        onClick = {
                            filter = option
                            showFilterDialog = false
                        },
                        endActions = {
                            if (filter == option) {
                                Text(
                                    text = "✓",
                                    color = MiuixTheme.colorScheme.primary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    val actionTarget = actionRule
    if (actionTarget != null) {
        OverlayDialog(
            show = true,
            title = ruleTitle(context, actionTarget),
            onDismissRequest = { actionRule = null },
            onDismissFinished = { actionRule = null },
        ) {
            Column {
                BasicComponent(
                    title = stringResource(R.string.menu_backup_rule),
                    onClick = {
                        actionRule = null
                        pendingBackup = listOf(actionTarget)
                        try {
                            backupLauncher.launch(
                                AppInfoHelper.generateBackupFilename(context, packageName),
                            )
                        } catch (e: Exception) {
                            pendingBackup = emptyList()
                            host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
                        }
                    },
                )
                HorizontalDivider()
                BasicComponent(
                    title = stringResource(R.string.menu_copy_rule_info),
                    onClick = {
                        actionRule = null
                        val ok = Clipboard.putContent(context, ruleInfoText(context, actionTarget))
                        host.showMessage(
                            context.getString(
                                if (ok) R.string.snack_bar_msg_rule_copied else R.string.snack_bar_msg_copy_failed,
                            ),
                        )
                    },
                )
                HorizontalDivider()
                BasicComponent(
                    title = stringResource(R.string.menu_delete_rule),
                    onClick = {
                        actionRule = null
                        pendingDelete = PendingDelete.Single(actionTarget)
                    },
                )
            }
        }
    }

    if (showActionDialog) {
        OverlayDialog(
            show = true,
            title = packageName,
            onDismissRequest = { showActionDialog = false },
            onDismissFinished = { showActionDialog = false },
        ) {
            Column {
                BasicComponent(
                    title = stringResource(R.string.menu_backup_rules),
                    onClick = {
                        showActionDialog = false
                        launchBackup()
                    },
                )
                HorizontalDivider()
                BasicComponent(
                    title = stringResource(R.string.menu_delete_rules),
                    onClick = {
                        showActionDialog = false
                        requestDelete()
                    },
                )
                HorizontalDivider()
                BasicComponent(
                    title = stringResource(R.string.rule_list_multi_select),
                    onClick = {
                        showActionDialog = false
                        selectionMode = true
                        selectedKeys.clear()
                    },
                )
                HorizontalDivider()
                RuleSort.values().forEachIndexed { index, option ->
                    if (index > 0) HorizontalDivider()
                    BasicComponent(
                        title = stringResource(option.titleRes),
                        onClick = {
                            sort = option
                            showActionDialog = false
                        },
                        endActions = {
                            if (sort == option) {
                                Text(
                                    text = "✓",
                                    color = MiuixTheme.colorScheme.primary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    val deleteRequest = pendingDelete
    if (deleteRequest != null) {
        val message = when (deleteRequest) {
            is PendingDelete.Single -> stringResource(R.string.album_confirm_delete_rule)
            is PendingDelete.Batch -> stringResource(R.string.confirm_delete_rules, deleteRequest.count) + "\n" + packageName
        }
        OverlayDialog(
            show = true,
            title = stringResource(R.string.hey_guy),
            summary = message,
            onDismissRequest = { pendingDelete = null },
            onDismissFinished = { pendingDelete = null },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = stringResource(android.R.string.cancel),
                    onClick = { pendingDelete = null },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(android.R.string.ok),
                    onClick = {
                        pendingDelete = null
                        when (deleteRequest) {
                            is PendingDelete.Single -> {
                                if (host.vm.deleteRule(deleteRequest.rule)) {
                                    host.showMessage(context.getString(R.string.snack_bar_msg_deleted_rule))
                                } else {
                                    host.showMessage(context.getString(R.string.snack_bar_msg_revert_rule_fail))
                                }
                            }

                            is PendingDelete.Batch -> {
                                selectionMode = false
                                selectedKeys.clear()
                                if (deleteRequest.deleteAll) {
                                    if (!host.vm.deleteAppRules(packageName)) {
                                        host.showMessage(context.getString(R.string.snack_bar_msg_revert_rule_fail))
                                    }
                                } else {
                                    var failed = 0
                                    for (rule in deleteRequest.rules) {
                                        try {
                                            if (!host.vm.deleteRule(rule)) failed++
                                        } catch (e: Exception) {
                                            failed++
                                        }
                                    }
                                    when (failed) {
                                        0 -> host.vm.updateRuleRecordList(packageName)
                                        deleteRequest.count -> {
                                            host.vm.updateRuleRecordList(packageName)
                                            host.showMessage(context.getString(R.string.snack_bar_msg_revert_rule_fail))
                                        }

                                        else -> {
                                            host.vm.loadAppRules()
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.snack_bar_msg_revert_rule_fail) + " (" + failed + ")",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                                }
                            }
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
private fun RuleRowCard(
    host: AppHost,
    packageName: String,
    rule: RuleRecord,
    allRules: List<RuleRecord>,
    selectionMode: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onAction: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onLongPress: () -> Unit,
) {
    val context = host.context
    val bitmap = rememberRuleBitmap(rule.imagePath, 240)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp),
        onClick = {
            if (selectionMode) {
                onToggleSelect()
                return@Card
            }
            var rulePos = -1
            for (index in allRules.indices) {
                val candidate = allRules[index]
                if (candidate.slotKey(candidate.packageName) == rule.slotKey(rule.packageName)) {
                    rulePos = index
                }
            }
            if (rulePos >= 0) {
                host.vm.updateSelectedPackage(packageName)
                host.vm.updateRuleRecordList(packageName)
                host.push("details:$packageName:$rulePos")
            }
        },
        onLongPress = onLongPress,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            if (selected) MiuixTheme.colorScheme.primary
                            else MiuixTheme.colorScheme.surfaceContainerHigh,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Text(text = "✓", color = Color.White, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.width(10.dp))
            }
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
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
                        modifier = Modifier.size(28.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = ruleTitle(context, rule)
                        + if (rule.isEnabled()) "" else " · " + context.getString(R.string.rule_disabled_badge)
                        + ruleHealthHint(rule, bitmap, BuildConfig.VERSION_CODE)?.let { " · ⚠ $it" }.orEmpty(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(2.dp))
                Text(
                    text = ruleSummary(context, rule),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    lineHeight = 18.sp,
                )
            }
            if (!selectionMode) {
                Switch(
                    checked = rule.isEnabled(),
                    onCheckedChange = onToggleEnabled,
                )
                IconButton(
                    onClick = onAction,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_miuix_more),
                        contentDescription = stringResource(R.string.ui_more),
                        modifier = Modifier.size(20.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.MultiActionButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.weight(1f),
    )
}

private fun rulesToJson(rules: List<RuleRecord>): String {
    val arr = JSONArray()
    val gson = Gson()
    for (rule in rules) {
        arr.put(JSONObject(gson.toJson(rule)))
    }
    return arr.toString(2)
}

/** 静态健康度：返回简短提示，null 表示健康。 */
internal fun ruleHealthHint(rule: RuleRecord, bitmap: ImageBitmap?, currentVersion: Int): String? {
    val depth = rule.getDepth()
    if ((depth == null || depth.isEmpty()) && rule.getResourceName().isNullOrEmpty()) {
        return "无定位锚点"
    }
    if (rule.isModifyRule() && !rule.hasModifications()) return "空修改"
    if (rule.matchVersionCode > 0 && rule.matchVersionCode != currentVersion) return "版本不符"
    if (!rule.imagePath.isNullOrEmpty() && bitmap == null) return "截图丢失"
    return null
}

internal fun scopeDisplayName(activityClass: String?): String = when {
    activityClass == GmConstants.SCOPE_FLOATING_OVERLAY -> "悬浮窗"
    activityClass == GmConstants.SCOPE_FLOATING_DIALOG -> "对话框"
    activityClass == GmConstants.SCOPE_FLOATING_POPUP -> "弹出窗口"
    activityClass == GmConstants.SCOPE_FLOATING_WINDOW -> "悬浮窗"
    activityClass == null -> ""
    else -> activityClass.substring(activityClass.lastIndexOf('.') + 1)
}

internal fun ruleTitle(context: Context, rule: RuleRecord): String {
    val type = context.getString(if (rule.isRemoveRule()) R.string.rule_type_remove else R.string.rule_type_modify)
    val activityClass = rule.getActivityClass()
    val activityName = scopeDisplayName(activityClass)
    return "[" + type + "] " + context.getString(R.string.field_activity, activityName)
}

internal fun ruleSummary(context: Context, rule: RuleRecord): String {
    val sb = StringBuilder()
    if (!rule.alias.isNullOrEmpty()) {
        sb.append(context.getString(R.string.field_rule_alias, rule.alias))
    }
    if (rule.isRemoveRule()) {
        sb.append(context.getString(R.string.field_view, rule.getViewClass()))
    } else {
        val mods = ArrayList<String>()
        if (rule.isWidthModified()) mods.add(context.getString(R.string.modify_detail_width, rule.getModWidth()))
        if (rule.isHeightModified()) mods.add(context.getString(R.string.modify_detail_height, rule.getModHeight()))
        if (rule.isAlphaModified()) {
            mods.add(
                context.getString(
                    R.string.modify_detail_alpha,
                    String.format(Locale.getDefault(), "%.1f", rule.getModAlpha()),
                ),
            )
        }
        if (rule.isPositionModified()) {
            mods.add(context.getString(R.string.modify_detail_position, rule.getModXOffset(), rule.getModYOffset()))
        }
        if (rule.isTextModified()) mods.add(context.getString(R.string.modify_detail_text))
        if (rule.isTextSizeModified()) {
            mods.add(context.getString(R.string.modify_detail_text_size, rule.getModTextSize()))
        }
        if (rule.isImageModified()) mods.add(context.getString(R.string.modify_detail_image))
        if (mods.isNotEmpty()) sb.append(mods.joinToString("\n"))
        sb.append("\n").append(context.getString(R.string.field_view, rule.getViewClass()))
        sb.append(" ").append(context.getString(R.string.field_depth, Arrays.toString(rule.getDepth())))
    }
    if (rule.isRepeatable()) {
        sb.append("\n").append(context.getString(R.string.rule_repeatable_badge))
    }
    return sb.toString()
}
