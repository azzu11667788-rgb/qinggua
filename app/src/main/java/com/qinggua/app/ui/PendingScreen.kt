package com.qinggua.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qinggua.app.data.AppViewModel
import com.qinggua.app.data.Bucket
import com.qinggua.app.data.Lane
import com.qinggua.app.data.MediaItem
import com.qinggua.app.data.SwipeAction

/** 待定区：网格预览 + 点进去连续二次分类（只能保留/删除，不能再次待定） */
@Composable
fun PendingScreen(vm: AppViewModel, onBack: () -> Unit) {
    val items = vm.itemsIn(Bucket.PENDING)
    val all by vm.all.collectAsState()
    val buckets by vm.buckets.collectAsState()
    val settings by vm.settings.collectAsState()
    all.size
    buckets.size

    // 记录当前审核到第几张；滑动后 item 从列表移除，下一张自动补位到同一位置
    var reviewingIndex by remember { mutableStateOf<Int?>(null) }
    var viewingIndex by remember { mutableStateOf<Int?>(null) }
    var landscapeItem by remember { mutableStateOf<MediaItem?>(null) }
    var focus by remember { mutableStateOf<Pair<Int, Long>?>(null) }

    fun focusOn(page: Int) {
        focus = page.coerceIn(0, items.lastIndex) to android.os.SystemClock.elapsedRealtime()
    }

    // 边缘返回逐层退出：横屏播放 → 全屏看图 → 二次审核
    androidx.activity.compose.BackHandler(reviewingIndex != null) { reviewingIndex = null }
    androidx.activity.compose.BackHandler(viewingIndex != null) {
        viewingIndex?.let { focusOn(it) }
        viewingIndex = null
    }
    androidx.activity.compose.BackHandler(landscapeItem != null) { landscapeItem = null }

    LaunchedEffect(items.size) {
        val idx = reviewingIndex
        if (idx != null) {
            if (items.isEmpty()) reviewingIndex = null
            else if (idx >= items.size) reviewingIndex = items.size - 1
        }
    }

    // 全屏看图时直接分类：删除会真正移入回收箱；删掉最后一张就关掉全屏
    fun classifyFromViewer(target: MediaItem, page: Int, action: SwipeAction) {
        val idx = items.indexOfFirst { it.id == target.id }
        if (idx < 0) return
        vm.swipe(target, action, Lane.ALL, 0)
        // 列表删掉一张后，若原来停在最后一张就关闭全屏，避免 pager 停到越界位置
        if (page >= items.size - 1) viewingIndex = null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (reviewingIndex != null && items.isNotEmpty()) {
            val idx = reviewingIndex!!.coerceIn(0, items.lastIndex)
            val current = items[idx]
            key(current.id) {
                PendingReview(
                    vm = vm,
                    item = current,
                    queueSize = items.size,
                    videoAutoPlay = settings.videoAutoPlay,
                    gesturesEnabled = landscapeItem == null,
                    onRequestLandscape = { landscapeItem = it },
                    onView = { viewingIndex = items.indexOf(current).coerceAtLeast(0) },
                    onSwiped = { action -> vm.swipe(current, action, Lane.ALL, 0) },
                    onDone = { reviewingIndex = null }
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize().background(C.Page)) {
                ScreenHeader("待定", "共 ${items.size} 张 · 点图看大图，点「整理」二次分类") {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, "返回", tint = C.Ink2)
                    }
                    androidx.compose.material3.TextButton(onClick = {
                        if (items.isNotEmpty()) reviewingIndex = 0 else vm.notify("待定区还没有照片")
                    }) {
                        androidx.compose.material3.Text("整理", color = C.Info, fontSize = 13.sp)
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(C.PendingBg)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text("这里只能左滑保留或右滑移到回收箱，不能再次待定", color = C.Pending, fontSize = 12.sp)
                }
                MediaGrid(
                    items = items,
                    selectionMode = false,
                    selected = emptySet(),
                    onToggle = {},
                    onTap = { item ->
                        val idx = items.indexOf(item).coerceAtLeast(0)
                        focusOn(idx)
                        viewingIndex = idx
                    },
                    focus = focus
                )
            }
        }

        viewingIndex?.let { idx ->
            MediaViewer(
                items = items,
                initialIndex = idx,
                videoAutoPlay = settings.videoAutoPlay,
                onClose = { page ->
                    focusOn(page)
                    viewingIndex = null
                },
                onRequestLandscape = { landscapeItem = it },
                showActions = true,
                actionLeftLabel = "保留",
                actionRightLabel = "移到回收箱",
                onKeep = { item, page -> classifyFromViewer(item, page, SwipeAction.KEEP) },
                onDelete = { item, page -> classifyFromViewer(item, page, SwipeAction.TRASH) }
            )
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

@Composable
private fun PendingReview(
    vm: AppViewModel,
    item: MediaItem,
    queueSize: Int,
    videoAutoPlay: Boolean,
    gesturesEnabled: Boolean,
    onRequestLandscape: (MediaItem) -> Unit,
    onView: () -> Unit,
    onSwiped: (SwipeAction) -> Unit,
    onDone: () -> Unit
) {
    val settings by vm.settings.collectAsState()
    Column(modifier = Modifier.fillMaxSize().background(C.Page)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(C.Surface).padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDone) {
                Icon(Icons.Rounded.ArrowBack, "返回", tint = C.Ink2)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(C.PendingBg)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text("待定", color = C.Pending, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
            Text("剩 $queueSize 张", color = C.Ink2, fontSize = 13.sp)
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            SwipeCard(
                item = item,
                sensitivity = settings.gestureSensitivity,
                enabledActions = setOf(SwipeAction.KEEP, SwipeAction.TRASH),
                videoAutoPlay = videoAutoPlay,
                gesturesEnabled = gesturesEnabled,
                onRequestLandscape = { onRequestLandscape(item) },
                onTap = onView,
                onSwiped = onSwiped
            )
        }
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
            Row {
                ActionButton(
                    "保留",
                    onClick = { onSwiped(SwipeAction.KEEP) },
                    modifier = Modifier.weight(1f),
                    color = C.Keep,
                    background = C.KeepBg
                )
                Spacer(Modifier.width(12.dp))
                ActionButton(
                    "移到回收箱",
                    onClick = { onSwiped(SwipeAction.TRASH) },
                    modifier = Modifier.weight(1f),
                    color = C.Delete,
                    background = C.DeleteBg
                )
            }
        }
    }
}
