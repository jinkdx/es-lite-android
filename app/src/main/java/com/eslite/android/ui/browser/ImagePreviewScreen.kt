package com.eslite.android.ui.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eslite.android.data.FileDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 全屏图片预览：解码按屏幕尺寸采样防 OOM，支持双击 / 双指缩放与拖拽平移。
 * 处于初始大小(1x)时，左右拖拽可切换上一张 / 下一张。
 *
 * 布局使用 Column：TopAppBar 占据独立顶部区域，与图片手势区上下分离，
 * 避免原先重叠 Box 中图片手势层覆盖返回按钮导致点击失效。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImagePreviewScreen(
    path: String,
    onClose: () -> Unit,
    position: String? = null,
    hasPrev: Boolean = false,
    hasNext: Boolean = false,
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {},
    details: FileDetails? = null,
    onShowDetails: () -> Unit = {},
    onCloseDetails: () -> Unit = {},
) {
    var bitmap by remember(path) { mutableStateOf<Bitmap?>(null) }
    var error by remember(path) { mutableStateOf<String?>(null) }

    LaunchedEffect(path) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                val maxDim = 2048
                var sample = 1
                val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxSide / sample > maxDim) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(path, opts)
            }
        }
        result.onSuccess { bitmap = it }.onFailure { error = it.message ?: "图片加载失败" }
        if (result.getOrNull() == null && error == null) error = "无法解码该图片"
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        TopAppBar(
            title = {
                Text(
                    File(path).name,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
                }
            },
            actions = {
                if (position != null) {
                    Text(
                        position,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
                IconButton(onClick = onShowDetails) {
                    Icon(Icons.Filled.Info, contentDescription = "属性", tint = Color.White)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                titleContentColor = Color.White,
                navigationIconContentColor = Color.White,
                actionIconContentColor = Color.White,
            ),
        )

        // 图片区域独占剩余空间，与 TopAppBar 不重叠，返回键点击不会被手势层拦截
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            when {
                bitmap != null -> ZoomableImage(
                    bitmap = bitmap!!,
                    modifier = Modifier.fillMaxSize(),
                    onPrev = onPrev,
                    onNext = onNext,
                    hasPrev = hasPrev,
                    hasNext = hasNext,
                )
                error != null -> Text(
                    error!!,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(24.dp),
                )
                else -> CircularProgressIndicator(color = Color.White)
            }

            // 左右切换按钮：与滑动手势等价，便于精确点击
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.Center),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (hasPrev) {
                    IconButton(onClick = onPrev) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "上一张",
                            tint = Color.White.copy(alpha = 0.85f),
                        )
                    }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
                if (hasNext) {
                    IconButton(onClick = onNext) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "下一张",
                            tint = Color.White.copy(alpha = 0.85f),
                        )
                    }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
            }
        }

        bitmap?.let { bmp ->
            Text(
                "${bmp.width} × ${bmp.height}   ·   左右滑动切换 / 双击放大 / 双指缩放 / 拖动平移",
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            )
        }

        // 属性对话框（复用文件属性弹窗，附图片分辨率）
        if (details != null) {
            val resolution = bitmap?.let { "${it.width} × ${it.height}" }
            DetailsDialog(details = details, onClose = onCloseDetails, extraLine = resolution)
        }
    }
}

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 5f
private const val DOUBLE_TAP_SCALE = 2f
private const val SWIPE_THRESHOLD_PX = 120f

/**
 * 可缩放图片。
 * - 缩放锚点取手势中心 / 双击位置，符合直觉；
 * - 平移范围被限制，缩放回 1x 时自动归位，避免图片被拖出屏幕后无法恢复；
 * - 当缩放为 1x 时，水平拖拽累计超过阈值触发上一张 / 下一张；放大后拖拽仅用于平移。
 */
@Composable
private fun ZoomableImage(
    bitmap: Bitmap,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    hasPrev: Boolean,
    hasNext: Boolean,
    modifier: Modifier = Modifier,
) {
    var scale by remember(bitmap) { mutableFloatStateOf(MIN_SCALE) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    var dragAccumX by remember(bitmap) { mutableFloatStateOf(0f) }
    var swipeFired by remember(bitmap) { mutableStateOf(false) }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }

        fun clamp(value: Offset, s: Float): Offset = Offset(
            value.x.coerceIn(widthPx * (1f - s), 0f),
            value.y.coerceIn(heightPx * (1f - s), 0f),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    transformOrigin = TransformOrigin(0f, 0f),
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                )
                .pointerInput(bitmap) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val oldScale = scale
                        val newScale = (oldScale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
                        val atBase = oldScale <= MIN_SCALE + 0.01f && newScale <= MIN_SCALE + 0.01f

                        // 仅在初始大小、且本次手势尚未触发切换时，累计水平拖拽
                        if (atBase && !swipeFired) {
                            dragAccumX += pan.x
                            if (kotlin.math.abs(dragAccumX) >= SWIPE_THRESHOLD_PX) {
                                if (dragAccumX < 0f) {
                                    if (hasNext) onNext()
                                } else {
                                    if (hasPrev) onPrev()
                                }
                                swipeFired = true
                            }
                        }

                        var next = offset + pan
                        if (newScale != oldScale) {
                            val ratio = newScale / oldScale
                            next = Offset(
                                x = centroid.x - (centroid.x - next.x) * ratio,
                                y = centroid.y - (centroid.y - next.y) * ratio,
                            )
                        }
                        scale = newScale
                        offset = if (newScale == MIN_SCALE) Offset.Zero else clamp(next, newScale)
                    }
                }
                .pointerInput(bitmap) {
                    detectTapGestures(onDoubleTap = { pos ->
                        if (scale > MIN_SCALE) {
                            scale = MIN_SCALE
                            offset = Offset.Zero
                            dragAccumX = 0f
                            swipeFired = false
                        } else {
                            val newScale = DOUBLE_TAP_SCALE
                            val ratio = newScale / scale
                            offset = clamp(
                                Offset(
                                    x = pos.x - (pos.x - offset.x) * ratio,
                                    y = pos.y - (pos.y - offset.y) * ratio,
                                ),
                                newScale,
                            )
                            scale = newScale
                        }
                    })
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "图片预览",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
    }
}
