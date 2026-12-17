package com.kaisar.xposed.godmode.ui.compose

import android.content.Context
import android.content.Intent
import android.widget.Toast
import android.content.pm.ApplicationInfo
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaisar.xposed.godmode.R
import com.kaisar.xposed.godmode.engine.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.Collator
import java.util.Locale

data class AppInfoEntry(val packageName: String, val label: String, val isSystem: Boolean = false)

suspend fun loadInstalledApps(context: Context): List<AppInfoEntry> = withContext(Dispatchers.IO) {
    val pm = context.packageManager
    val self = context.packageName
    val collator = Collator.getInstance(Locale.CHINA)
    try {
        pm.getInstalledApplications(0)
            .asSequence()
            .filter { it.packageName != self }
            .map { ai ->
                val label = try { ai.loadLabel(pm).toString() } catch (t: Throwable) { ai.packageName }
                val systemFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
                AppInfoEntry(ai.packageName, label, (ai.flags and systemFlags) != 0)
            }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
            .toList()
    } catch (t: Throwable) {
        Logger.w("AppsTab", "loadInstalledApps failed", t)
        emptyList()
    }
}

fun launchApp(context: Context, packageName: String): Boolean {
    return try {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (t: Throwable) {
        false
    }
}

@Composable
fun MainBottomBar(currentIndex: Int, onSelect: (Int) -> Unit) {
    data class TabItem(
        val outlineRes: Int,
        val filledRes: Int,
        val label: String,
        val index: Int,
    )
    val items = listOf(
        TabItem(R.drawable.ic_tab_apps_outline, R.drawable.ic_tab_apps_filled, "应用", 0),
        TabItem(R.drawable.ic_tab_rules_outline, R.drawable.ic_tab_rules_filled, "规则", 1),
        TabItem(R.drawable.ic_tab_settings_outline, R.drawable.ic_tab_settings_filled, "设置", 2),
    )
    // 选中胶囊的滑动动画进度：0 -> 左侧 tab，1 -> 右侧 tab（含中间档）
    val tabFraction = items.firstOrNull { it.index == currentIndex }?.index?.toFloat()
        ?: currentIndex.coerceIn(0, items.lastIndex).toFloat()
    val animatedFraction by animateFloatAsState(
        targetValue = tabFraction,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 380f),
        label = "tabIndicator",
    )
    // 测量底栏实际宽度，按真实格宽平移，适配任意屏幕宽度
    var barWidthPx by remember { mutableStateOf(0) }
    val cellWidthPx = if (items.isEmpty()) 0f else barWidthPx.toFloat() / items.size
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(30.dp),
        color = MiuixTheme.colorScheme.surfaceContainer,
        shadowElevation = 6.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp)
                .height(58.dp)
                .onSizeChanged { barWidthPx = it.width },
        ) {
            // 滑动选中胶囊：宽度按权重均分，位置随动画进度平移
            Box(
                modifier = Modifier
                    .fillMaxWidth(1f / items.size)
                    .fillMaxHeight()
                    .offset { androidx.compose.ui.unit.IntOffset((animatedFraction * cellWidthPx).roundToInt(), 0) }
                    .clip(RoundedCornerShape(24.dp))
                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)),
            )
            Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                items.forEach { item ->
                    val selected = item.index == currentIndex
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(24.dp))
                            .clickable { onSelect(item.index) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(if (selected) item.filledRes else item.outlineRes),
                            contentDescription = item.label,
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer {
                                    val scale = if (selected) 1.1f else 1f
                                    scaleX = scale
                                    scaleY = scale
                                },
                            tint = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.size(2.dp))
                        Text(
                            text = item.label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

private fun isAuthorized(pkg: String, scopeSet: Set<String>?, rulesSet: Set<String>): Boolean =
    scopeSet?.contains(pkg) == true || rulesSet.contains(pkg)

/** 已安装应用列表进程级缓存：切换 Tab 回来时直接复用，避免每次重新枚举 1000+ 应用。 */
object InstalledAppsCache {
    @Volatile var apps: List<AppInfoEntry>? = null
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppsTab(
    host: AppHost,
    scopeSet: Set<String>?,
    rulesSet: Set<String>,
    rulesCounts: Map<String, Int>,
    lspSummary: String?,
    onRequestScope: (String) -> Unit,
    editAndLaunch: (String) -> Unit,
    listState: LazyListState,
    bottomBar: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val appsState = produceState<List<AppInfoEntry>?>(
        initialValue = InstalledAppsCache.apps,
        key1 = context.packageName,
    ) {
        if (value == null) {
            val loaded = loadInstalledApps(context)
            InstalledAppsCache.apps = loaded
            value = loaded
        }
    }
    val apps = appsState.value
    // 必须用 TextFieldValue 保存：只存 String 再每帧 new TextFieldValue(query) 会重置
    // selection/composition，输入法退格删字时状态对不上，表现就是“删不掉”。
    var query by remember { mutableStateOf(TextFieldValue("")) }
    var filter by remember { mutableStateOf(0) }
    // 默认隐藏系统应用；勾上「系统应用」胶囊后才一并显示
    var showSystem by remember { mutableStateOf(false) }

    val visible = remember(apps, query.text, filter, showSystem, scopeSet, rulesSet) {
        val q = query.text.trim().lowercase()
        apps.orEmpty().filter { app ->
            val matchesQuery = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            val authorized = isAuthorized(app.packageName, scopeSet, rulesSet)
            val hasRules = rulesSet.contains(app.packageName)
            val matchesFilter = when (filter) {
                0 -> true
                1 -> authorized
                else -> hasRules
            }
            val matchesSystem = showSystem || !app.isSystem
            matchesQuery && matchesFilter && matchesSystem
        }
    }

    Scaffold(
        bottomBar = bottomBar,
        snackbarHost = { SnackbarHost(host.snackbarHostState) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val selfIcon = rememberAppIcon(context.packageName)
                AppIcon(selfIcon, 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.size(2.dp))
                    if (lspSummary != null) {
                        Text(
                            text = "LSPosed 已激活 · $lspSummary",
                            fontSize = 12.sp,
                            color = Color(0xFF2E7D32),
                        )
                    } else {
                        Text(
                            text = "LSPosed 未激活：模块未启用或服务未连接",
                            fontSize = 12.sp,
                            color = Color(0xFFD32F2F),
                        )
                    }
                }
                IconButton(
                    onClick = {
                        val launched = try {
                            val pm = context.packageManager
                            val pkg = when {
                                pm.getLaunchIntentForPackage("org.lsposed.manager") != null -> "org.lsposed.manager"
                                pm.getLaunchIntentForPackage("com.lsposed.manager") != null -> "com.lsposed.manager"
                                else -> null
                            }
                            if (pkg != null) {
                                // 定位到 LSPosed 中本模块的作用域页面
                                val scopeIntent = Intent().apply {
                                    setClassName(pkg, "org.lsposed.manager.ui.activity.ModuleScopeActivity")
                                    putExtra("module_pkg_name", context.packageName)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                try {
                                    context.startActivity(scopeIntent)
                                } catch (e: Exception) {
                                    val fallback = Intent().apply {
                                        setClassName(pkg, "org.lsposed.manager.ui.activity.ModuleScopeActivity")
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(fallback)
                                }
                                true
                            } else false
                        } catch (e: Exception) { false }
                        if (!launched) {
                            Toast.makeText(context,
                                context.getString(R.string.lsp_manager_not_found),
                                Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lsp_open),
                        contentDescription = stringResource(R.string.open_lsp_manager),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            TextField(
                value = query,
                onValueChange = { query = it },
                label = stringResource(R.string.app_search_hint),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_miuix_search),
                        contentDescription = null,
                        modifier = Modifier.padding(start = 12.dp).size(20.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                },
                useLabelAsPlaceholder = true,
                cornerRadius = 18.dp,
                insideMargin = DpSize(22.dp, 16.dp),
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
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(stringResource(R.string.app_filter_all), stringResource(R.string.app_filter_authorized), stringResource(R.string.app_filter_has_rules)).forEachIndexed { index, title ->
                    FilterChip(title = title, selected = filter == index) { filter = index }
                    Spacer(Modifier.size(6.dp))
                }
                Spacer(Modifier.weight(1f))
                FilterChip(title = stringResource(R.string.app_filter_system), selected = showSystem) { showSystem = !showSystem }
                Spacer(Modifier.size(6.dp))
                Text(
                    text = stringResource(R.string.apps_count_format, visible.size),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            if (apps == null) {
                Box(
                    modifier = Modifier.fillMaxSize().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.app_list_loading),
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            } else {
                val sections = remember(visible) { groupByLetter(visible) }
                // 计算每个字母分组的 header 在 LazyColumn 中的 item 下标（用于右侧索引条跳转）
                val headerIndexes = remember(sections) {
                    val result = HashMap<String, Int>()
                    var cursor = 0
                    if (visible.isEmpty()) cursor += 1
                    for (section in sections) {
                        result[section.first] = cursor
                        cursor += 1 + section.second.size
                    }
                    result
                }
                var pendingLetter by remember { mutableStateOf<String?>(null) }
                // 拖动索引条时只更新目标字母，由单个协程顺序滚动，避免并发 scrollToItem 抢最后位置
                LaunchedEffect(listState, headerIndexes) {
                    snapshotFlow { pendingLetter }
                        .filterNotNull()
                        .collect { letter ->
                            headerIndexes[letter]?.let { listState.scrollToItem(it) }
                        }
                }
                Box(Modifier.fillMaxSize().weight(1f)) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 8.dp),
                    ) {
                        if (visible.isEmpty()) {
                            item(key = "empty") {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    BasicComponent(
                                        title = stringResource(R.string.app_list_no_match),
                                        summary = stringResource(R.string.app_list_no_match_desc),
                                    )
                                    TextButton(
                                        text = stringResource(R.string.app_list_clear_condition),
                                        onClick = {
                                            query = TextFieldValue("")
                                            filter = 0
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        sections.forEach { section ->
                            stickyHeader(key = "hdr_" + section.first) {
                                Text(
                                    text = section.first,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MiuixTheme.colorScheme.surface)
                                        .padding(horizontal = 20.dp, vertical = 4.dp),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            items(items = section.second, key = { it.packageName }) { app ->
                                AppRow(
                                    host = host,
                                    app = app,
                                    scopeSet = scopeSet,
                                    rulesSet = rulesSet,
                                    ruleCount = rulesCounts[app.packageName] ?: 0,
                                    onRequestScope = onRequestScope,
                                    editAndLaunch = editAndLaunch,
                                )
                            }
                        }
                        item(key = "hint") {
                            Text(
                                text = "只有点「编辑」才会开启工具条，日常打开仅应用规则。",
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                    if (sections.size > 1) {
                        var barHeight by remember { mutableStateOf(0) }
                        var activeLetter by remember { mutableStateOf<String?>(null) }
                        val jumpToY: (Float) -> Unit = { y ->
                            if (barHeight > 0) {
                                val index = ((y / barHeight) * sections.size)
                                    .toInt()
                                    .coerceIn(0, sections.size - 1)
                                val section = sections[index]
                                activeLetter = section.first
                                pendingLetter = section.first
                            }
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 2.dp)
                                .onSizeChanged { barHeight = it.height }
                                .pointerInput(sections) {
                                    detectTapGestures { offset -> jumpToY(offset.y) }
                                }
                                .pointerInput(sections, barHeight) {
                                    detectVerticalDragGestures(
                                        onDragStart = { offset -> jumpToY(offset.y) },
                                        onVerticalDrag = { change, _ ->
                                            change.consume()
                                            jumpToY(change.position.y)
                                        },
                                        onDragEnd = { activeLetter = null },
                                        onDragCancel = { activeLetter = null },
                                    )
                                },
                        ) {
                            sections.forEach { section ->
                                val active = activeLetter == section.first
                                Text(
                                    text = section.first,
                                    fontSize = 9.sp,
                                    color = if (active) MiuixTheme.colorScheme.primary
                                    else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier
                                        .width(22.dp)
                                        .padding(vertical = 1.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChip(title: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.surfaceContainer else Color.Transparent,
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun PillButton(text: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = fg)
    }
}

@Composable
private fun AppRow(
    host: AppHost,
    app: AppInfoEntry,
    scopeSet: Set<String>?,
    rulesSet: Set<String>,
    ruleCount: Int,
    onRequestScope: (String) -> Unit,
    editAndLaunch: (String) -> Unit,
) {
    val context = host.context
    val icon = rememberAppIcon(app.packageName)
    val authorized = isAuthorized(app.packageName, scopeSet, rulesSet)
    val hasRules = rulesSet.contains(app.packageName)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        onClick = { launchApp(context, app.packageName) },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(icon, 52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = app.label,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(2.dp))
                val statusText = when {
                    !authorized -> "待激活"
                    hasRules -> "已激活 · $ruleCount 条规则"
                    else -> "已激活 · 尚无规则"
                }
                Text(
                    text = statusText,
                    fontSize = 13.sp,
                    color = if (authorized) Color(0xFF2E7D32) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (!authorized) {
                PillButton(
                    text = "待激活",
                    bg = MiuixTheme.colorScheme.surfaceContainerHigh,
                    fg = MiuixTheme.colorScheme.onSurfaceVariantActions,
                ) { onRequestScope(app.packageName) }
            } else {
                PillButton(
                    text = "编辑",
                    bg = MiuixTheme.colorScheme.primary.copy(alpha = 0.12f),
                    fg = MiuixTheme.colorScheme.primary,
                ) { editAndLaunch(app.packageName) }
            }
        }
    }
}


/** 按首字母分组；非 A-Z 开头（中文等）统一归到 #，排在最后。 */
private fun groupByLetter(apps: List<AppInfoEntry>): List<Pair<String, List<AppInfoEntry>>> {
    val map = LinkedHashMap<String, MutableList<AppInfoEntry>>()
    for (app in apps) {
        val first = app.label.trim().firstOrNull()?.uppercaseChar()
        val key = if (first != null && first in 'A'..'Z') first.toString() else "#"
        map.getOrPut(key) { mutableListOf() }.add(app)
    }
    return map.entries
        .sortedWith(compareBy({ if (it.key == "#") 1 else 0 }, { it.key }))
        .map { it.key to it.value }
}
