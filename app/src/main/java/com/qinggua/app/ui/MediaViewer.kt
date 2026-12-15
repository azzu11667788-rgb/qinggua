package com.qinggua.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.qinggua.app.data.MediaItem
import com.qinggua.app.util.Format
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 全屏查看器：左右滑动切换，图片完整显示，视频可直接播放。
 * 回收箱看大图复用这个组件。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaViewer(
    items: List<MediaItem>,
    initialIndex: Int = 0,
    videoAutoPlay: Boolean = true,
    // 回传关闭时停留的页码，列表页据此定位到最后看的那张
    onClose: (Int) -> Unit,
    onRequestLandscape: (MediaItem) -> Unit = {},
    // 全屏底部直接操作，不用退回列表再操作（待定/已保留/回收箱共用）
    showActions: Boolean = false,
    actionLeftLabel: String = "保留",
    actionRightLabel: String = "删除",
    onKeep: (MediaItem, Int) -> Unit = { _, _ -> },
    onDelete: (MediaItem, Int) -> Unit = { _, _ -> }
) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            IconButton(onClick = { onClose(0) }, modifier = Modifier.align(Alignment.TopStart).padding(12.dp)) {
                Icon(Icons.Rounded.Close, "关闭", tint = Color.White)
            }
            Text("没有可查看的内容", color = Color.White, modifier = Modifier.align(Alignment.Center))
        }
        return
    }

    val start = initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = start, pageCount = { items.size })
    // 图片放大时禁用 pager 左右翻页，避免缩放状态下手指一挪就跳到下一张
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState.currentPage) { zoomed = false }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoomed,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = items[page]
            key(item.id) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (item.isVideo) {
                        VideoPlayer(
                            item = item,
                            autoPlay = videoAutoPlay,
                            showLandscapeButton = item.isLandscapeVideo,
                            onRequestLandscape = { onRequestLandscape(item) }
                        )
                    } else {
                        ZoomableImage(
                            item = item,
                            onZoomChanged = { zoomed = it },
                            onSingleTap = { onClose(pagerState.currentPage) }
                        )
                    }
                }
            }
        }

        // 顶部：关闭 + 序号
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .background(Color(0x99000000))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { onClose(pagerState.currentPage) }) {
                Icon(Icons.Rounded.Close, "关闭", tint = Color.White)
            }
            Text("${pagerState.currentPage + 1} / ${items.size}", color = Color.White, fontSize = 14.sp)
        }

        if (!items[pagerState.currentPage].isVideo) {
            Text(
                text = if (zoomed) "双击复位 · 双指缩放 · 单击退出" else "左右滑动切换 · 双击放大 · 单击退出",
                color = Color(0xAAFFFFFF),
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (showActions) 76.dp else 14.dp)
            )
        }

        if (showActions) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xE6000000))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ActionButton(
                    actionLeftLabel,
                    onClick = { onKeep(items[pagerState.currentPage], pagerState.currentPage) },
                    modifier = Modifier.weight(1f),
                    color = C.Keep,
                    background = C.KeepBg
                )
                Spacer(Modifier.width(14.dp))
                ActionButton(
                    actionRightLabel,
                    onClick = { onDelete(items[pagerState.currentPage], pagerState.currentPage) },
                    modifier = Modifier.weight(1f),
                    color = C.Delete,
                    background = C.DeleteBg
                )
            }
        }
    }
}

/**
 * 可缩放大图：双指捏合缩放、放大后单指拖动、双击在 1x/2x 之间切换。
 * 1x 单指不消费事件，交给外层 HorizontalPager 做左右翻页；放大后才接管拖动。
 * 单击退出全屏回到小图（延时 300ms 等待第二击，避免和双击缩放打架）。
 */
@Composable
private fun ZoomableImage(
    item: MediaItem,
    onZoomChanged: (Boolean) -> Unit,
    onSingleTap: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var lastTapAt by remember { mutableLongStateOf(0L) }
    var closeJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    fun clampPan(x: Float, y: Float, s: Float): Pair<Float, Float> {
        val maxX = size.width * (s - 1f) * 0.5f
        val maxY = size.height * (s - 1f) * 0.5f
        return x.coerceIn(-maxX, maxX) to y.coerceIn(-maxY, maxY)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { size = it.size }
            .pointerInput(item.id) {
                // 单指拖动 / 双指缩放 / 双击复位放在同一个手势作用域里，
                // 避免两个 pointerInput 互相抢事件导致双击或捏合失效。
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var lastCentroid: Offset? = null
                    var lastDistance = 0f
                    var lastCount = 0
                    var maxMove = 0f
                    var didZoom = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val active = event.changes.filter { it.pressed }
                        val centroid = if (active.isEmpty()) Offset.Zero else Offset(
                            active.sumOf { it.position.x.toDouble() }.toFloat() / active.size,
                            active.sumOf { it.position.y.toDouble() }.toFloat() / active.size
                        )
                        val distance = if (active.size >= 2)
                            (active[0].position - active[1].position).getDistance() else 0f
                        val prev = lastCentroid
                        if (prev != null && active.isNotEmpty() && active.size == lastCount) {
                            val pan = centroid - prev
                            val zoom = if (lastDistance > 0f && distance > 0f) distance / lastDistance else 1f
                            if (kotlin.math.abs(zoom - 1f) > 0.01f) didZoom = true
                            val next = (scale * zoom).coerceIn(1f, 5f)
                            if (next <= 1f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                                onZoomChanged(false)
                            } else {
                                scale = next
                                val (nx, ny) = clampPan(offsetX + pan.x, offsetY + pan.y, next)
                                offsetX = nx
                                offsetY = ny
                                onZoomChanged(true)
                            }
                        }
                        lastCentroid = if (active.isEmpty()) null else centroid
                        lastDistance = distance
                        lastCount = active.size
                        // 关键：1x 单指不消费，把左右划交给 HorizontalPager；
                        // 只有捏合中或已经放大才消费，用于拖动大图。
                        if (active.size >= 2 || scale > 1f) {
                            event.changes.forEach { it.consume() }
                        }
                        if (active.isEmpty()) break
                        maxMove = maxOf(maxMove, (centroid - down.position).getDistance())
                    }
                    // 没拖动、没捏合才算点击；320ms 内两次点击 → 1x/2x 切换
                    if (!didZoom && maxMove < 12f) {
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - lastTapAt < 320L) {
                            closeJob?.cancel()
                            closeJob = null
                            if (scale > 1f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                                onZoomChanged(false)
                            } else {
                                scale = 2f
                                val (nx, ny) = clampPan(0f, 0f, 2f)
                                offsetX = nx
                                offsetY = ny
                                onZoomChanged(true)
                            }
                            lastTapAt = 0L
                        } else {
                            lastTapAt = now
                            // 单击延时退出：若 300ms 内出现第二击，上面会取消并改为缩放
                            closeJob?.cancel()
                            closeJob = scope.launch {
                                delay(300L)
                                onSingleTap()
                            }
                        }
                    }
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offsetX
                translationY = offsetY
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = item.uri,
            contentDescription = item.displayName,
            contentScale = ContentScale.Fit,
            // uri 失效（文件已被系统相册删除）时给出明确提示，而不是一片全黑
            error = androidx.compose.ui.graphics.painter.ColorPainter(Color(0xFF141414)),
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * 视频播放：画面按原始比例 FIT（比例合适就占满，不合适留黑边），
 * 控件只保留左下角播放键 + 可拖动进度条，横屏视频可切换横屏模式。
 */
@Composable
fun VideoPlayer(
    item: MediaItem,
    autoPlay: Boolean = true,
    showLandscapeButton: Boolean = false,
    landscapeMode: Boolean = false,
    onRequestLandscape: () -> Unit = {},
    onExitLandscape: () -> Unit = {}
) {
    val context = LocalContext.current
    val exoPlayer = rememberExoPlayer(context)
    var playing by remember { mutableStateOf(autoPlay) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(item.durationMs) }
    var dragging by remember { mutableStateOf(false) }

    // autoPlay 不能放进 DisposableEffect 的 key，否则切换设置会释放后复用同一个 player 导致崩溃
    DisposableEffect(exoPlayer, item.id) {
        exoPlayer.setMediaItem(androidx.media3.common.MediaItem.fromUri(item.uri))
        exoPlayer.playWhenReady = autoPlay
        exoPlayer.prepare()
        onDispose {
            exoPlayer.stop()
            exoPlayer.release()
        }
    }
    LaunchedEffect(autoPlay) {
        exoPlayer.playWhenReady = autoPlay
        playing = autoPlay
    }
    LaunchedEffect(Unit) {
        while (true) {
            try {
                val d = exoPlayer.duration
                if (d > 0) duration = d
                if (!dragging) position = exoPlayer.currentPosition.coerceAtLeast(0L)
            } catch (e: Exception) {
                break
            }
            delay(200L)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    // FIT：原始比例与区域一致时铺满，不一致时留黑边，不拉伸、不裁剪
                    setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT)
                    setBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xEE000000))
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (exoPlayer.isPlaying) {
                        exoPlayer.pause()
                        playing = false
                    } else {
                        exoPlayer.play()
                        playing = true
                    }
                },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    "播放或暂停",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(Format.duration(position), color = Color(0xDDFFFFFF), fontSize = 11.sp)
            val max = duration.coerceAtLeast(1L)
            Slider(
                value = position.coerceIn(0L, max).toFloat(),
                valueRange = 0f..max.toFloat(),
                onValueChange = { v ->
                    dragging = true
                    val target = v.toLong().coerceIn(0L, max)
                    position = target
                    exoPlayer.seekTo(target)
                },
                onValueChangeFinished = { dragging = false },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color(0xFF4CAF50),
                    inactiveTrackColor = Color(0x66FFFFFF)
                ),
                modifier = Modifier.weight(1f).height(28.dp).padding(horizontal = 2.dp)
            )
            Text(Format.duration(duration), color = Color(0xDDFFFFFF), fontSize = 11.sp)
            if (landscapeMode) {
                TextButton(onClick = onExitLandscape) { Text("竖屏", color = Color.White, fontSize = 12.sp) }
            } else if (showLandscapeButton) {
                TextButton(onClick = onRequestLandscape) { Text("横屏", color = Color.White, fontSize = 12.sp) }
            }
        }
    }
}

/** 可选的横屏播放：锁定横屏；退出时恢复原来的屏幕方向 */
@Composable
fun LandscapeVideoPlayer(
    item: MediaItem,
    autoPlay: Boolean = true,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    DisposableEffect(activity) {
        if (activity != null) {
            val original = activity.requestedOrientation
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            onDispose { activity.requestedOrientation = original }
        } else {
            onDispose { }
        }
    }
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        VideoPlayer(
            item = item,
            autoPlay = autoPlay,
            landscapeMode = true,
            onExitLandscape = onClose
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun rememberExoPlayer(context: android.content.Context): ExoPlayer =
    remember { ExoPlayer.Builder(context).build() }
