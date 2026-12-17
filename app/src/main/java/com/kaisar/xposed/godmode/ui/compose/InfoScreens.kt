package com.kaisar.xposed.godmode.ui.compose

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.text.Html
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaisar.xposed.godmode.BuildConfig
import com.kaisar.xposed.godmode.R
import com.kaisar.xposed.godmode.engine.util.Logger
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val TAG = "InfoScreens"
private const val GITHUB_URL = "https://github.com/Cagent9527/Xposed-GodMode-Next"
private const val UPSTREAM_URL = "https://github.com/firesahc/Xposed-GodMode-Pro"
private const val ORIGINAL_URL = "https://github.com/kaisar945/Xposed-GodMode"

@Composable
fun AboutScreen(host: AppHost) {
    val context = host.context
    val scrollBehavior = MiuixScrollBehavior()

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.about_title),
                largeTitle = stringResource(R.string.about_title),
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
            item(key = "hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        painter = painterResource(R.mipmap.ic_god),
                        contentDescription = null,
                        modifier = Modifier.size(84.dp),
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = stringResource(R.string.about_version) + " " + BuildConfig.VERSION_NAME,
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            item(key = "description") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.about_description),
                        modifier = Modifier.padding(16.dp),
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
            // 自己的仓库单独一张卡，不混进「致谢以下项目」
            item(key = "links") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    BasicComponent(
                        title = stringResource(R.string.about_github),
                        summary = GITHUB_URL,
                        onClick = { openUrl(context, GITHUB_URL) },
                        endActions = { ChevronIcon() },
                    )
                }
            }
            item(key = "credits_title") {
                SmallTitle(stringResource(R.string.about_credit))
            }
            item(key = "credits") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    BasicComponent(
                        title = stringResource(R.string.about_credit_upstream),
                        summary = stringResource(R.string.about_credit_summary),
                        onClick = { openUrl(context, UPSTREAM_URL) },
                        endActions = { ChevronIcon() },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp, end = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.about_credit_original),
                        summary = stringResource(R.string.about_credit_original_summary),
                        onClick = { openUrl(context, ORIGINAL_URL) },
                        endActions = { ChevronIcon() },
                    )
                }
            }
            item(key = "thanks") {
                Text(
                    text = stringResource(R.string.about_thanks),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
fun GuideScreen(host: AppHost) {
    val context = host.context
    val scrollBehavior = MiuixScrollBehavior()
    val guideText = remember {
        val spanned = Html.fromHtml(context.getString(R.string.guide_content), Html.FROM_HTML_MODE_LEGACY)
        spannedToAnnotated(spanned)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.guide_title),
                largeTitle = stringResource(R.string.guide_title),
                subtitle = stringResource(R.string.guide_subtitle),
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
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            item(key = "guide") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = guideText,
                        modifier = Modifier.padding(16.dp),
                        fontSize = 15.sp,
                        lineHeight = 24.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

private fun openUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (e: Exception) {
        Logger.w(TAG, "openUrl failed: $url", e)
    }
}

/** 仅转换 guide_content 用到的 HTML 语义（粗体/斜体/小号字），其余按纯文本渲染。 */
private fun spannedToAnnotated(spanned: Spanned): AnnotatedString {
    val builder = AnnotatedString.Builder(spanned.toString())
    val length = spanned.length
    val spans = spanned.getSpans(0, length, Any::class.java)
    for (span in spans) {
        val start = spanned.getSpanStart(span)
        val end = spanned.getSpanEnd(span)
        if (start < 0 || end <= start) continue
        when (span) {
            is StyleSpan -> when (span.style) {
                Typeface.BOLD -> builder.addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
                Typeface.ITALIC -> builder.addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, end)
                Typeface.BOLD_ITALIC -> builder.addStyle(
                    SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
                    start,
                    end,
                )
            }

            is RelativeSizeSpan -> builder.addStyle(
                SpanStyle(fontSize = 13.sp * span.sizeChange),
                start,
                end,
            )
        }
    }
    return builder.toAnnotatedString()
}
