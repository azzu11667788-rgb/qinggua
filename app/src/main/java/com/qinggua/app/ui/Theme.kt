package com.qinggua.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 全局配色：C 的各个颜色在夜间模式下自动切换，所有页面无需单独改 */
object C {
    private val dark = mutableStateOf(false)
    internal fun setDark(value: Boolean) { dark.value = value }

    val Keep: Color get() = if (dark.value) Color(0xFF5DCAA5) else Color(0xFF1D9E75)
    val KeepBg: Color get() = if (dark.value) Color(0xFF16382E) else Color(0xFFE1F5EE)
    val Delete: Color get() = if (dark.value) Color(0xFFF09595) else Color(0xFFA32D2D)
    val DeleteBg: Color get() = if (dark.value) Color(0xFF3D2020) else Color(0xFFFCEBEB)
    val Pending: Color get() = if (dark.value) Color(0xFFE5B567) else Color(0xFFBA7517)
    val PendingBg: Color get() = if (dark.value) Color(0xFF3A2C16) else Color(0xFFFAEEDA)
    val Info: Color get() = if (dark.value) Color(0xFF8AB4F8) else Color(0xFF185FA5)
    val InfoBg: Color get() = if (dark.value) Color(0xFF1C2C40) else Color(0xFFE6F1FB)
    val Ink: Color get() = if (dark.value) Color(0xFFECECE6) else Color(0xFF1C1C1A)
    val Ink2: Color get() = if (dark.value) Color(0xFFB7B6B0) else Color(0xFF5F5E5A)
    val Ink3: Color get() = if (dark.value) Color(0xFF7E7D77) else Color(0xFF9A9992)
    val Line: Color get() = if (dark.value) Color(0xFF34352F) else Color(0xFFE6E4DD)
    val Surface: Color get() = if (dark.value) Color(0xFF1E1F19) else Color(0xFFFFFFFF)
    val Page: Color get() = if (dark.value) Color(0xFF14150F) else Color(0xFFF7F6F2)
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF1D9E75),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE1F5EE),
    secondary = Color(0xFFBA7517),
    background = Color(0xFFF7F6F2),
    onBackground = Color(0xFF1C1C1A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1C1A),
    surfaceVariant = Color(0xFFF7F6F2),
    onSurfaceVariant = Color(0xFF5F5E5A),
    error = Color(0xFFA32D2D),
    onError = Color.White,
    outline = Color(0xFFE6E4DD)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5DCAA5),
    onPrimary = Color(0xFF04342C),
    primaryContainer = Color(0xFF16382E),
    secondary = Color(0xFFE5B567),
    background = Color(0xFF14150F),
    onBackground = Color(0xFFECECE6),
    surface = Color(0xFF1E1F19),
    onSurface = Color(0xFFECECE6),
    surfaceVariant = Color(0xFF1E1F19),
    onSurfaceVariant = Color(0xFFB7B6B0),
    error = Color(0xFFF09595),
    onError = Color(0xFF3D2020),
    outline = Color(0xFF34352F)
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
fun QingGuaTheme(darkTheme: Boolean = false, content: @Composable () -> Unit) {
    C.setDark(darkTheme)
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
