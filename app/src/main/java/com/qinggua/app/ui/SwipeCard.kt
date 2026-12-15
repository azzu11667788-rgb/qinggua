package com.qinggua.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.qinggua.app.data.MediaItem
import com.qinggua.app.data.SwipeAction
import com.qinggua.app.util.Format
import com.qinggua.app.util.ThumbnailCache
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/**
 * 单张滑动卡片。
 * 左滑 = 保留，右滑 = 删除，下滑 = 待定。
 * 流畅度关键：拖动期间 dx/dy 用 mutableFloatStateOf，且只在 graphicsLayer 的绘制 lambda 里读取，
 * 组合阶段不读这些状态 → 拖动时零重组，避免图片卡片每帧重建导致的卡顿。
 */
@Composable
fun SwipeCard(
    item: MediaItem,
    sensitivity: Float,
    enabledActions: Set<SwipeAction> = setOf(SwipeAction.KEEP, SwipeAction.TRASH, SwipeAction.PENDING),
    onSwiped: (SwipeAction) -> Unit,
    onDragOffset: (Float) -> Unit = {},
    onTap: () -> Unit = {},
    videoAutoPlay: Boolean = false,
    gesturesEnabled: Boolean = true,
    onRequestLandscape: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    // 视频在卡片内原地播放，不跳全屏
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(item.id, videoAutoPlay) {
        playing = item.isVideo && videoAutoPlay
    }
    // 首帧后台生成完成后自动刷新静帧，不再停留在空白
    val context = LocalContext.current
    val thumbVersion by ThumbnailCache.version.collectAsState()
    val stillModel = remember(item, thumbVersion) {
        if (item.isVideo) (ThumbnailCache.get(item) ?: item.uri) else item.uri
    }
    val imageLoader = remember { ThumbnailCache.imageLoader(context) }
    // Float 专用状态，避免装箱；仅绘制阶段读取
    var dx by remember { mutableFloatStateOf(0f) }
    var dy by remember { mutableFloatStateOf(0f) }
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val thresholdPx = with(density) { (configuration.screenWidthDp.dp * sensitivity).toPx() }
    // 横屏状态（含系统物理旋转和横屏播放器）下禁止滑动分类，回到竖屏才恢复
    val canSwipe = gesturesEnabled && configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    fun decide(): SwipeAction? = when {
        !canSwipe -> null
        dx <= -thresholdPx && SwipeAction.KEEP in enabledActions -> SwipeAction.KEEP
        dx >= thresholdPx && SwipeAction.TRASH in enabledActions -> SwipeAction.TRASH
        dy >= thresholdPx && SwipeAction.PENDING in enabledActions -> SwipeAction.PENDING
        else -> null
    }

    suspend fun settle(action: SwipeAction?) {
        if (action != null) {
            onSwiped(action)
            dx = 0f
            dy = 0f
        } else {
            // 没到阈值：从当前位置弹回原点（scope.launch 提供协程作用域）
            val ax = Animatable(dx)
            val ay = Animatable(dy)
            scope.launch { ax.animateTo(0f, spring()) { dx = value } }
            scope.launch { ay.animateTo(0f, spring()) { dy = value } }
        }
        onDragOffset(0f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationX = dx
                translationY = dy
                rotationZ = dx / 45f
                val px = (dx / thresholdPx).coerceIn(-1f, 1f)
                alpha = 1f - (px.absoluteValue * 0.25f)
            }
            .pointerInput(item.id) {
                // 轻点看大图；真正拖动时点击检测会自动取消，不与滑动分类冲突
                detectTapGestures(onTap = { onTap() })
            }
            .pointerInput(item.id, canSwipe) {
                detectDragGestures(
                    onDrag = { change, dragAmount ->
                        if (!canSwipe) return@detectDragGestures
                        change.consume()
                        // 同步累加，松手时 decide() 能读到实时位置
                        dx += dragAmount.x
                        dy = (dy + dragAmount.y).coerceAtLeast(0f)
                        onDragOffset(dy)
                    },
                    onDragEnd = { scope.launch { settle(decide()) } },
                    onDragCancel = { scope.launch { settle(null) } }
                )
            }
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF141414))
    ) {
        if (item.isVideo && playing) {
            VideoPlayer(
                item = item,
                autoPlay = true,
                showLandscapeButton = item.isLandscapeVideo,
                onRequestLandscape = onRequestLandscape
            )
        } else {
            AsyncImage(
                model = stillModel,
                contentDescription = item.displayName,
                contentScale = ContentScale.Fit,
                imageLoader = imageLoader,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 播放中由 VideoPlayer 自带底部控制条；未播放时才显示信息栏 + 播放按钮，避免重叠
        if (!(item.isVideo && playing)) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Color(0x99000000))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.isVideo) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x55FFFFFF))
                            .clickable { playing = !playing },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (playing) Icons.Rounded.Close else Icons.Rounded.PlayArrow,
                            "播放或停止",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(Format.dateTime(item.timeMs), color = Color.White, fontSize = 13.sp)
                    Spacer(Modifier.height(3.dp))
                    val bits = mutableListOf<String>()
                    Format.location(item)?.let { bits.add(it) }
                    bits.add(Format.size(item.sizeBytes))
                    if (item.isVideo && item.durationMs > 0) bits.add(Format.duration(item.durationMs))
                    Text(bits.joinToString(" · "), color = Color(0xDDFFFFFF), fontSize = 11.sp)
                }
            }
        }
        }

        // 三个方向印章常驻，用 graphicsLayer 的 alpha 控制显隐 —— 拖动时零重组
        val keepAlpha = if (SwipeAction.KEEP in enabledActions) {
            Modifier.graphicsLayer { alpha = (-dx / thresholdPx).coerceIn(0f, 1f) }
        } else Modifier.graphicsLayer { alpha = 0f }
        Box(Modifier.align(Alignment.TopStart).padding(16.dp).then(keepAlpha)) {
            DirectionStamp(
                icon = Icons.Rounded.Favorite,
                label = "保留",
                color = C.Keep,
                bg = C.KeepBg,
                tilt = -12f
            )
        }

        val trashAlpha = if (SwipeAction.TRASH in enabledActions) {
            Modifier.graphicsLayer { alpha = (dx / thresholdPx).coerceIn(0f, 1f) }
        } else Modifier.graphicsLayer { alpha = 0f }
        Box(Modifier.align(Alignment.TopEnd).padding(16.dp).then(trashAlpha)) {
            DirectionStamp(
                icon = Icons.Rounded.Delete,
                label = "移到回收箱",
                color = C.Delete,
                bg = C.DeleteBg,
                tilt = 12f
            )
        }

        val pendingAlpha = if (SwipeAction.PENDING in enabledActions) {
            Modifier.graphicsLayer { alpha = (dy / thresholdPx).coerceIn(0f, 1f) }
        } else Modifier.graphicsLayer { alpha = 0f }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp).then(pendingAlpha)) {
            DirectionStamp(
                icon = Icons.Rounded.Schedule,
                label = "待定",
                color = C.Pending,
                bg = C.PendingBg,
                tilt = 0f
            )
        }
    }
}

@Composable
private fun DirectionStamp(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    color: Color,
    bg: Color,
    tilt: Float
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .graphicsLayer { rotationZ = tilt }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = color, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}
