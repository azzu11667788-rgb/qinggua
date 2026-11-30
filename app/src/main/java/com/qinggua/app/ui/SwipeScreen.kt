package com.qinggua.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qinggua.app.data.AppViewModel
import com.qinggua.app.data.Bucket
import com.qinggua.app.data.Lane
import com.qinggua.app.data.MediaItem
import com.qinggua.app.data.SwipeAction
import kotlinx.coroutines.delay

/** 一次操作的浮动反馈：动作类型 + 递增序号（用于重播动画） */
private data class SwipeFeedback(val action: SwipeAction, val seq: Int)

/** 主滑动页：三入口 + 卡片流 + 三操作按钮（带箭头、计数、浮动数字） */
@Composable
fun SwipeScreen(
    vm: AppViewModel,
    lane: Lane,
    onLaneChange: (Lane) -> Unit,
    onOpenFilter: () -> Unit,
    onOpenPending: () -> Unit
) {
    val queue = vm.queueFor(lane)
    val cursor = vm.cursor(lane)
    val settings by vm.settings.collectAsState()
    // 订阅媒体与桶变化：queueFor/itemsIn 直接读 StateFlow 不会主动触发重组
    val all by vm.all.collectAsState()
    all.size
    val buckets by vm.buckets.collectAsState()
    buckets.size

    val index = cursor.coerceIn(0, queue.size)

    // 三个桶的累计数（按当前入口过滤）
    val keepCount = vm.itemsIn(Bucket.KEPT, lane).size
    val pendingCount = vm.itemsIn(Bucket.PENDING, lane).size
    val trashCount = vm.itemsIn(Bucket.TRASH, lane).size

    var feedback by remember { mutableStateOf<SwipeFeedback?>(null) }
    var seq by remember { mutableIntStateOf(0) }
    // 横屏播放期间冻结整理操作，退出横屏后才恢复左滑右滑
    var landscapeItem by remember { mutableStateOf<MediaItem?>(null) }

    // 浮动数字 750ms 后自动消失
    LaunchedEffect(feedback?.seq) {
        val f = feedback
        if (f != null) {
            delay(750)
            if (feedback?.seq == f.seq) feedback = null
        }
    }

    // 游标越界时归零
    LaunchedEffect(queue.size) {
        if (cursor > queue.size && queue.isNotEmpty()) vm.setCursor(lane, queue.size)
    }

    // 统一执行分类：手势滑动和按钮点击都走这里
    fun act(action: SwipeAction) {
        if (landscapeItem != null) return
        if (queue.isEmpty() || index >= queue.size) return
        val item = queue[index]
        vm.swipe(item, action, lane, index)
        vm.setCursor(lane, index + 1)
        seq += 1
        feedback = SwipeFeedback(action, seq)
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize().background(C.Page)) {
        // 入口切换
        Row(
            modifier = Modifier.fillMaxWidth().background(C.Surface).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LaneTab("照片", Lane.PHOTO, lane, onLaneChange)
            LaneTab("视频", Lane.VIDEO, lane, onLaneChange)
            LaneTab("合并", Lane.ALL, lane, onLaneChange)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { vm.undoLast() }, enabled = vm.canUndo()) {
                Icon(Icons.Rounded.Undo, "撤销", tint = if (vm.canUndo()) C.Info else C.Ink3)
            }
            IconButton(onClick = onOpenFilter) {
                Icon(Icons.Rounded.Menu, "筛选", tint = C.Ink2)
            }
            IconButton(onClick = {
                vm.reload()
                vm.notify("已刷新相册")
            }) {
                Icon(Icons.Rounded.Refresh, "刷新", tint = C.Ink2)
            }
        }

        // 进度
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (queue.isEmpty()) "整理完成" else "还剩 ${queue.size - cursor.coerceAtMost(queue.size)} 张",
                color = C.Ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.weight(1f))
            vm.toast.collectAsState().value?.let {
                Text(it, color = C.Info, fontSize = 12.sp)
            }
        }

        // 卡片区
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
        ) {
            if (queue.isEmpty() || index >= queue.size) {
                EmptyQueue(onOpenFilter)
            } else {
                val item = queue[index]
                // 背景叠层卡片
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .alpha(0.5f)
                        .background(C.Line, RoundedCornerShape(20.dp))
                )
                key(item.id) {
                    SwipeCard(
                        item = item,
                        sensitivity = settings.gestureSensitivity,
                        onSwiped = { action -> act(action) },
                        videoAutoPlay = settings.videoAutoPlay,
                        gesturesEnabled = landscapeItem == null,
                        onRequestLandscape = { landscapeItem = item }
                    )
                }
            }
        }

        // 三个操作按钮：← 保留 / ↓ 待定 / → 删除，带累计数与浮动数字
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            ActionCell(
                label = "保留", arrow = Icons.Rounded.ArrowBack, count = keepCount,
                color = C.Keep, bg = C.KeepBg, delta = "+1",
                action = SwipeAction.KEEP, feedback = feedback, onAction = { act(SwipeAction.KEEP) }
            )
            ActionCell(
                label = "待定", arrow = Icons.Rounded.ArrowDownward, count = pendingCount,
                color = C.Pending, bg = C.PendingBg, delta = "+1",
                action = SwipeAction.PENDING, feedback = feedback, onAction = { act(SwipeAction.PENDING) }
            )
            ActionCell(
                label = "删除", arrow = Icons.Rounded.ArrowForward, count = trashCount,
                color = C.Delete, bg = C.DeleteBg, delta = "-1",
                action = SwipeAction.TRASH, feedback = feedback, onAction = { act(SwipeAction.TRASH) }
            )
        }
    }

    landscapeItem?.let { item ->
        LandscapeVideoPlayer(
            item = item,
            autoPlay = settings.videoAutoPlay,
            onClose = { landscapeItem = null }
        )
    }
    }
}

/** 单个操作按钮：点击触发 + 在按钮上按对应方向滑动也能触发；上方浮动显示 +1/-1 */
@Composable
private fun RowScope.ActionCell(
    label: String,
    arrow: ImageVector,
    count: Int,
    color: Color,
    bg: Color,
    delta: String,
    action: SwipeAction,
    feedback: SwipeFeedback?,
    onAction: () -> Unit
) {
    // 按钮上滑动的累加量（仅回调中读写，不参与组合）
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }

    Box(modifier = Modifier.weight(1f)) {
        // 浮动数字：每次操作重播一次上浮淡出
        val fb = feedback
        if (fb != null && fb.action == action) {
            key(fb.seq) {
                FloatingDelta(
                    text = delta,
                    color = color,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(bg)
                .clickable { onAction() }
                .pointerInput(action) {
                    detectDragGestures(
                        onDrag = { change, amount ->
                            change.consume()
                            dragX += amount.x
                            dragY += amount.y
                        },
                        onDragEnd = {
                            val hit = when (action) {
                                SwipeAction.KEEP -> dragX < -40f
                                SwipeAction.TRASH -> dragX > 40f
                                SwipeAction.PENDING -> dragY > 40f
                            }
                            dragX = 0f
                            dragY = 0f
                            if (hit) onAction()
                        },
                        onDragCancel = { dragX = 0f; dragY = 0f }
                    )
                }
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(arrow, null, tint = color, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "$label  $count",
                    color = color,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }
    }
}

/** 浮动数字：上浮 + 淡出 */
@Composable
private fun FloatingDelta(text: String, color: Color, modifier: Modifier = Modifier) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val progress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 700),
        label = "delta"
    )
    Text(
        text = text,
        color = color.copy(alpha = 1f - progress),
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        modifier = modifier.offset(y = (-26.dp * progress))
    )
}

@Composable
private fun LaneTab(label: String, target: Lane, current: Lane, onChange: (Lane) -> Unit) {
    val active = target == current
    Box(
        modifier = Modifier
            .clickable { onChange(target) }
            .background(
                if (active) C.KeepBg else Color.Transparent,
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            color = if (active) C.Keep else C.Ink2,
            fontSize = 14.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun EmptyQueue(onOpenFilter: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("✓", color = C.Keep, fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Text("这一组都整理完了", color = C.Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text("可以换个筛选条件继续", color = C.Ink3, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .clickable { onOpenFilter() }
                    .background(C.KeepBg, RoundedCornerShape(10.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text("打开筛选", color = C.Keep, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
