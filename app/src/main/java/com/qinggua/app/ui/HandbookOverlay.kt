package com.qinggua.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 半透明手势教学遮罩：首次进入自动显示，也可手动重新学习 */
@Composable
fun HandbookOverlay(onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xCC11110C))
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(C.Surface)
                .padding(horizontal = 22.dp, vertical = 24.dp)
                .clickable(enabled = false) {},
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("这样整理照片", color = C.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("三张同屏，中间的等你决定", color = C.Ink3, fontSize = 12.sp)
            Spacer(Modifier.height(18.dp))

            GuideRow("←", "向左滑", "翻到下一张，当前这张自动保留", C.Keep, C.KeepBg)
            Spacer(Modifier.height(12.dp))
            GuideRow("→", "向右滑", "回看上一张，不改变任何分类", C.Info, C.InfoBg)
            Spacer(Modifier.height(12.dp))
            GuideRow("↑", "向上滑", "删除，金色「发财」火箭飞出", C.Delete, C.DeleteBg)
            Spacer(Modifier.height(12.dp))
            GuideRow("↓", "向下滑", "移入待定，稍后再决定", C.Pending, C.PendingBg)

            Spacer(Modifier.height(22.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(C.Keep)
                    .clickable { onDismiss() }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("知道了", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(6.dp))
            Text("点空白处也可关闭", color = C.Ink3, fontSize = 11.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun GuideRow(
    arrow: String,
    title: String,
    desc: String,
    color: Color,
    bg: Color
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Text(arrow, color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = C.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(desc, color = C.Ink2, fontSize = 12.sp)
        }
    }
}
