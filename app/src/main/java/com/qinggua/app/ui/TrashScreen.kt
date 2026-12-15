package com.qinggua.app.ui

import androidx.compose.foundation.layout.width
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qinggua.app.data.AppViewModel
import com.qinggua.app.data.Bucket
import com.qinggua.app.data.MediaItem
import com.qinggua.app.data.MediaRepository

/** 回收箱：多选/全选后真删 */
@Composable
fun TrashScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val items = vm.itemsIn(Bucket.TRASH)
    val all by vm.all.collectAsState()
    val buckets by vm.buckets.collectAsState()
    all.size
    buckets.size
    val settings by vm.settings.collectAsState()
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingTargets by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var viewingIndex by remember { mutableStateOf<Int?>(null) }
    var landscapeItem by remember { mutableStateOf<MediaItem?>(null) }
    var focus by remember { mutableStateOf<Pair<Int, Long>?>(null) }
    // 全屏里点「彻底删除」时记住页码，真删后让全屏继续停在同一位置或自动关闭
    var viewerDeletePage by remember { mutableStateOf<Int?>(null) }

    fun focusOn(page: Int) {
        focus = page.coerceIn(0, items.lastIndex) to android.os.SystemClock.elapsedRealtime()
    }

    fun finishViewerDelete() {
        val page = viewerDeletePage ?: return
        viewerDeletePage = null
        viewingIndex = if (page >= items.size - 1) null else page
    }

    val deleteLauncher: ActivityResultLauncher<IntentSenderRequest> =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                vm.onDeleted(pendingTargets.map { it.id })
                selected = emptySet()
                finishViewerDelete()
            }
            pendingTargets = emptyList()
        }

    // 边缘返回逐层退出：确认弹窗 → 横屏播放 → 全屏看图
    androidx.activity.compose.BackHandler(confirmDelete) {
        confirmDelete = false
        viewerDeletePage = null
    }
    androidx.activity.compose.BackHandler(viewingIndex != null) {
        viewingIndex?.let { focusOn(it) }
        viewingIndex = null
    }
    androidx.activity.compose.BackHandler(landscapeItem != null) { landscapeItem = null }

    val aliveSelected = selected.intersect(items.map { it.id }.toSet())

    fun requestRealDelete() {
        val targets = items.filter { it.id in aliveSelected }
        if (targets.isEmpty()) return
        // 无论走不走 App 自绘确认，都要先把 targets 记到 pendingTargets：
        // 系统删除授权弹窗的回调是从这里取 id 计数的，漏记就会提示"删除了 0 张"。
        pendingTargets = targets
        if (settings.trashConfirm) {
            confirmDelete = true
        } else {
            executeDelete(context, targets, deleteLauncher, vm) { selected = emptySet() }
        }
    }

    // 全屏看图里的「彻底删除」只弹系统那一次授权，不再叠加 App 自绘确认弹窗
    fun deleteFromViewer(item: MediaItem, page: Int) {
        viewerDeletePage = page
        pendingTargets = listOf(item)
        executeDelete(context, listOf(item), deleteLauncher, vm) { finishViewerDelete() }
    }

    Column(modifier = Modifier.fillMaxSize().background(C.Page)) {
        ScreenHeader("回收箱", "共 ${items.size} 张 · 点图看大图，点圈选中，拖动圈圈可批量选") {
            TextButton(onClick = {
                selected = if (aliveSelected.size == items.size && items.isNotEmpty())
                    emptySet() else items.map { it.id }.toSet()
            }) {
                Text(
                    if (aliveSelected.size == items.size && items.isNotEmpty()) "取消全选" else "全选",
                    color = C.Info, fontSize = 13.sp
                )
            }
        }
        Box(
            modifier = Modifier.fillMaxWidth().background(C.DeleteBg).padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Text("选中的照片会从手机里真正删除，不可恢复", color = C.Delete, fontSize = 12.sp)
        }

        MediaGrid(
            items = items,
            selectionMode = false,
            viewWithSelection = true,
            selected = aliveSelected,
            onToggle = { id -> selected = if (id in selected) selected - id else selected + id },
            onTap = { item ->
                val idx = items.indexOf(item).coerceAtLeast(0)
                focusOn(idx)
                viewingIndex = idx
            },
            onLongPress = { item ->
                val idx = items.indexOf(item).coerceAtLeast(0)
                focusOn(idx)
                viewingIndex = idx
            },
            onSelectStart = { id -> selected = selected + id },
            onSelectEnter = { id -> if (id !in selected) selected = selected + id },
            focus = focus,
            modifier = Modifier.weight(1f),
            fill = false
        )

        Box(modifier = Modifier.fillMaxWidth().background(C.Surface).padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ActionButton(
                    "移回待整理",
                    onClick = {
                        if (aliveSelected.isEmpty()) { vm.notify("先选择照片"); return@ActionButton }
                        vm.backToUnreviewed(aliveSelected, desc = "已从回收箱移回待整理 ${aliveSelected.size} 张")
                        selected = emptySet()
                    },
                    modifier = Modifier.weight(1f),
                    color = C.Info,
                    background = C.InfoBg,
                    enabled = aliveSelected.isNotEmpty()
                )
                Spacer(Modifier.width(12.dp))
                ActionButton(
                    "彻底删除${if (aliveSelected.isNotEmpty()) " (${aliveSelected.size})" else ""}",
                    onClick = { requestRealDelete() },
                    modifier = Modifier.weight(1f),
                    color = C.Delete,
                    background = C.DeleteBg,
                    enabled = aliveSelected.isNotEmpty()
                )
            }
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
            actionLeftLabel = "移回待整理",
            actionRightLabel = "彻底删除",
            onKeep = { item, page ->
                vm.backToUnreviewed(setOf(item.id), desc = "已从回收箱移回待整理 1 张")
                if (page >= items.size - 1) viewingIndex = null
            },
            onDelete = { item, page -> deleteFromViewer(item, page) }
        )
    }

    landscapeItem?.let { item ->
        LandscapeVideoPlayer(
            item = item,
            autoPlay = settings.videoAutoPlay,
            onClose = { landscapeItem = null }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("确认真正删除") },
            text = { Text("将从手机里永久删除选中的 ${pendingTargets.size} 张照片/视频，此操作不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    executeDelete(context, pendingTargets, deleteLauncher, vm) {
                        selected = emptySet()
                        finishViewerDelete()
                    }
                }) { Text("确认删除", color = C.Delete) }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewerDeletePage = null
                }) { Text("取消") }
            }
        )
    }
}

/** 执行真删：Android 11+ 走系统确认弹窗，低版本直接删 */
private fun executeDelete(
    context: android.content.Context,
    targets: List<MediaItem>,
    launcher: ActivityResultLauncher<IntentSenderRequest>,
    vm: AppViewModel,
    onDone: () -> Unit
) {
    if (targets.isEmpty()) return
    val sender = MediaRepository.createDeleteRequest(context, targets)
    if (sender != null) {
        launcher.launch(IntentSenderRequest.Builder(sender).build())
    } else {
        MediaRepository.deleteLegacy(context, targets)
        vm.onDeleted(targets.map { it.id })
        onDone()
    }
}
