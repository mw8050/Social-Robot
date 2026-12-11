package edu.rit.campus.app.ui

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Ink = Color(0xFF19232D)
val Muted = Color(0xFF536272)
val Orange = Color(0xFFC64B06)
val BrightOrange = Color(0xFFF76902)
val CanvasColor = Color(0xFFF4F6F8)
val Line = Color(0xFFE0E5E9)
val Teal = Color(0xFF116B64)
val Navy = Color(0xFF294B7A)
val Plum = Color(0xFF70507D)

@Composable
fun CampusTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Orange, onPrimary = Color.White, secondary = Teal,
            background = CanvasColor, surface = Color.White, onSurface = Ink, onBackground = Ink,
            onSurfaceVariant = Muted, surfaceVariant = Color(0xFFEAF0F3), outline = Color(0xFF71808D)),
        typography = Typography(
            displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 42.sp, lineHeight = 48.sp, letterSpacing = (-1).sp),
            headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp),
            headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 34.sp),
            titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
            titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 25.sp),
            bodyLarge = TextStyle(fontSize = 18.sp, lineHeight = 27.sp),
            bodyMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
            labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp),
            labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
        ), content = content
    )
}
