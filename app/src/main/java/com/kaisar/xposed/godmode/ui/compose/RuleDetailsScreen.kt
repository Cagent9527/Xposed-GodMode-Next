package com.kaisar.xposed.godmode.ui.compose

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaisar.xposed.godmode.R
import com.kaisar.xposed.godmode.engine.rule.RemoveEffect
import com.kaisar.xposed.godmode.engine.util.GmConstants
import com.kaisar.xposed.godmode.rule.RuleRecord
import com.kaisar.xposed.godmode.ui.EditModeController
import com.kaisar.xposed.godmode.ui.model.SharedViewModel
import com.kaisar.xposed.godmode.util.AppInfoHelper
import com.kaisar.xposed.godmode.util.Clipboard
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Arrays
import java.util.Locale

@Composable
fun RuleDetailsScreen(host: AppHost, packageName: String, index: Int, rules: List<RuleRecord>) {
    val context = host.context
    val label = rememberAppLabel(packageName)
    val scrollBehavior = MiuixScrollBehavior()

    var currentIndex by remember(rules.size) {
        mutableStateOf(if (rules.isEmpty()) 0 else index.coerceIn(0, rules.lastIndex))
    }
    var showActionDialog by remember { mutableStateOf(false) }
    var pendingBackup by remember { mutableStateOf<RuleRecord?>(null) }

    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        val rule = pendingBackup
        pendingBackup = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (rule == null) {
            host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
            return@rememberLauncherForActivityResult
        }
        host.vm.backupRules(
            uri,
            rule.packageName,
            listOf(rule),
            object : SharedViewModel.ResultCallback {
                override fun onSuccess(count: Int) {
                    host.showMessage(context.getString(R.string.snack_bar_msg_backup_done_format, count))
                }

                override fun onFailure(e: Exception) {
                    host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
                }
            },
        )
    }

    // 规则变少时收敛页码；全部删除则退出详情
    LaunchedEffect(rules.size) {
        if (rules.isEmpty()) {
            host.pop()
        } else if (currentIndex > rules.lastIndex) {
            currentIndex = rules.lastIndex
        }
    }

    val currentRule = rules.getOrNull(currentIndex)

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.title_rule_details) +
                    if (rules.size > 1) " (${currentIndex + 1}/${rules.size})" else "",
                largeTitle = label,
                subtitle = packageName,
                scrollBehavior = scrollBehavior,
                navigationIcon = { BackIconButton { host.pop() } },
                actions = {
                    IconButton(onClick = { showActionDialog = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_miuix_more),
                            contentDescription = stringResource(R.string.ui_more),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(host.snackbarHostState) },
    ) { padding ->
        val rule = currentRule
        if (rule == null) {
            Box(Modifier.fillMaxSize().padding(padding))
        } else {
            RuleDetailsPage(
                host = host,
                packageName = packageName,
                initialRule = rule,
                scrollBehavior = scrollBehavior,
                modifier = Modifier.fillMaxSize().padding(padding),
                hasPrev = currentIndex > 0,
                hasNext = currentIndex < rules.lastIndex,
                onPrev = { if (currentIndex > 0) currentIndex -= 1 },
                onNext = { if (currentIndex < rules.lastIndex) currentIndex += 1 },
            )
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
                    title = stringResource(R.string.menu_backup_rule),
                    onClick = {
                        showActionDialog = false
                        val rule = currentRule
                        if (rule == null) {
                            host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
                        } else {
                            pendingBackup = rule
                            try {
                                backupLauncher.launch(
                                    AppInfoHelper.generateBackupFilename(context, packageName),
                                )
                            } catch (e: Exception) {
                                pendingBackup = null
                                host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
                            }
                        }
                    },
                )
                HorizontalDivider()
                BasicComponent(
                    title = stringResource(R.string.menu_copy_rule_info),
                    onClick = {
                        showActionDialog = false
                        val rule = currentRule
                        if (rule != null) {
                            val copied = Clipboard.putContent(context, ruleInfoText(context, rule))
                            host.showMessage(
                                context.getString(
                                    if (copied) R.string.snack_bar_msg_rule_copied
                                    else R.string.snack_bar_msg_copy_failed,
                                ),
                            )
                        }
                    },
                )
                HorizontalDivider()
                BasicComponent(
                    title = stringResource(R.string.menu_open_target_app),
                    onClick = {
                        showActionDialog = false
                        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
                            ?: Intent().setPackage(packageName)
                        try {
                            context.startActivity(
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        } catch (e: Exception) {
                            host.showMessage(context.getString(R.string.snack_bar_msg_open_app_fail))
                        }
                    },
                )
                HorizontalDivider()
                BasicComponent(
                    title = stringResource(R.string.rule_details_reedit),
                    onClick = {
                        showActionDialog = false
                        try {
                            EditModeController.setEditModeEnabled(context, true)
                            EditModeController.startNotificationService(context)
                            if (!launchApp(context, packageName)) {
                                host.showMessage(context.getString(R.string.snack_bar_msg_open_app_fail))
                            }
                        } catch (e: Exception) {
                            host.showMessage(context.getString(R.string.snack_bar_msg_open_app_fail))
                        }
                    },
                )
                HorizontalDivider()
                BasicComponent(
                    title = stringResource(R.string.menu_delete_rule),
                    onClick = {
                        showActionDialog = false
                        val rule = currentRule
                        if (rule != null) {
                            host.showDialog(
                                DialogSpec.Confirm(
                                    title = context.getString(R.string.hey_guy),
                                    message = context.getString(R.string.album_confirm_delete_rule),
                                    onConfirm = {
                                        if (host.vm.deleteRule(rule)) {
                                            host.pop()
                                        } else {
                                            host.showMessage(
                                                context.getString(R.string.snack_bar_msg_revert_rule_fail),
                                            )
                                        }
                                    },
                                ),
                            )
                        }
                    },
                )
            }
        }
    }
}

/** 复制到剪贴板的规则摘要文本。 */
internal fun ruleInfoText(context: Context, rule: RuleRecord): String {
    val sb = StringBuilder()
    sb.append(ruleTitle(context, rule)).append('\n')
    if (!rule.alias.isNullOrEmpty()) sb.append("别名: ").append(rule.alias).append('\n')
    sb.append("应用: ").append(rule.packageName).append('\n')
    val scopeLabel = when (rule.getActivityClass()) {
        GmConstants.SCOPE_FLOATING_WINDOW -> "悬浮窗"
        else -> rule.getActivityClass() ?: ""
    }
    sb.append("界面: ").append(scopeLabel).append('\n')
    sb.append("控件: ").append(rule.getViewClass() ?: "").append('\n')
    rule.getResourceName()?.takeIf { it.isNotEmpty() }?.let { sb.append("资源: ").append(it).append('\n') }
    rule.getText()?.takeIf { it.isNotEmpty() }?.let { sb.append("文本: ").append(it).append('\n') }
    if (rule.x >= 0 && rule.y >= 0) {
        sb.append("边界: ").append(Rect(rule.x, rule.y, rule.x + rule.width, rule.y + rule.height).toShortString()).append('\n')
    }
    sb.append("深度: ").append(Arrays.toString(rule.getDepth())).append('\n')
    if (rule.isRemoveRule()) {
        sb.append("可见方式: ").append(visibilityLabel(context, rule.getVisibility())).append('\n')
    } else {
        sb.append(ruleSummary(context, rule))
    }
    return sb.toString()
}

@Composable
private fun RuleDetailsPage(
    host: AppHost,
    packageName: String,
    initialRule: RuleRecord,
    scrollBehavior: ScrollBehavior,
    modifier: Modifier = Modifier,
    hasPrev: Boolean = false,
    hasNext: Boolean = false,
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {},
) {
    val context = host.context
    val label = rememberAppLabel(packageName)
    val icon = rememberAppIcon(packageName)

    var rule by remember(initialRule.slotKey(initialRule.packageName)) { mutableStateOf(initialRule) }
    // 以规则服务回传的最新数据为准（服务拒绝修改时会回退到权威值）
    LaunchedEffect(initialRule) {
        if (!initialRule.contentEquals(rule) &&
            initialRule.slotKey(initialRule.packageName) == rule.slotKey(rule.packageName)
        ) {
            rule = initialRule
        }
    }

    val bitmap = rememberRuleBitmap(rule.imagePath, 1080)
    var previewExpanded by remember(rule.slotKey(rule.packageName)) { mutableStateOf(false) }

    var showAliasDialog by remember { mutableStateOf(false) }
    var aliasDraft by remember { mutableStateOf(TextFieldValue("")) }
    var showVisibilityDialog by remember { mutableStateOf(false) }

    val updateRule: (RuleRecord) -> Unit = { updated ->
        rule = updated
        host.vm.updateRule(updated)
    }

    LazyColumn(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
    ) {
        item(key = "header") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(icon, 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = context.getString(
                                    if (rule.isRemoveRule()) R.string.rule_type_remove
                                    else R.string.rule_type_modify,
                                ),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = label,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.size(2.dp))
                        Text(
                            text = packageName,
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (hasPrev || hasNext) {
            item(key = "rule_nav") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (hasPrev) {
                        TextButton(
                            text = stringResource(R.string.rule_details_prev_rule),
                            onClick = onPrev,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (hasNext) {
                        TextButton(
                            text = stringResource(R.string.rule_details_next_rule),
                            onClick = onNext,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        item(key = "preview") {
            if (bitmap != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    onClick = { previewExpanded = !previewExpanded },
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (previewExpanded) Modifier
                                    else Modifier.height(200.dp),
                                )
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = if (previewExpanded) ContentScale.FillWidth
                            else ContentScale.Crop,
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = stringResource(
                                if (previewExpanded) R.string.rule_details_preview_collapse
                                else R.string.rule_details_preview_expand,
                            ),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        item(key = "basic_title") { SmallTitle(stringResource(R.string.rule_details_section_basic)) }

        item(key = "basic_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                val createTime = remember(rule.timestamp) {
                    val formatter = DateTimeFormatter
                        .ofPattern("yyyy/MM/dd HH:mm:ss")
                        .withLocale(Locale.getDefault())
                    formatter.format(
                        Instant.ofEpochMilli(rule.timestamp)
                            .atZone(ZoneId.systemDefault())
                            .toLocalDateTime(),
                    )
                }
                val matchVersion = if (!rule.matchVersionName.isNullOrEmpty()) {
                    "$label ${rule.matchVersionName}"
                } else {
                    label
                }
                val activity = when (rule.getActivityClass()) {
                    GmConstants.SCOPE_FLOATING_WINDOW -> "悬浮窗"
                    else -> rule.getActivityClass()?.takeIf { it.isNotEmpty() } ?: "None"
                }
                val aliasSummary = rule.alias?.takeIf { it.isNotEmpty() }
                    ?: stringResource(R.string.rule_details_set_alias)

                BasicComponent(
                    title = stringResource(R.string.rule_details_field_create_time),
                    summary = createTime,
                )
                HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                BasicComponent(
                    title = stringResource(R.string.rule_details_field_generate_version),
                    summary = matchVersion,
                )
                HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                BasicComponent(
                    title = stringResource(R.string.rule_details_field_activity),
                    summary = activity,
                )
                HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                BasicComponent(
                    title = stringResource(R.string.rule_details_field_alias),
                    summary = aliasSummary,
                    onClick = {
                        aliasDraft = TextFieldValue(rule.alias ?: "")
                        showAliasDialog = true
                    },
                    endActions = { ChevronIcon() },
                )
                HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                BasicComponent(
                    title = stringResource(R.string.rule_details_field_enabled),
                    summary = stringResource(R.string.rule_details_enabled_summary),
                    endActions = {
                        Switch(
                            checked = rule.isEnabled(),
                            onCheckedChange = { checked ->
                                if (checked != rule.isEnabled()) {
                                    updateRule(rule.withEnabled(checked))
                                }
                            },
                        )
                    },
                )
                if (rule.isRepeatable()) {
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.rule_details_field_repeatable),
                        summary = stringResource(R.string.rule_details_repeatable_summary),
                    )
                }

                val boundsText = if (rule.x >= 0 && rule.y >= 0) {
                    remember(rule.x, rule.y, rule.width, rule.height) {
                        Rect(rule.x, rule.y, rule.x + rule.width, rule.y + rule.height).toShortString()
                    }
                } else {
                    null
                }
                if (boundsText != null) {
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.rule_details_field_view_bounds),
                        summary = boundsText,
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                BasicComponent(
                    title = stringResource(R.string.rule_details_field_view_type),
                    summary = rule.getViewClass() ?: "",
                )
                HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                BasicComponent(
                    title = stringResource(R.string.rule_details_field_view_depth),
                    summary = Arrays.toString(rule.getDepth()),
                )

                val resourceName = rule.getResourceName()
                if (!resourceName.isNullOrEmpty() && !rule.isRepeatable()) {
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.rule_details_field_ignore_depth),
                        summary = stringResource(R.string.rule_details_ignore_depth_summary),
                        endActions = {
                            Switch(
                                checked = rule.isIgnoreDepth(),
                                onCheckedChange = { checked ->
                                    if (checked != rule.isIgnoreDepth()) {
                                        val spec = rule.getMatchSpec().toBuilder()
                                            .ignoreDepth(checked)
                                            .build()
                                        updateRule(rule.withMatchSpec(spec))
                                    }
                                },
                            )
                        },
                    )
                }

                if (!resourceName.isNullOrEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.rule_details_field_res_name),
                        summary = resourceName,
                    )
                }

                val textValue = rule.getText()
                if (!textValue.isNullOrEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.rule_details_field_text),
                        summary = textValue,
                    )
                }

                val description = rule.getDescription()
                if (!description.isNullOrEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.rule_details_field_description),
                        summary = description,
                    )
                }

                if (rule.isRemoveRule()) {
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.rule_details_field_visible),
                        summary = visibilityLabel(context, rule.getVisibility()),
                        onClick = { showVisibilityDialog = true },
                        endActions = { ChevronIcon() },
                    )
                }
            }
        }

        val modifyItems = buildList {
            if (rule.isModifyRule()) {
                if (rule.isWidthModified()) {
                    add(R.string.modify_width to rule.getModWidth().toString())
                }
                if (rule.isHeightModified()) {
                    add(R.string.modify_height to rule.getModHeight().toString())
                }
                if (rule.isAlphaModified()) {
                    add(
                        R.string.modify_alpha to String.format(
                            Locale.getDefault(),
                            "%.2f",
                            rule.getModAlpha(),
                        ),
                    )
                }
                if (rule.isPositionModified()) {
                    add(
                        R.string.modify_position to String.format(
                            Locale.getDefault(),
                            "(%d, %d)",
                            rule.getModXOffset(),
                            rule.getModYOffset(),
                        ),
                    )
                }
                val modText = rule.getModText()
                if (rule.isTextModified() && !modText.isNullOrEmpty()) {
                    add(R.string.modify_text to modText)
                }
                if (rule.isTextSizeModified()) {
                    add(
                        R.string.modify_text_size to String.format(
                            Locale.getDefault(),
                            "%.1fpx",
                            rule.getModTextSize(),
                        ),
                    )
                }
                val modImage = rule.getModImagePath()
                if (rule.isImageModified() && !modImage.isNullOrEmpty()) {
                    add(R.string.modify_image_pick to modImage)
                }
            }
        }

        if (modifyItems.isNotEmpty()) {
            item(key = "modify_title") { SmallTitle(stringResource(R.string.rule_details_section_modify)) }
            item(key = "modify_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    modifyItems.forEachIndexed { index, (titleRes, summary) ->
                        if (index > 0) {
                            HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                        }
                        BasicComponent(
                            title = stringResource(titleRes),
                            summary = summary,
                        )
                    }
                }
            }
        }
    }

    if (showAliasDialog) {
        OverlayDialog(
            show = true,
            title = stringResource(R.string.rule_details_set_alias),
            onDismissRequest = { showAliasDialog = false },
            onDismissFinished = { showAliasDialog = false },
        ) {
            Column {
                TextField(
                    value = aliasDraft,
                    onValueChange = { aliasDraft = it },
                    label = stringResource(R.string.rule_details_field_alias),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(
                        text = stringResource(android.R.string.cancel),
                        onClick = { showAliasDialog = false },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(android.R.string.ok),
                        onClick = {
                            showAliasDialog = false
                            val newAlias = aliasDraft.text
                            if (newAlias != (rule.alias ?: "")) {
                                updateRule(rule.withAlias(newAlias))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }

    if (showVisibilityDialog) {
        val entries = stringArrayResource(R.array.visible_entries)
        val values = stringArrayResource(R.array.visible_values)
        OverlayDialog(
            show = true,
            title = stringResource(R.string.rule_details_field_visible),
            onDismissRequest = { showVisibilityDialog = false },
            onDismissFinished = { showVisibilityDialog = false },
        ) {
            Column {
                entries.forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider()
                    val value = values.getOrNull(index)?.toIntOrNull()
                    BasicComponent(
                        title = entry,
                        onClick = {
                            showVisibilityDialog = false
                            if (value != null && value != rule.getVisibility()) {
                                updateRule(rule.withEffect(RemoveEffect.of(value)))
                            }
                        },
                        endActions = {
                            if (value == rule.getVisibility()) {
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
}

private fun visibilityLabel(context: Context, visibility: Int): String = when (visibility) {
    4 -> context.getString(R.string.rule_details_invisible)
    8 -> context.getString(R.string.rule_details_gone)
    else -> visibility.toString()
}
