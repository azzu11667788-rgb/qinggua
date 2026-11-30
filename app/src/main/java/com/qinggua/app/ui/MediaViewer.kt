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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.qinggua.app.data.MediaItem
import com.qinggua.app.util.Format
import kotlinx.coroutines.delay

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
    onClose: () -> Unit,
    onRequestLandscape: (MediaItem) -> Unit = {}
) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).padding(12.dp)) {
                Icon(Icons.Rounded.Close, "关闭", tint = Color.White)
            }
            Text("没有可查看的内容", color = Color.White, modifier = Modifier.align(Alignment.Center))
        }
        return
    }

    val start = initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = start, pageCount = { items.size })

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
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
                        AsyncImage(
                            model = item.uri,
                            contentDescription = item.displayName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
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
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, "关闭", tint = Color.White)
            }
            Text("${pagerState.currentPage + 1} / ${items.size}", color = Color.White, fontSize = 14.sp)
        }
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
