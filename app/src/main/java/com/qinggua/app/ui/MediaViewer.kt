package com.qinggua.app.ui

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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.qinggua.app.data.MediaItem
import com.qinggua.app.util.Format

/**
 * 全屏查看器：左右滑动切换，图片完整显示，视频可直接播放。
 * 回收箱、主卡片点播放都复用这个组件。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaViewer(
    items: List<MediaItem>,
    initialIndex: Int = 0,
    videoAutoPlay: Boolean = true,
    onClose: () -> Unit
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
                        VideoPlayer(item, autoPlay = videoAutoPlay)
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

        // 顶部：关闭 + 序号（背景半透明，避免点图片直接关闭的误触）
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

        // 底部信息
        val current = items[pagerState.currentPage.coerceIn(0, items.lastIndex)]
        val bits = mutableListOf<String>()
        Format.dateTime(current.timeMs).takeIf { it.isNotBlank() }?.let { bits.add(it) }
        Format.location(current)?.let { bits.add(it) }
        bits.add(Format.size(current.sizeBytes))
        if (current.isVideo && current.durationMs > 0) bits.add(Format.duration(current.durationMs))
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Color(0x99000000))
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Text(bits.joinToString(" · "), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(current.displayName, color = Color(0xCCFFFFFF), fontSize = 11.sp)
        }
    }
}

/** 应用内视频播放：点卡片上的播放按钮也进这里 */
@Composable
fun VideoPlayer(item: MediaItem, autoPlay: Boolean = true) {
    val context = LocalContext.current
    val exoPlayer = rememberExoPlayer(context)
    // 注意：autoPlay 不能放进 DisposableEffect 的 key，否则切换设置会释放同一个 player 再复用，导致崩溃
    DisposableEffect(exoPlayer, item.id) {
        exoPlayer.setMediaItem(androidx.media3.common.MediaItem.fromUri(item.uri))
        exoPlayer.playWhenReady = autoPlay
        exoPlayer.prepare()
        onDispose {
            exoPlayer.stop()
            exoPlayer.release()
        }
    }
    LaunchedEffect(autoPlay) { exoPlayer.playWhenReady = autoPlay }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = exoPlayer
                useController = true
                setBackgroundColor(android.graphics.Color.BLACK)
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun rememberExoPlayer(context: android.content.Context): ExoPlayer =
    androidx.compose.runtime.remember { ExoPlayer.Builder(context).build() }
