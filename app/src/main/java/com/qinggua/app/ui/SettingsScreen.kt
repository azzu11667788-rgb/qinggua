package com.qinggua.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.qinggua.app.data.AppViewModel
import com.qinggua.app.data.GestureAction

/** 灵敏度档位：高最灵敏（默认），阈值越小越灵敏 */
private fun sensitivityLabel(value: Float): String = when {
    kotlin.math.abs(value - 0.05f) < 0.006f -> "高"
    kotlin.math.abs(value - 0.08f) < 0.006f -> "中"
    else -> "低"
}

/** 设置页 */
@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s by vm.settings.collectAsState()

    Column(modifier = Modifier.fillMaxSize().background(C.Page)) {
        ScreenHeader("设置", "清瓜 · 版本 4.28") {
            IconButton(onClick = onBack) {
                Icon(Icons.Rounded.ArrowBack, "返回", tint = C.Ink2)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            SettingsCard {
                ChoiceRow(
                    "显示模式",
                    currentLabel = when (s.themeMode) {
                        1 -> "浅色"; 2 -> "夜间"; else -> "跟随系统"
                    },
                    listOf("跟随系统" to 0, "浅色" to 1, "夜间" to 2)
                ) { _, value ->
                    vm.updateSettings { it.copy(themeMode = value as Int) }
                }
                Divider()
                // 皮肤作为「显示模式」内的子项：一排紧凑按钮，切换即刻换配色，无需重启
                SkinRow(s.skin) { id ->
                    vm.updateSettings { it.copy(skin = id) }
                }
                Divider()
                ToggleRow(
                    "隐私锁",
                    "打开时用手机锁屏的指纹或面容解锁",
                    s.unlockEnabled
                ) { vm.updateSettings { it.copy(unlockEnabled = it.unlockEnabled.not()) } }
                Divider()
                ChoiceRow(
                    "手势灵敏度",
                    currentLabel = sensitivityLabel(s.gestureSensitivity),
                    listOf("低" to 0.12f, "中" to 0.08f, "高" to 0.05f)
                ) { _, value ->
                    vm.updateSettings { it.copy(gestureSensitivity = value as Float) }
                }
                Divider()
                ToggleRow(
                    "视频自动播放",
                    "切到视频卡片时自动在原地播放，可关闭后手动点播放",
                    s.videoAutoPlay
                ) { vm.updateSettings { it.copy(videoAutoPlay = it.videoAutoPlay.not()) } }
                Divider()
                ChoiceRow(
                    "撤销步数",
                    currentLabel = s.undoLimit.toString(),
                    listOf("10" to 10, "20" to 20, "50" to 50)
                ) { _, value ->
                    vm.updateSettings { it.copy(undoLimit = value as Int) }
                }
                Divider()
                ToggleRow(
                    "删除前二次确认",
                    "回收箱真删时再弹一次确认",
                    s.trashConfirm
                ) { vm.updateSettings { it.copy(trashConfirm = it.trashConfirm.not()) } }
            }

            Spacer(Modifier.height(20.dp))
            // 删除特效 + 火箭合并为一个设置项：先选特效，再选该特效用的火箭
            SettingsCard {
                ChoiceRow(
                    "删除特效",
                    currentLabel = when (s.deleteEffect) {
                        1 -> "图片飞出"; 2 -> "金粉爆炸"; 3 -> "缓速飞出"; 4 -> "功德+1"; else -> "火箭升空"
                    },
                    listOf(
                        "火箭升空" to 0, "图片飞出" to 1, "金粉爆炸" to 2,
                        "缓速飞出" to 3, "功德+1" to 4
                    )
                ) { _, value ->
                    vm.updateSettings { it.copy(deleteEffect = value as Int) }
                }
                if (s.deleteEffect == 4) {
                    Divider()
                    // 输入先存草稿，点「确认」才真正写入设置，避免输入中途误触发
                    var draft by remember(s.meritText) { mutableStateOf(s.meritText) }
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                        Text("编辑文案", color = C.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = draft,
                                onValueChange = { v -> draft = v.take(10) },
                                singleLine = true,
                                label = { Text("删除时飘出的文字", fontSize = 11.sp) },
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            ActionButton(
                                "确认",
                                onClick = {
                                    val text = draft.trim().ifBlank { "功德 +1" }
                                    draft = text
                                    vm.updateSettings { it.copy(meritText = text) }
                                    vm.notify("文案已保存")
                                },
                                color = C.Keep,
                                background = C.KeepBg
                            )
                        }
                    }
                }
                // 火箭升空特效的样式选择，作为"删除特效"栏目内的子项，不再单独开栏目
                if (s.deleteEffect == 0) {
                    Divider()
                    RocketPicker(vm, s.rocketId) { id ->
                        vm.updateSettings { it.copy(rocketId = id) }
                    }
                }
                Divider()
                val version by vm.assets.catalogVersion.collectAsState()
                val effects by vm.assets.effectCount.collectAsState()
                val skins by vm.assets.skinCount.collectAsState()
                Text(
                    "素材库版本 ${if (version > 0) "v$version" else "内置"} · 特效 $effects · 皮肤 $skins",
                    color = C.Ink3, fontSize = 11.sp,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                Text(
                    "检查新素材",
                    color = C.Info, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.refreshAssets() }
                        .padding(vertical = 12.dp)
                )
            }

            Spacer(Modifier.height(20.dp))
            // 自定义手势：四个方向各绑一个动作，四动作一一对应，选重复时自动交换
            SettingsCard {
                Text(
                    "自定义手势",
                    color = C.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
                Text(
                    "左 / 右 / 上 / 下滑动分别执行哪个动作，四个动作会自动分配，不会重复",
                    color = C.Ink3, fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                fun pickaction(dir: String, chosen: GestureAction) {
                    vm.updateSettings { cur ->
                        val slots = linkedMapOf(
                            "左" to cur.gestureLeft, "右" to cur.gestureRight,
                            "上" to cur.gestureUp, "下" to cur.gestureDown
                        )
                        // 若 chosen 已被别的方向占用，把那个方向换成当前方向原来的动作（交换）
                        val other = slots.entries.firstOrNull { it.key != dir && it.value == chosen }?.key
                        if (other != null) slots[other] = slots[dir]!!
                        slots[dir] = chosen
                        cur.copy(
                            gestureLeft = slots["左"]!!, gestureRight = slots["右"]!!,
                            gestureUp = slots["上"]!!, gestureDown = slots["下"]!!
                        )
                    }
                }
                GestureRow("左滑", s.gestureLeft) { pickaction("左", it) }
                Divider()
                GestureRow("右滑", s.gestureRight) { pickaction("右", it) }
                Divider()
                GestureRow("上滑", s.gestureUp) { pickaction("上", it) }
                Divider()
                GestureRow("下滑", s.gestureDown) { pickaction("下", it) }
            }

            Spacer(Modifier.height(20.dp))
            SettingsCard {
                Text(
                    "重新学习手势",
                    color = C.Info, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            vm.updateSettings { it.copy(handbookSeen = false) }
                            vm.requestHandbook()
                            onBack()
                        }
                        .padding(vertical = 14.dp)
                )
            }

            Spacer(Modifier.height(20.dp))
            Text(
                "所有整理记录只保存在这台手机上，不上传、不登录。素材更新只做单向下载。",
                color = C.Ink3, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(C.Surface)
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        content()
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onChange() }.padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = C.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = C.Ink3, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = { onChange() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                checkedTrackColor = C.Keep
            )
        )
    }
}

@Composable
private fun ChoiceRow(
    title: String,
    currentLabel: String,
    options: List<Pair<String, *>>,
    onPick: (String, Any) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = C.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(currentLabel, color = C.Ink3, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        // 每行最多 3 项，超出自动换行，避免选项多时挤出屏幕
        options.chunked(3).forEach { rowItems ->
            Row {
                rowItems.forEach { (label, value) ->
                    val active = label == currentLabel
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) C.KeepBg else C.Page)
                            .clickable { onPick(label, value as Any) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(label, color = if (active) C.Keep else C.Ink2, fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** 一行手势方向 + 四个动作按钮 */
@Composable
private fun GestureRow(label: String, current: GestureAction, onPick: (GestureAction) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = C.Ink2, fontSize = 13.sp, modifier = Modifier.width(42.dp))
        Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GestureAction.values().forEach { a ->
                val active = a == current
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) C.KeepBg else C.Page)
                        .clickable { onPick(a) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        a.label,
                        color = if (active) C.Keep else C.Ink2,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun RocketPicker(vm: AppViewModel, selectedId: String, onPick: (String) -> Unit) {
    val rockets by vm.assets.rockets.collectAsState()
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text("选择火箭样式", color = C.Ink3, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(10.dp))
        rockets.forEach { rocket ->
            val active = rocket.id == selectedId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) C.KeepBg else C.Page)
                    .clickable { onPick(rocket.id) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = rocket.model,
                    contentDescription = rocket.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(46.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(rocket.name, color = if (active) C.Keep else C.Ink, fontSize = 14.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                    Text(
                        if (rocket.builtin) "内置" else "已下载",
                        color = C.Ink3, fontSize = 10.sp
                    )
                }
                if (active) {
                    Text("✓", color = C.Keep, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Divider() {
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(C.Line)
    )
}

/** 皮肤选择：作为「显示模式」内的子项，横向 4 个紧凑按钮，带配色小色块，点选即换肤，无需重启 */
@Composable
private fun SkinRow(current: Int, onPick: (Int) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("皮肤", color = C.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(6.dp))
            Text(
                if (current == Skins.FRESH) "切换后立即改变 App 配色" else "当前皮肤配色优先，不随显示模式变化",
                color = C.Ink3,
                fontSize = 10.sp
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (id in 0 until Skins.names.size) {
                val active = id == current
                val pal = Skins.preview(id)
                val short = when (id) { 0 -> "清瓜"; 1 -> "墨金"; 2 -> "留白"; else -> "琉璃" }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) C.KeepBg else C.Page)
                        .border(
                            if (active) 1.5.dp else 1.dp,
                            if (active) C.Keep else C.Line,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onPick(id) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .border(1.dp, C.Line, RoundedCornerShape(4.dp))
                    ) {
                        Spacer(Modifier.size(width = 8.dp, height = 16.dp).background(pal.Keep))
                        Spacer(Modifier.size(width = 8.dp, height = 16.dp).background(pal.Ink))
                        Spacer(Modifier.size(width = 8.dp, height = 16.dp).background(pal.Delete))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        short,
                        color = if (active) C.Keep else C.Ink2,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}
