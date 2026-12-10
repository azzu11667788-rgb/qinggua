package com.qinggua.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.qinggua.app.data.AppViewModel

/** 灵敏度档位：高最灵敏（默认），中比旧版中更灵敏，低等于旧版中 */
private fun sensitivityLabel(value: Float): String = when {
    kotlin.math.abs(value - 0.12f) < 0.005f -> "高"
    kotlin.math.abs(value - 0.18f) < 0.005f -> "中"
    else -> "低"
}

/** 设置页 */
@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s by vm.settings.collectAsState()

    Column(modifier = Modifier.fillMaxSize().background(C.Page)) {
        ScreenHeader("设置", "清瓜 · 版本 4.0") {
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
            // 皮肤选择（放最前）：切换即刻改变全 App 配色与桌面图标
            SettingsCard {
                SkinPicker(s.skin) { id ->
                    vm.updateSettings { it.copy(skin = id) }
                }
            }

            Spacer(Modifier.height(20.dp))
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
                ToggleRow(
                    "隐私锁",
                    "打开时用手机锁屏的指纹或面容解锁",
                    s.unlockEnabled
                ) { vm.updateSettings { it.copy(unlockEnabled = it.unlockEnabled.not()) } }
                Divider()
                ChoiceRow(
                    "手势灵敏度",
                    currentLabel = sensitivityLabel(s.gestureSensitivity),
                    listOf("低" to 0.26f, "中" to 0.18f, "高" to 0.12f)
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
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                        Text("功德文案", color = C.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = s.meritText,
                            onValueChange = { v -> vm.updateSettings { it.copy(meritText = v.take(10)) } },
                            singleLine = true,
                            label = { Text("删除时飘出的文字", fontSize = 11.sp) },
                            modifier = Modifier.fillMaxWidth()
                        )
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

/** 皮肤选择：4 个卡片，带配色预览条纹，点选即刻换肤 + 换桌面图标 */
@Composable
private fun SkinPicker(current: Int, onPick: (Int) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text("皮肤", color = C.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        Text("切换后全 App 配色与桌面图标一起改变", color = C.Ink3, fontSize = 11.sp)
        Spacer(Modifier.height(12.dp))
        for (id in 0 until Skins.names.size) {
            val active = id == current
            val pal = Skins.preview(id)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) C.KeepBg else C.Page)
                    .border(
                        if (active) 1.5.dp else 0.dp,
                        if (active) C.Keep else androidx.compose.ui.graphics.Color.Transparent,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onPick(id) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 配色预览：主色 / 浅底 / 文字 / 强调 四条
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, C.Line, RoundedCornerShape(6.dp))
                ) {
                    Spacer(Modifier.size(width = 11.dp, height = 30.dp).background(pal.Keep))
                    Spacer(Modifier.size(width = 11.dp, height = 30.dp).background(pal.KeepBg))
                    Spacer(Modifier.size(width = 11.dp, height = 30.dp).background(pal.Ink))
                    Spacer(Modifier.size(width = 11.dp, height = 30.dp).background(pal.Delete))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        Skins.name(id),
                        color = if (active) C.Keep else C.Ink,
                        fontSize = 14.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                    Text(Skins.desc(id), color = C.Ink3, fontSize = 10.sp)
                }
                if (active) {
                    Text("✓", color = C.Keep, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
