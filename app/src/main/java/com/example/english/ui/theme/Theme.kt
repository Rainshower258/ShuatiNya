package com.example.english.ui.theme

import android.app.Activity
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.english.data.preferences.Appearance

private val night = darkColorScheme(
    background = Color(Appearance.NIGHT), onBackground = Color(0xFFE6EBF6),
    surface = Color(0xFF222A39), onSurface = Color(0xFFE6EBF6),
    surfaceContainerLowest = Color(0xFF121722), surfaceContainerLow = Color(0xFF1D2432),
    surfaceContainer = Color(0xFF242D3E), surfaceContainerHigh = Color(0xFF2B3549),
    surfaceContainerHighest = Color(0xFF303B50),
    surfaceVariant = Color(0xFF323D52), onSurfaceVariant = Color(0xFFB2BFD4),
    outline = Color(0xFF8795AC), outlineVariant = Color(0xFF46526A),
    primary = Color(0xFFA6BFFF), onPrimary = Color(0xFF102958),
    primaryContainer = Color(0xFF2C416C), onPrimaryContainer = Color(0xFFDCE7FF),
    secondary = Color(0xFFBBC9EA), onSecondary = Color(0xFF192D4E),
    secondaryContainer = Color(0xFF374665), onSecondaryContainer = Color(0xFFDFE8FF),
    tertiary = Color(0xFF71D9BC), onTertiary = Color(0xFF062F29),
    tertiaryContainer = Color(0xFF173F3D), onTertiaryContainer = Color(0xFFAAF1DC),
    error = Color(0xFFFFA79F), errorContainer = Color(0xFF512D37), onErrorContainer = Color(0xFFFFDAD6)
)

private val day = lightColorScheme(
    background = Color(Appearance.DAY), onBackground = Color(0xFF172537),
    surface = Color(0xFFE7EBF1), onSurface = Color(0xFF172537),
    surfaceContainerLowest = Color(0xFFEDF0F6), surfaceContainerLow = Color(0xFFE5EAF1),
    surfaceContainer = Color(0xFFDEE4EE), surfaceContainerHigh = Color(0xFFDAE1ED),
    surfaceContainerHighest = Color(0xFFE5EAF1),
    surfaceVariant = Color(0xFFC4CFDF), onSurfaceVariant = Color(0xFF46556B),
    outline = Color(0xFF62718A), outlineVariant = Color(0xFFA3B0C4),
    primary = Color(0xFF294F99), onPrimary = Color(0xFFF6F8FF),
    primaryContainer = Color(0xFFBCCFF6), onPrimaryContainer = Color(0xFF123568),
    secondary = Color(0xFF415678), onSecondary = Color(0xFFF2F5FF),
    secondaryContainer = Color(0xFFCAD6EA), onSecondaryContainer = Color(0xFF193653),
    tertiary = Color(0xFF006653), onTertiary = Color(0xFFF2FFFA),
    tertiaryContainer = Color(0xFFB8E3D8), onTertiaryContainer = Color(0xFF004737),
    error = Color(0xFFA12A32), errorContainer = Color(0xFFF5D0D0), onErrorContainer = Color(0xFF721722)
)

@Composable
fun EnglishTheme(
    themeMode: String = Appearance.DEFAULT_MODE,
    fontSize: Float = 16f,
    backgroundColor: Color = Color.Unspecified,
    content: @Composable () -> Unit
) {
    val dark = themeMode != "LIGHT"
    val base = if (dark) night else day
    val colorScheme = if (backgroundColor != Color.Unspecified &&
        (if (dark) backgroundColor.luminance() <= 0.13f else backgroundColor.luminance() >= 0.34f)
    ) base.copy(background = backgroundColor) else base
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        (view.context as? Activity)?.let {
            WindowCompat.getInsetsController(it.window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    // 动态字体大小
    val typography = androidx.compose.material3.Typography(
        displayLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = (fontSize + 41).sp,
            lineHeight = (fontSize + 48).sp,
            letterSpacing = 0.sp
        ),
        displayMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = (fontSize + 29).sp,
            lineHeight = (fontSize + 36).sp,
            letterSpacing = 0.sp
        ),
        displaySmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = (fontSize + 20).sp,
            lineHeight = (fontSize + 28).sp,
            letterSpacing = 0.sp
        ),
        headlineLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = (fontSize + 16).sp,
            lineHeight = (fontSize + 24).sp,
            letterSpacing = 0.sp
        ),
        headlineMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = (fontSize + 12).sp,
            lineHeight = (fontSize + 20).sp,
            letterSpacing = 0.sp
        ),
        headlineSmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = (fontSize + 8).sp,
            lineHeight = (fontSize + 16).sp,
            letterSpacing = 0.sp
        ),
        titleLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = (fontSize + 6).sp,
            lineHeight = (fontSize + 12).sp,
            letterSpacing = 0.sp
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = fontSize.sp,
            lineHeight = (fontSize + 8).sp,
            letterSpacing = 0.15.sp
        ),
        titleSmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = (fontSize - 2).sp,
            lineHeight = (fontSize + 6).sp,
            letterSpacing = 0.1.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = fontSize.sp,
            lineHeight = (fontSize + 8).sp,
            letterSpacing = 0.5.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = (fontSize - 2).sp,
            lineHeight = (fontSize + 6).sp,
            letterSpacing = 0.25.sp
        ),
        bodySmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = (fontSize - 4).sp,
            lineHeight = (fontSize + 4).sp,
            letterSpacing = 0.4.sp
        ),
        labelLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = (fontSize - 2).sp,
            lineHeight = (fontSize + 6).sp,
            letterSpacing = 0.1.sp
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = (fontSize - 4).sp,
            lineHeight = (fontSize + 4).sp,
            letterSpacing = 0.5.sp
        ),
        labelSmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = (fontSize - 5).sp,
            lineHeight = (fontSize + 3).sp,
            letterSpacing = 0.5.sp
        )
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        content = content
    )
}