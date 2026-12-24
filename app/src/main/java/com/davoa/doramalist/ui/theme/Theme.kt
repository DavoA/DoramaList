package com.davoa.doramalist.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.davoa.doramalist.R

enum class AppTheme(
    val title: String,
    val dark: Boolean,
    val background: Color,
    val surface: Color,
    val raised: Color,
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val text: Color,
    val dim: Color,
) {
    SEOUL(
        "Ночной Сеул", true,
        Color(0xFF12101C), Color(0xFF1D1930), Color(0xFF2A2442),
        Color(0xFFFF7E9D), Color(0xFF3A0A1B), Color(0xFF8FA8FF),
        Color(0xFFF3EFFA), Color(0xFFA79FBD),
    ),
    SAKURA(
        "Сакура", false,
        Color(0xFFFBF1F2), Color(0xFFFFFFFF), Color(0xFFF5E1E4),
        Color(0xFFB83A5E), Color(0xFFFFFFFF), Color(0xFF5E7A5A),
        Color(0xFF2C1A20), Color(0xFF7D636B),
    ),
    JEJU(
        "Вечер на Чеджу", true,
        Color(0xFF10181A), Color(0xFF1A2628), Color(0xFF25363A),
        Color(0xFFF0A35E), Color(0xFF35200A), Color(0xFF7CC4B2),
        Color(0xFFEEF2EE), Color(0xFF97AAA8),
    );

    companion object {
        fun of(name: String) = entries.firstOrNull { it.name == name } ?: SEOUL
    }
}

private val Display = FontFamily(
    Font(R.font.unbounded_medium, FontWeight.Medium),
    Font(R.font.unbounded_bold, FontWeight.Bold),
)

private val AppTypography = Typography().let { base ->
    fun display(size: Int, line: Int, weight: FontWeight = FontWeight.Medium) =
        TextStyle(fontFamily = Display, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)
    base.copy(
        headlineMedium = display(24, 31, FontWeight.Bold),
        headlineSmall = display(20, 27, FontWeight.Bold),
        titleLarge = display(17, 24),
    )
}

@Composable
private fun animated(color: Color): Color =
    animateColorAsState(color, tween(450), label = "theme").value

@Composable
fun DoramaTheme(theme: AppTheme, content: @Composable () -> Unit) {
    val background = animated(theme.background)
    val surface = animated(theme.surface)
    val raised = animated(theme.raised)
    val primary = animated(theme.primary)
    val text = animated(theme.text)
    val dim = animated(theme.dim)

    val base = if (theme.dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        background = background,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = raised,
        onSurfaceVariant = dim,
        surfaceContainerLowest = background,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = raised,
        surfaceContainerHighest = raised,
        primary = primary,
        onPrimary = theme.onPrimary,
        primaryContainer = raised,
        onPrimaryContainer = text,
        secondary = theme.secondary,
        onSecondary = theme.background,
        secondaryContainer = primary,
        onSecondaryContainer = theme.onPrimary,
        outline = dim.copy(alpha = 0.5f),
        outlineVariant = dim.copy(alpha = 0.25f),
    )
    MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
}
