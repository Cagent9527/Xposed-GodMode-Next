package com.kaisar.xposed.godmode.ui.compose

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import java.io.BufferedInputStream
import java.util.zip.ZipInputStream
import org.json.JSONObject
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.kaisar.xposed.godmode.R
import com.kaisar.xposed.godmode.backup.RuleBackupManager
import com.kaisar.xposed.godmode.editor.RuleEditorClient
import com.kaisar.xposed.godmode.editor.toolbar.ToolbarPrefsManager
import com.kaisar.xposed.godmode.engine.util.Logger
import com.kaisar.xposed.godmode.ipc.RuleReader
import com.kaisar.xposed.godmode.ipc.RuleServiceContract
import com.kaisar.xposed.godmode.rule.RuleRecord
import com.kaisar.xposed.godmode.ui.model.SharedViewModel
import com.kaisar.xposed.godmode.util.AppInfoHelper
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val TAG = "SettingsScreen"
private const val TOOLBAR_PREFS = "toolbar_prefs"
private const val TOOLBAR_HIDDEN_ITEMS = "toolbar_hidden_items"

@Composable
fun SettingsScreen(
    host: AppHost,
    masterEnabled: Boolean,
    masterSwitchEnabled: Boolean,
    onMasterChange: (Boolean) -> Unit,
    onOpenAbout: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenDiagnostics: () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
) {
    val context = host.context
    val vm = host.vm
    val scrollBehavior = MiuixScrollBehavior()

    var hideIcon by remember { mutableStateOf(vm.isIconHidden(context)) }
    var hiddenToolbar by remember { mutableStateOf<Set<String>>(emptySet()) }
    var progress by remember { mutableStateOf<String?>(null) }
    var backupQueue by remember { mutableStateOf<List<String>>(emptyList()) }

    val toolbarKeys = remember(context) {
        listOf(
            context.getString(R.string.pref_key_show_info_flow_mode),
            context.getString(R.string.pref_key_show_remove_mode),
            context.getString(R.string.pref_key_show_modify_mode),
        )
    }

    LaunchedEffect(Unit) {
        hiddenToolbar = loadAuthoritativeHiddenItems(context)
    }

    val startRestore: (Uri) -> Unit = { uri ->
        host.showMessage(context.getString(R.string.menu_title_restore_rules) + "...")
        vm.restoreRules(
            uri,
            object : SharedViewModel.RestoreCallback {
                override fun onSuccess(report: RuleBackupManager.RestoreReport) {
                    host.showDialog(
                        DialogSpec.Info(
                            title = context.getString(R.string.restore_result_title),
                            message = context.getString(
                                R.string.restore_result_message,
                                report.committed,
                                report.failed(),
                            ),
                        ),
                    )
                }

                override fun onFailure(e: Exception) {
                    host.showMessage(context.getString(R.string.snack_bar_msg_restore_rules_fail))
                }
            },
        )
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            // 先读 manifest.json 给出恢复预览，再让用户确认
            val summary = readBackupSummary(context, uri)
            host.showDialog(
                DialogSpec.Confirm(
                    title = context.getString(R.string.restore_confirm_title),
                    message = if (summary != null) {
                        context.getString(R.string.restore_confirm_message, summary.first, summary.second)
                    } else {
                        context.getString(R.string.restore_confirm_unknown)
                    },
                    onConfirm = { startRestore(uri) },
                ),
            )
        }
    }

    val saveAllLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        val queue = backupQueue
        backupQueue = emptyList()
        if (queue.isEmpty()) {
            host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
            return@rememberLauncherForActivityResult
        }
        try {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: Exception) {
            Logger.w(TAG, "saveAllRules: take permission failed", e)
        }
        val runner = BackupRunner(
            vm = vm,
            context = context,
            onProgress = { progress = it },
            onDone = { message ->
                progress = null
                host.showMessage(message)
            },
        )
        runner.start(treeUri, queue)
    }

    val startSaveAll: () -> Unit = {
        val appRules = vm.appRules.value
        if (appRules == null || appRules.isEmpty()) {
            host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
        } else {
            val packages = appRules.entries
                .filter { !it.value.isNullOrEmpty() }
                .map { it.key }
            if (packages.isEmpty()) {
                host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
            } else {
                backupQueue = packages
                try {
                    saveAllLauncher.launch(null)
                } catch (e: Exception) {
                    backupQueue = emptyList()
                    Logger.w(TAG, "saveAllRules: launch tree picker failed", e)
                    host.showMessage(context.getString(R.string.snack_bar_msg_backup_rule_fail))
                }
            }
        }
    }

    val toggleToolbarOption: (String, Boolean) -> Unit = { key, enabled ->
        if (saveToolbarPreference(key, enabled)) {
            hiddenToolbar = loadAuthoritativeHiddenItems(context)
        } else {
            host.showMessage(context.getString(R.string.snack_bar_msg_save_toolbar_fail))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.toolbar_settings_title),
                largeTitle = stringResource(R.string.toolbar_settings_title),
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = bottomBar,
        snackbarHost = { SnackbarHost(host.snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .padding(padding),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            item(key = "appearance_title") {
                SmallTitle(stringResource(R.string.settings_section_appearance))
            }
            item(key = "appearance_card") {
                val prefs = PreferenceManager.getDefaultSharedPreferences(context)
                val darkKey = context.getString(R.string.pref_key_theme_system_dark)
                val dynamicKey = context.getString(R.string.pref_key_theme_dynamic)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    BasicComponent(
                        title = stringResource(R.string.settings_theme_follow_system_dark),
                        summary = stringResource(R.string.settings_theme_follow_system_dark_desc),
                        endActions = {
                            Switch(
                                checked = prefs.getBoolean(darkKey, false),
                                onCheckedChange = { checked ->
                                    prefs.edit().putBoolean(darkKey, checked).apply()
                                },
                            )
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.settings_theme_dynamic_color),
                        summary = stringResource(R.string.settings_theme_dynamic_color_desc),
                        endActions = {
                            Switch(
                                checked = prefs.getBoolean(dynamicKey, false),
                                onCheckedChange = { checked ->
                                    prefs.edit().putBoolean(dynamicKey, checked).apply()
                                },
                            )
                        },
                    )
                }
            }
            item(key = "general_title") {
                SmallTitle(stringResource(R.string.pref_header_general))
            }
            item(key = "general_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    BasicComponent(
                        title = stringResource(R.string.app_name),
                        summary = stringResource(R.string.pref_description_god_mode),
                        endActions = {
                            Switch(
                                checked = masterEnabled,
                                onCheckedChange = onMasterChange,
                                enabled = masterSwitchEnabled,
                            )
                        },
                    )
                }
            }
            item(key = "features_title") {
                SmallTitle(stringResource(R.string.settings_category_features))
            }
            item(key = "features_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    BasicComponent(
                        title = stringResource(R.string.pref_restore_rules),
                        onClick = {
                            try {
                                restoreLauncher.launch(arrayOf("*/*"))
                            } catch (e: Exception) {
                                Logger.w(TAG, "restore launch failed", e)
                                host.showMessage(context.getString(R.string.snack_bar_msg_restore_rules_fail))
                            }
                        },
                        endActions = { ChevronIcon() },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.settings_save_all_rules),
                        summary = stringResource(R.string.settings_save_all_rules_desc),
                        onClick = startSaveAll,
                        endActions = { ChevronIcon() },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.menu_icon_switch_hide),
                        endActions = {
                            Switch(
                                checked = hideIcon,
                                onCheckedChange = { checked ->
                                    hideIcon = checked
                                    vm.setIconHidden(context, checked)
                                },
                            )
                        },
                    )
                }
            }
            val progressText = progress
            if (progressText != null) {
                item(key = "progress") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        BasicComponent(
                            title = "正在保存规则",
                            summary = progressText,
                        )
                    }
                }
            }
            item(key = "toolbar_title") {
                SmallTitle(stringResource(R.string.settings_customize_toolbar))
            }
            item(key = "toolbar_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    val toolbarTitles = listOf(
                        R.string.toolbar_info_flow_mode,
                        R.string.toolbar_remove_mode,
                        R.string.toolbar_modify_mode,
                    )
                    toolbarTitles.forEachIndexed { index, titleRes ->
                        if (index > 0) {
                            HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                        }
                        val key = toolbarKeys[index]
                        BasicComponent(
                            title = stringResource(titleRes),
                            endActions = {
                                Switch(
                                    checked = !hiddenToolbar.contains(key),
                                    onCheckedChange = { enabled -> toggleToolbarOption(key, enabled) },
                                )
                            },
                        )
                    }
                    val scale = hiddenToolbar.firstOrNull { it.startsWith(TOKEN_SCALE) }
                        ?.substringAfter("=")?.toFloatOrNull() ?: 1f
                    val alpha = hiddenToolbar.firstOrNull { it.startsWith(TOKEN_ALPHA) }
                        ?.substringAfter("=")?.toFloatOrNull() ?: 1f
                    val leftSide = hiddenToolbar.contains("toolbar_side=left")

                    // 本地草稿值：拖动时实时刷新预览，松手才写回偏好
                    var scaleDraft by remember { mutableStateOf(scale) }
                    var alphaDraft by remember { mutableStateOf(alpha) }
                    var sideDraft by remember { mutableStateOf(leftSide) }
                    LaunchedEffect(scale, alpha, leftSide) {
                        scaleDraft = scale
                        alphaDraft = alpha
                        sideDraft = leftSide
                    }

                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            text = stringResource(R.string.settings_toolbar_scale) + "  " +
                                (scaleDraft * 100).toInt() + "%",
                            fontSize = 15.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Slider(
                            value = scaleDraft,
                            onValueChange = { scaleDraft = it },
                            valueRange = 0.6f..1.4f,
                            onValueChangeFinished = {
                                setToolbarToken(TOKEN_SCALE, scaleDraft.toString())
                                hiddenToolbar = loadAuthoritativeHiddenItems(context)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            text = stringResource(R.string.settings_toolbar_alpha) + "  " +
                                (alphaDraft * 100).toInt() + "%",
                            fontSize = 15.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Slider(
                            value = alphaDraft,
                            onValueChange = { alphaDraft = it },
                            valueRange = 0.3f..1f,
                            onValueChangeFinished = {
                                setToolbarToken(TOKEN_ALPHA, alphaDraft.toString())
                                hiddenToolbar = loadAuthoritativeHiddenItems(context)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            text = stringResource(R.string.settings_toolbar_side),
                            fontSize = 15.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.size(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(true to R.string.settings_toolbar_side_left, false to R.string.settings_toolbar_side_right)
                                .forEach { (isLeft, labelRes) ->
                                    val selected = sideDraft == isLeft
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                                else MiuixTheme.colorScheme.surfaceContainerHigh,
                                            )
                                            .clickable {
                                                sideDraft = isLeft
                                                setToolbarToken(TOKEN_SIDE, if (isLeft) "left" else null)
                                                hiddenToolbar = loadAuthoritativeHiddenItems(context)
                                            }
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = stringResource(labelRes),
                                            fontSize = 13.sp,
                                            color = if (selected) MiuixTheme.colorScheme.primary
                                            else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            text = stringResource(R.string.settings_toolbar_preview),
                            fontSize = 15.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.size(8.dp))
                        ToolbarStylePreview(
                            scale = scaleDraft,
                            alpha = alphaDraft,
                            leftSide = sideDraft,
                            showInfoFlow = !hiddenToolbar.contains(toolbarKeys[0]),
                            showRemove = !hiddenToolbar.contains(toolbarKeys[1]),
                            showModify = !hiddenToolbar.contains(toolbarKeys[2]),
                        )
                    }
                }
            }
            item(key = "more_title") {
                SmallTitle("更多")
            }
            item(key = "more_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    BasicComponent(
                        title = stringResource(R.string.pref_title_guide),
                        summary = stringResource(R.string.pref_description_guide),
                        onClick = onOpenGuide,
                        endActions = { ChevronIcon() },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.pref_title_about),
                        summary = stringResource(R.string.pref_description_about),
                        onClick = onOpenAbout,
                        endActions = { ChevronIcon() },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.settings_diagnostics_entry),
                        summary = stringResource(R.string.settings_diagnostics_desc),
                        onClick = onOpenDiagnostics,
                        endActions = { ChevronIcon() },
                    )
                }
            }
        }
    }
}

/** 逐个包顺序导出备份到 SAF 目录（对应原 SettingsFragment 的 Group B 流程）。 */
private class BackupRunner(
    private val vm: SharedViewModel,
    private val context: Context,
    private val onProgress: (String) -> Unit,
    private val onDone: (String) -> Unit,
) {
    private var queue: List<String> = emptyList()
    private var index = 0
    private var success = 0
    private var failed = 0
    private var treeUri: Uri? = null

    fun start(treeUri: Uri, queue: List<String>) {
        this.treeUri = treeUri
        this.queue = queue
        index = 0
        success = 0
        failed = 0
        next()
    }

    private fun next() {
        val uri = treeUri ?: return
        if (index >= queue.size) {
            onDone(context.getString(R.string.snack_bar_msg_backup_all_result, success, failed))
            return
        }
        onProgress(
            context.getString(R.string.settings_save_all_rules_desc) + " (" + index + "/" + queue.size + ")",
        )
        val packageName = queue[index]
        val actRules = vm.appRules.value?.get(packageName)
        if (actRules == null || actRules.isEmpty()) {
            failed++
            index++
            next()
            return
        }
        val rules = ArrayList<RuleRecord>()
        actRules.values.forEach { rules.addAll(it) }
        try {
            val filename = AppInfoHelper.generateBackupFilename(context, packageName)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(
                uri,
                DocumentsContract.getTreeDocumentId(uri),
            )
            val docUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                "application/zip",
                filename,
            )
            if (docUri == null) {
                failed++
                index++
                next()
                return
            }
            vm.backupRules(
                docUri,
                packageName,
                rules,
                object : SharedViewModel.ResultCallback {
                    override fun onSuccess(count: Int) {
                        success++
                        index++
                        next()
                    }

                    override fun onFailure(e: Exception) {
                        failed++
                        index++
                        next()
                    }
                },
            )
        } catch (e: Exception) {
            Logger.w(TAG, "saveAllRules: backup exception package=$packageName", e)
            failed++
            index++
            next()
        }
    }
}

private const val TOKEN_SCALE = "toolbar_scale="
private const val TOKEN_ALPHA = "toolbar_alpha="
private const val TOKEN_SIDE = "toolbar_side="

/** 读写工具条外观 token（复用隐藏项字符串通道，注入进程端由 ToolbarVisibilityController 解析）。 */
private fun setToolbarToken(prefix: String, value: String?): Boolean {
    val current = RuleReader.getDefault().getToolbarHiddenItems(RuleServiceContract.GLOBAL_SCOPE) ?: ""
    val tokens = ToolbarPrefsManager.parseHiddenItems(current).toMutableSet()
    tokens.removeAll { it.startsWith(prefix) }
    if (value != null) tokens.add(prefix + value)
    return RuleEditorClient.getInstance().setToolbarHiddenItems(tokens.joinToString(","))
}

/** 只读备份包里的 manifest.json，返回 (packageName, ruleCount)。 */
private fun readBackupSummary(context: Context, uri: Uri): Pair<String, Int>? {
    return try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.substringAfterLast('/') == "manifest.json") {
                        val text = zip.readBytes().toString(Charsets.UTF_8)
                        val json = JSONObject(text)
                        val pkg = json.optString("packageName", "")
                        val count = json.optJSONArray("rules")?.length() ?: 0
                        return Pair(pkg, count)
                    }
                    entry = zip.nextEntry
                }
                null
            }
        }
    } catch (t: Throwable) {
        null
    }
}

private fun saveToolbarPreference(key: String, enabled: Boolean): Boolean {
    val current = RuleReader.getDefault().getToolbarHiddenItems(RuleServiceContract.GLOBAL_SCOPE) ?: ""
    val hidden = ToolbarPrefsManager.parseHiddenItems(current).toMutableSet()
    if (!enabled) hidden.add(key) else hidden.remove(key)
    return RuleEditorClient.getInstance().setToolbarHiddenItems(hidden.joinToString(","))
}

private fun loadAuthoritativeHiddenItems(context: Context): Set<String> {
    var authoritative = RuleReader.getDefault().getToolbarHiddenItems(RuleServiceContract.GLOBAL_SCOPE)
    val legacy = context.getSharedPreferences(TOOLBAR_PREFS, Context.MODE_PRIVATE)
    if (authoritative == null) {
        val legacyValue = readLegacyToolbarValue(legacy)
        if (!legacyValue.isNullOrEmpty() && RuleEditorClient.getInstance().setToolbarHiddenItems(legacyValue)) {
            authoritative = legacyValue
            legacy.edit().clear().apply()
        } else if (legacyValue.isNullOrEmpty()) {
            legacy.edit().clear().apply()
        }
    } else {
        legacy.edit().clear().apply()
    }
    return ToolbarPrefsManager.parseHiddenItems(authoritative)
}

private fun readLegacyToolbarValue(sp: SharedPreferences): String {
    val raw = sp.all[TOOLBAR_HIDDEN_ITEMS]
    return when (raw) {
        is Set<*> -> raw.joinToString(",") { it.toString() }
        is String -> raw
        else -> ""
    }
}


/** 工具条外观预览：按当前缩放 / 透明度 / 左右侧实时渲染一个迷你工具条。 */
@Composable
private fun ToolbarStylePreview(
    scale: Float,
    alpha: Float,
    leftSide: Boolean,
    showInfoFlow: Boolean,
    showRemove: Boolean,
    showModify: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MiuixTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier
                .align(if (leftSide) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 12.dp)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(if (leftSide) 0f else 1f, 0.5f)
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }
                .width(64.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MiuixTheme.colorScheme.surface)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 信息流模式（文字按钮，48dp 高）
            if (showInfoFlow) {
                PreviewModeButton(R.string.toolbar_info_flow_mode)
                Spacer(Modifier.size(4.dp))
            }
            // 移除模式 + 展开的子菜单（图标按钮）
            if (showRemove) {
                PreviewModeButton(R.string.toolbar_remove_mode)
                Spacer(Modifier.size(4.dp))
                PreviewIconButton(R.drawable.ic_block)
                Spacer(Modifier.size(4.dp))
                PreviewIconButton(R.drawable.ic_block_similar)
                Spacer(Modifier.size(4.dp))
                PreviewIconButton(R.drawable.ic_preview)
                Spacer(Modifier.size(4.dp))
                PreviewIconButton(R.drawable.ic_magnifier)
                Spacer(Modifier.size(4.dp))
            }
            // 修改模式 + 展开的子菜单
            if (showModify) {
                PreviewModeButton(R.string.toolbar_modify_mode)
                Spacer(Modifier.size(4.dp))
                PreviewIconButton(R.drawable.ic_modify)
                Spacer(Modifier.size(4.dp))
                PreviewIconButton(R.drawable.ic_preview)
                Spacer(Modifier.size(4.dp))
            }
            PreviewIconButton(R.drawable.ic_undo)
        }
    }
}

@Composable
private fun PreviewModeButton(labelRes: Int) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(labelRes),
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 2,
        )
    }
}

@Composable
private fun PreviewIconButton(drawableRes: Int) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(drawableRes),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onSurface),
            contentScale = ContentScale.Fit,
        )
    }
}

@Composable
private fun PreviewToolbarButton(labelRes: Int, icon: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 4.dp, vertical = if (icon) 7.dp else 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(labelRes),
            fontSize = 7.sp,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}
