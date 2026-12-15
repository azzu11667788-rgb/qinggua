package com.qinggua.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qinggua.app.data.AppViewModel
import com.qinggua.app.data.Bucket
import com.qinggua.app.data.Lane
import com.qinggua.app.data.MediaItem

/** 主整理页：三入口 + 转盘卡片流 + 顶部图标；底部按钮已去掉，改为纯手势 */
@Composable
fun SwipeScreen(
    vm: AppViewModel,
    lane: Lane,
    onLaneChange: (Lane) -> Unit,
    onOpenFilter: () -> Unit,
    onOpenPending: () -> Unit
) {
    val settings by vm.settings.collectAsState()
    var landscapeItem by remember { mutableStateOf<MediaItem?>(null) }
    val rocketModel = remember(settings.rocketId) { vm.assets.rocketById(settings.rocketId).model }

    CarouselSession(
        vm = vm,
        lane = lane,
        sensitivity = settings.gestureSensitivity,
        videoAutoPlay = settings.videoAutoPlay,
        rocketModel = rocketModel,
        deleteEffect = settings.deleteEffect,
        meritText = settings.meritText,
        gestureLeft = settings.gestureLeft,
        gestureRight = settings.gestureRight,
        gestureUp = settings.gestureUp,
        gestureDown = settings.gestureDown,
        onRequestLandscape = { landscapeItem = it },
        banner = { SwipeBanner(vm, lane, onLaneChange, onOpenFilter) }
    )

    landscapeItem?.let { item ->
        LandscapeVideoPlayer(
            item = item,
            autoPlay = settings.videoAutoPlay,
            onClose = { landscapeItem = null }
        )
    }
}

@Composable
private fun SwipeBanner(
    vm: AppViewModel,
    lane: Lane,
    onLaneChange: (Lane) -> Unit,
    onOpenFilter: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().background(C.Page)) {
        // 入口切换 + 三个图标：撤销 / 筛选 / 刷新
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

        // 进度 + 手势说明入口
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val all by vm.all.collectAsState()
            val buckets by vm.buckets.collectAsState()
            val remain = all.count { item ->
                vm.bucketOf(item.id) == Bucket.UNREVIEWED && when (lane) {
                    Lane.PHOTO -> !item.isVideo
                    Lane.VIDEO -> item.isVideo
                    Lane.ALL -> true
                }
            }
            Text(
                text = if (remain == 0) "整理完成" else "还剩 $remain 张",
                color = C.Ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.weight(1f))
            val toast by vm.toast.collectAsState()
            if (toast != null) {
                Text(toast!!, color = C.Info, fontSize = 12.sp)
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(C.Surface)
                        .clickable { vm.requestHandbook() }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("手势说明", color = C.Ink3, fontSize = 11.sp)
                }
            }
            buckets.size
        }
    }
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
