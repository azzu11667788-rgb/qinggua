package com.qinggua.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qinggua.app.data.AppViewModel

/** 筛选页：日期（年 → 月 → 日）+ 相册 + 排序。日期放在最前面。 */
@Composable
fun FilterScreen(vm: AppViewModel, onBack: () -> Unit) {
    // 系统返回键也能退出筛选页，避免只能点页面上的返回箭头
    BackHandler(enabled = true) { onBack() }

    val f by vm.filter.collectAsState()
    val albums = vm.albums()
    val years = vm.years()
    val months = if (f.year != null) vm.monthsOf(f.year!!) else emptyList()
    val days = if (f.year != null && f.month != null) vm.daysOf(f.year!!, f.month!!) else emptyList()

    Column(modifier = Modifier.fillMaxSize().background(C.Page)) {
        ScreenHeader("筛选", "日期可精确到某一天，选好后点完成") {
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
            SectionTitle("日期选图（年 → 月 → 日）")

            Text("年份", color = C.Ink3, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
            FlowChips(
                options = listOf<Pair<String, Int?>>("全部年份" to null) +
                    years.map { y -> "${y}年" to (y as Int?) },
                selected = f.year
            ) { value ->
                vm.updateFilter { it.copy(year = value, month = null, day = null) }
            }

            if (f.year != null) {
                Spacer(Modifier.height(16.dp))
                Text("月份", color = C.Ink3, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
                FlowChips(
                    options = listOf<Pair<String, Int?>>("全年" to null) +
                        months.map { m -> "${m}月" to (m as Int?) },
                    selected = f.month
                ) { value ->
                    vm.updateFilter { it.copy(month = value, day = null) }
                }
            }

            if (f.year != null && f.month != null) {
                Spacer(Modifier.height(16.dp))
                Text("日期", color = C.Ink3, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
                FlowChips(
                    options = listOf<Pair<String, Int?>>("整月" to null) +
                        days.map { d -> "${d}日" to (d as Int?) },
                    selected = f.day
                ) { value ->
                    vm.updateFilter { it.copy(day = value) }
                }
            }

            Spacer(Modifier.height(22.dp))
            SectionTitle("排序")
            Row {
                Chip("最新在前", f.sortNewestFirst) {
                    vm.updateFilter { it.copy(sortNewestFirst = true) }
                }
                Spacer(Modifier.width(12.dp))
                Chip("最老在前", !f.sortNewestFirst) {
                    vm.updateFilter { it.copy(sortNewestFirst = false) }
                }
            }

            Spacer(Modifier.height(22.dp))
            SectionTitle("相册")
            FlowChipsString(
                options = listOf("全部" to null) + albums.map { it to it },
                selected = f.bucketName
            ) { value -> vm.updateFilter { it.copy(bucketName = value) } }

            Spacer(Modifier.height(32.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(C.KeepBg)
                    .clickable { onBack() }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("完成", color = C.Keep, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = C.Ink2, fontSize = 12.sp, modifier = Modifier.padding(bottom = 10.dp))
}

@Composable
private fun Chip(text: String, active: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .widthIn(max = 220.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) C.InfoBg else C.Surface)
            .clickable { onClick() }
            .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, color = if (active) C.Info else C.Ink2, fontSize = 13.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowChips(
    options: List<Pair<String, Int?>>,
    selected: Int?,
    onSelect: (Int?) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (label, value) ->
            Chip(label, selected == value) { onSelect(value) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowChipsString(
    options: List<Pair<String, String?>>,
    selected: String?,
    onSelect: (String?) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (label, value) ->
            Chip(label, selected == value) { onSelect(value) }
        }
    }
}
