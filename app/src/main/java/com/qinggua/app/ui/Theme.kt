package com.qinggua.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 一套完整配色（4 皮肤 × 2 明暗 = 8 套） */
data class Palette(
    val Keep: Color, val KeepBg: Color,
    val Delete: Color, val DeleteBg: Color,
    val Pending: Color, val PendingBg: Color,
    val Info: Color, val InfoBg: Color,
    val Ink: Color, val Ink2: Color, val Ink3: Color,
    val Line: Color, val Surface: Color, val Page: Color
)

/** 皮肤定义：0 清瓜本味（默认）/ 1 墨玉鎏金 / 2 极简留白 / 3 琉璃青冰 */
object Skins {
    const val FRESH = 0
    const val INK_GOLD = 1
    const val MINIMAL = 2
    const val GLASS = 3

    val names = listOf("清瓜本味", "墨玉鎏金", "极简留白", "琉璃青冰")
    val descs = listOf("清新自然", "东方高级", "极简理性", "通透玻璃")
    fun name(id: Int): String = names.getOrNull(id) ?: names[0]
    fun desc(id: Int): String = descs.getOrNull(id) ?: descs[0]
    fun safe(id: Int): Int = if (id in names.indices) id else FRESH

    /** 设置页预览用的配色（固定取浅色，与当前主题无关） */
    fun preview(id: Int): Palette = palette(id, false)

    // ---------- 清瓜本味（默认，沿用原配色） ----------
    private val freshLight = Palette(
        Color(0xFF1D9E75), Color(0xFFE1F5EE),
        Color(0xFFA32D2D), Color(0xFFFCEBEB),
        Color(0xFFBA7517), Color(0xFFFAEEDA),
        Color(0xFF185FA5), Color(0xFFE6F1FB),
        Color(0xFF1C1C1A), Color(0xFF5F5E5A), Color(0xFF9A9992),
        Color(0xFFE6E4DD), Color(0xFFFFFFFF), Color(0xFFF7F6F2)
    )
    private val freshDark = Palette(
        Color(0xFF5DCAA5), Color(0xFF16382E),
        Color(0xFFF09595), Color(0xFF3D2020),
        Color(0xFFE5B567), Color(0xFF3A2C16),
        Color(0xFF8AB4F8), Color(0xFF1C2C40),
        Color(0xFFECECE6), Color(0xFFB7B6B0), Color(0xFF7E7D77),
        Color(0xFF34352F), Color(0xFF1E1F19), Color(0xFF14150F)
    )

    // ---------- 墨玉鎏金 ----------
    private val inkLight = Palette(
        Color(0xFF8A6A2F), Color(0xFFF4EDDB),
        Color(0xFFB23A2E), Color(0xFFF8E6E2),
        Color(0xFF9A6B2F), Color(0xFFF5EBD8),
        Color(0xFF5C6A8A), Color(0xFFE8EBF3),
        Color(0xFF2A2620), Color(0xFF6B6355), Color(0xFFA39A88),
        Color(0xFFE4DCC8), Color(0xFFFCFAF4), Color(0xFFF5F0E4)
    )
    private val inkDark = Palette(
        Color(0xFFCBA85F), Color(0xFF2C3326),
        Color(0xFFD9755E), Color(0xFF3A2420),
        Color(0xFFD0AE63), Color(0xFF332C1C),
        Color(0xFF9AA8C8), Color(0xFF22283A),
        Color(0xFFF1EADB), Color(0xFFA99E86), Color(0xFF6E6A5C),
        Color(0xFF2C3A31), Color(0xFF1A251E), Color(0xFF111914)
    )

    // ---------- 极简留白 ----------
    private val minimalLight = Palette(
        Color(0xFF1E5FE8), Color(0xFFEAF0FE),
        Color(0xFFE0402E), Color(0xFFFBEBE9),
        Color(0xFFB87A16), Color(0xFFFAF0DC),
        Color(0xFF1E5FE8), Color(0xFFEAF0FE),
        Color(0xFF141414), Color(0xFF6E6E6E), Color(0xFFA6A6A6),
        Color(0xFFE7E7E3), Color(0xFFFFFFFF), Color(0xFFFAFAF8)
    )
    private val minimalDark = Palette(
        Color(0xFF6E9BFF), Color(0xFF16233F),
        Color(0xFFFF7A6B), Color(0xFF3A1E1B),
        Color(0xFFE5B567), Color(0xFF332A16),
        Color(0xFF6E9BFF), Color(0xFF16233F),
        Color(0xFFF5F5F5), Color(0xFFA6A6A6), Color(0xFF6E6E6E),
        Color(0xFF2E2E2E), Color(0xFF1C1C1C), Color(0xFF121212)
    )

    // ---------- 琉璃青冰 ----------
    private val glassLight = Palette(
        Color(0xFF2FA9BE), Color(0xFFDFF1F4),
        Color(0xFFC15C86), Color(0xFFF7E4EC),
        Color(0xFF9A7BC0), Color(0xFFF0E9F7),
        Color(0xFF4A86C5), Color(0xFFE4EFF8),
        Color(0xFF263E4C), Color(0xFF6C8796), Color(0xFF9DB2BD),
        Color(0xFFD6E8EC), Color(0xFFFFFFFF), Color(0xFFEAF2F5)
    )
    private val glassDark = Palette(
        Color(0xFF6FD3E4), Color(0xFF17343C),
        Color(0xFFE58CB2), Color(0xFF3B2230),
        Color(0xFFB79BE6), Color(0xFF2E2540),
        Color(0xFF7BB0E8), Color(0xFF1E3042),
        Color(0xFFEAF4F7), Color(0xFFA9C4CE), Color(0xFF7796A2),
        Color(0xFF2E4750), Color(0xFF1C2C33), Color(0xFF14232A)
    )

    /** 取某皮肤某明暗下的配色 */
    fun palette(skin: Int, dark: Boolean): Palette = when (safe(skin)) {
        INK_GOLD -> if (dark) inkDark else inkLight
        MINIMAL -> if (dark) minimalDark else minimalLight
        GLASS -> if (dark) glassDark else glassLight
        else -> if (dark) freshDark else freshLight
    }
}

/**
 * 全局配色：所有页面读 C 的各个颜色；切换皮肤/明暗后自动重组刷新。
 */
object C {
    private val dark = mutableStateOf(false)
    private val skin = mutableStateOf(Skins.FRESH)
    internal fun setDark(value: Boolean) { dark.value = value }
    internal fun setSkin(value: Int) { skin.value = Skins.safe(value) }

    private val p: Palette get() = Skins.palette(skin.value, dark.value)

    val Keep: Color get() = p.Keep
    val KeepBg: Color get() = p.KeepBg
    val Delete: Color get() = p.Delete
    val DeleteBg: Color get() = p.DeleteBg
    val Pending: Color get() = p.Pending
    val PendingBg: Color get() = p.PendingBg
    val Info: Color get() = p.Info
    val InfoBg: Color get() = p.InfoBg
    val Ink: Color get() = p.Ink
    val Ink2: Color get() = p.Ink2
    val Ink3: Color get() = p.Ink3
    val Line: Color get() = p.Line
    val Surface: Color get() = p.Surface
    val Page: Color get() = p.Page
}

/** 由当前配色生成 Material 色彩方案，保证 Switch / Ripple 等组件也跟随皮肤 */
private fun schemeFor(p: Palette, dark: Boolean) = lightColorScheme(
    primary = p.Keep,
    onPrimary = if (dark) Color(0xFF0B1A14) else Color.White,
    primaryContainer = p.KeepBg,
    secondary = p.Pending,
    background = p.Page,
    onBackground = p.Ink,
    surface = p.Surface,
    onSurface = p.Ink,
    surfaceVariant = p.Page,
    onSurfaceVariant = p.Ink2,
    error = p.Delete,
    onError = Color.White,
    outline = p.Line
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp)
)

private val AppTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun QingGuaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    skin: Int = Skins.FRESH,
    content: @Composable () -> Unit
) {
    // 必须在组合提交后再写全局 State：组合期间写会被同帧读取覆盖，
    // 导致夜间模式下切皮肤颜色不刷新（浅色模式碰巧正常）。
    SideEffect {
        C.setSkin(skin)
        C.setDark(darkTheme)
    }
    MaterialTheme(
        colorScheme = schemeFor(Skins.palette(skin, darkTheme), darkTheme),
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
