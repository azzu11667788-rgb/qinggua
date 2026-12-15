package com.qinggua.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.qinggua.app.data.MediaItem
import com.qinggua.app.util.Format
import com.qinggua.app.util.ThumbnailCache

/** 九宫格缩略图。selectionMode=点击即选择；viewWithSelection=点图看大图、点圈选择、拖圈批量选 */
@Composable
fun MediaGrid(
    items: List<MediaItem>,
    selectionMode: Boolean,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onTap: (MediaItem) -> Unit,
    onLongPress: (MediaItem) -> Unit = {},
    modifier: Modifier = Modifier,
    fill: Boolean = true,
    viewWithSelection: Boolean = false,
    onSelectStart: (Long) -> Unit = {},
    onSelectEnter: (Long) -> Unit = {},
    onSelectEnd: () -> Unit = {},
    // 关闭全屏后滚动定位到指定格子；second 为递增计数，保证重复定位也能触发
    focus: Pair<Int, Long>? = null
) {
    if (items.isEmpty()) {
        // weight(1f) 只撑高度不撑宽度，Box 会按内容宽度靠左 → 文字被贴到左边缘。
        // 这里强制撑满宽度后再居中，保证空态文字在两个页面都水平居中。
        Box(
            modifier.fillMaxWidth().then(if (fill) Modifier.fillMaxSize() else Modifier),
            contentAlignment = Alignment.Center
        ) {
            Text("这里还没有内容", color = C.Ink3, fontSize = 14.sp)
        }
        return
    }

    var gridSize by remember { mutableStateOf(IntSize.Zero) }
    var dragActive by remember { mutableStateOf(false) }
    var lastIndex by remember { mutableIntStateOf(-1) }
    val gridState = rememberLazyGridState()
    LaunchedEffect(focus?.second) {
        val idx = focus?.first
        if (idx != null && idx in items.indices) {
            gridState.scrollToItem(idx)
        }
    }

    fun indexAt(x: Float, y: Float): Int {
        val cell = gridSize.width / 3f
        if (cell <= 0f) return -1
        val col = (x / cell).toInt().coerceIn(0, 2)
        val row = (y / cell).toInt()
        val idx = row * 3 + col
        return if (idx in items.indices) idx else -1
    }

    fun isCircle(x: Float, y: Float, idx: Int): Boolean {
        val cell = gridSize.width / 3f
        val localX = x - (idx % 3) * cell
        val localY = y - (idx / 3) * cell
        return localX > cell * 0.60f && localY < cell * 0.32f
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = gridState,
        modifier = (if (fill) modifier.fillMaxSize() else modifier)
            .onGloballyPositioned { gridSize = it.size }
            .pointerInput(viewWithSelection, items.size) {
                if (!viewWithSelection) return@pointerInput
                // 从圈圈上按下时先「不消费」事件，把单点交给圆点自身的 clickable（点一下立即选中/取消）。
                // 只有手指真正移动超过阈值，才接管为批量拖选手势，避免抢走圆点的点击。
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startIdx = indexAt(down.position.x, down.position.y)
                    if (startIdx < 0 || !isCircle(down.position.x, down.position.y, startIdx)) return@awaitEachGesture
                    val slop = 12f
                    var dragging = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                        if (!dragging) {
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (dx * dx + dy * dy >= slop * slop) {
                                dragging = true
                                dragActive = true
                                lastIndex = startIdx
                                onSelectStart(items[startIdx].id)
                            }
                        }
                        if (dragging) {
                            val idx = indexAt(change.position.x, change.position.y)
                            if (idx >= 0 && idx != lastIndex) {
                                lastIndex = idx
                                onSelectEnter(items[idx].id)
                            }
                            change.consume()
                        }
                        if (!change.pressed) break
                    }
                    if (dragging) {
                        onSelectEnd()
                        dragActive = false
                        lastIndex = -1
                    }
                }
            },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        itemsIndexed(items) { _, item ->
            GridCell(
                item = item,
                selectionMode = selectionMode,
                viewWithSelection = viewWithSelection,
                isSelected = item.id in selected,
                onToggle = { onToggle(item.id) },
                onTap = { onTap(item) },
                onLongPress = { onLongPress(item) }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridCell(
    item: MediaItem,
    selectionMode: Boolean,
    viewWithSelection: Boolean,
    isSelected: Boolean,
    onToggle: () -> Unit,
    onTap: () -> Unit,
    onLongPress: () -> Unit = {}
) {
    val showCircle = selectionMode || viewWithSelection
    val context = LocalContext.current
    // 首帧在后台生成，缓存版本变化时重新取图；始终用能解码视频的图片加载器兜底
    val thumbVersion by ThumbnailCache.version.collectAsState()
    val imageModel = remember(item, thumbVersion) {
        if (item.isVideo) (ThumbnailCache.get(item) ?: item.uri) else item.uri
    }
    val imageLoader = remember { ThumbnailCache.imageLoader(context) }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(4.dp))
            .background(C.Line)
            .combinedClickable(
                onClick = { if (selectionMode) onToggle() else onTap() },
                onLongClick = onLongPress
            )
    ) {
        AsyncImage(
            model = imageModel,
            contentDescription = item.displayName,
            contentScale = ContentScale.Fit,
            imageLoader = imageLoader,
            modifier = Modifier.fillMaxSize()
        )
        // 视频标识：左下角播放图标 + 时长，和照片区分
        if (item.isVideo) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0x99000000))
                    .padding(horizontal = 5.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(13.dp))
                if (item.durationMs > 0) {
                    Spacer(Modifier.width(3.dp))
                    Text(Format.duration(item.durationMs), color = Color.White, fontSize = 10.sp)
                }
            }
        }
        if (showCircle) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (isSelected) C.Keep else Color(0x88000000))
                    .clickable { onToggle() },
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            if (isSelected) {
                Box(Modifier.fillMaxSize().border(3.dp, C.Keep))
            }
        }
    }
}

/** 顶部页标题栏 */
@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxWidth().background(C.Surface).padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = C.Ink, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), content = actions)
        }
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, color = C.Ink2, fontSize = 12.sp)
        }
    }
}

/** 带图标的操作按钮 */
@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = C.Ink,
    background: Color = C.Surface,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) background else background.copy(alpha = 0.5f))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = if (enabled) color else C.Ink3, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
