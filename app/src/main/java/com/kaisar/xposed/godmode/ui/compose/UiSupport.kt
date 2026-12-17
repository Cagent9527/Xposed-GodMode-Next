package com.kaisar.xposed.godmode.ui.compose

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.kaisar.xposed.godmode.engine.applier.SafeBitmapDecoder
import com.kaisar.xposed.godmode.ipc.ImageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * 把 SharedViewModel 的 LiveData 接到 Compose 状态上。
 * 只用 observeForever + DisposableEffect，避免引入 runtime-livedata 依赖。
 */
@Composable
fun <T> LiveData<T>.observeState(): State<T?> {
    val liveData = this
    val state = remember(liveData) { mutableStateOf(liveData.value) }
    DisposableEffect(liveData) {
        val observer = Observer<T> { value -> state.value = value }
        liveData.observeForever(observer)
        onDispose { liveData.removeObserver(observer) }
    }
    return state
}

// ---------------------------------------------------------------------------
// 应用图标 / 应用名
// ---------------------------------------------------------------------------

private val appIconCache = ConcurrentHashMap<String, Bitmap>()
private val appLabelCache = ConcurrentHashMap<String, String>()

fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, sizePx, sizePx)
    drawable.draw(canvas)
    return bitmap
}

private fun loadAppIconInternal(context: Context, packageName: String, sizePx: Int): Bitmap? {
    appIconCache[packageName]?.let { return it }
    return try {
        val pm = context.applicationContext.packageManager
        val drawable = pm.getApplicationIcon(packageName)
        val bitmap = drawableToBitmap(drawable, sizePx)
        appIconCache[packageName] = bitmap
        bitmap
    } catch (e: PackageManager.NameNotFoundException) {
        null
    } catch (t: Throwable) {
        null
    }
}

@Composable
fun rememberAppIcon(packageName: String?, sizePx: Int = 144): ImageBitmap? {
    val context = LocalContext.current
    val cached = packageName?.let { appIconCache[it]?.asImageBitmap() }
    val state = produceState<ImageBitmap?>(initialValue = cached, key1 = packageName) {
        if (packageName == null) {
            value = null
            return@produceState
        }
        if (value != null) return@produceState
        val bitmap = withContext(Dispatchers.IO) {
            loadAppIconInternal(context, packageName, sizePx)
        }
        value = bitmap?.asImageBitmap()
    }
    return state.value
}

@Composable
fun rememberAppLabel(packageName: String): String {
    val context = LocalContext.current
    val cached = appLabelCache[packageName]
    val state = produceState<String>(initialValue = cached ?: packageName, key1 = packageName) {
        if (cached != null) return@produceState
        val label = withContext(Dispatchers.IO) {
            try {
                val pm = context.applicationContext.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
            } catch (t: Throwable) {
                packageName
            }
        }
        appLabelCache[packageName] = label
        value = label
    }
    return state.value
}

// ---------------------------------------------------------------------------
// 规则预览图（经由 ImageStore FD 读取 + SafeBitmapDecoder 解码）
// ---------------------------------------------------------------------------

private val ruleBitmapCache = LruCache<String, Bitmap>(48)

private fun scaleToFit(source: Bitmap, maxPx: Int): Bitmap {
    val width = source.width
    val height = source.height
    if (width <= 0 || height <= 0) return source
    val scale = minOf(maxPx.toFloat() / width, maxPx.toFloat() / height)
    if (scale >= 1f) return source
    val newWidth = maxOf(1, (width * scale).toInt())
    val newHeight = maxOf(1, (height * scale).toInt())
    return Bitmap.createScaledBitmap(source, newWidth, newHeight, true)
}

private fun loadRuleBitmapInternal(path: String, targetPx: Int): Bitmap? {
    // 缓存键必须带目标分辨率：否则列表页先以 240px 解码的缩略图会被详情页复用，放大后发糊。
    val cacheKey = "$path@$targetPx"
    ruleBitmapCache.get(cacheKey)?.let { return it }
    return try {
        val pfd = ImageStore.getDefault().openImageFileDescriptor(path) ?: return null
        val raw: Bitmap? = try {
            SafeBitmapDecoder.decode(pfd.fileDescriptor)
        } finally {
            try {
                pfd.close()
            } catch (e: Throwable) {
                // 关闭失败忽略
            }
        }
        if (raw == null) return null
        val scaled = scaleToFit(raw, targetPx)
        ruleBitmapCache.put(cacheKey, scaled)
        scaled
    } catch (t: Throwable) {
        null
    }
}

@Composable
fun rememberRuleBitmap(path: String?, targetPx: Int = 360): ImageBitmap? {
    val cached = path?.let { ruleBitmapCache.get("$it@$targetPx")?.asImageBitmap() }
    val state = produceState<ImageBitmap?>(initialValue = cached, key1 = path, key2 = targetPx) {
        if (path.isNullOrEmpty()) {
            value = null
            return@produceState
        }
        if (value != null) return@produceState
        val bitmap = withContext(Dispatchers.IO) {
            loadRuleBitmapInternal(path, targetPx)
        }
        value = bitmap?.asImageBitmap()
    }
    return state.value
}

/** 预览图尺寸比例（用于详情页按屏幕宽度预留高度）。 */
fun Bitmap.aspectRatio(): Float =
    if (width > 0 && height > 0) height.toFloat() / width.toFloat() else 1f
