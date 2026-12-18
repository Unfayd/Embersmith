package dev.embersmith.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * One warm graphite ramp, tinted toward a night workshop: anodized metal under bench
 * light. Surfaces stay neutral; the ember accent is the only saturated thing in the
 * chrome and it appears in a few places per screen.
 */
internal object Ramp {
    // Dark
    val deepest = Color(0xFF12110F)
    val background = Color(0xFF161513)
    val surface = Color(0xFF1C1A18)
    val raised = Color(0xFF262421)
    val textPrimary = Color(0xFFEFE9DE)
    val textSecondary = Color(0xFFAAA398)
    val textMuted = Color(0xFF8A847A)

    // Light
    val lightBackground = Color(0xFFF7F4EE)
    val lightSurface = Color(0xFFFDFBF7)
    val lightRaised = Color(0xFFEFE9DF)
    val lightDeepest = Color(0xFFECE6DB)
    val lightTextPrimary = Color(0xFF1F1B16)
    val lightTextSecondary = Color(0xFF5E554A)
    val lightTextMuted = Color(0xFF7B7266)

    // Accent: ember, the color of a soldering iron at rest.
    val ember = Color(0xFFE8A33D)
    val emberInkDark = Color(0xFFE8A33D)
    val emberInkLight = Color(0xFF8F530A)
    val onEmber = Color(0xFF1A1712)

    val positiveDark = Color(0xFF4CC38A)
    val positiveLight = Color(0xFF16A34A)
    val negativeDark = Color(0xFFE5484D)
    val negativeLight = Color(0xFFDC2626)

    // Code syntax: quiet, distinguishable on graphite and on paper.
    val keywordDark = Color(0xFFE8A33D)
    val keywordLight = Color(0xFF8F530A)
    val stringDark = Color(0xFF9DC98A)
    val stringLight = Color(0xFF2F7D4F)
    val commentDark = Color(0xFF7F796F)
    val commentLight = Color(0xFF8A8277)
    val numberDark = Color(0xFF8FB4E8)
    val numberLight = Color(0xFF2F5FA8)
    val annotationDark = Color(0xFFD3A4D9)
    val annotationLight = Color(0xFF8B4E9E)
}

@Immutable
data class EmbersmithPalette(
    val isDark: Boolean,
    val deepest: Color,
    val background: Color,
    val surface: Color,
    val raised: Color,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentInk: Color,
    val onAccent: Color,
    val positive: Color,
    val negative: Color,
    val syntaxKeyword: Color,
    val syntaxString: Color,
    val syntaxComment: Color,
    val syntaxNumber: Color,
    val syntaxAnnotation: Color,
)

val DarkPalette = EmbersmithPalette(
    isDark = true,
    deepest = Ramp.deepest,
    background = Ramp.background,
    surface = Ramp.surface,
    raised = Ramp.raised,
    hairline = Ramp.textPrimary.copy(alpha = 0.08f),
    textPrimary = Ramp.textPrimary,
    textSecondary = Ramp.textSecondary,
    textMuted = Ramp.textMuted,
    accent = Ramp.ember,
    accentInk = Ramp.emberInkDark,
    onAccent = Ramp.onEmber,
    positive = Ramp.positiveDark,
    negative = Ramp.negativeDark,
    syntaxKeyword = Ramp.keywordDark,
    syntaxString = Ramp.stringDark,
    syntaxComment = Ramp.commentDark,
    syntaxNumber = Ramp.numberDark,
    syntaxAnnotation = Ramp.annotationDark,
)

val LightPalette = EmbersmithPalette(
    isDark = false,
    deepest = Ramp.lightDeepest,
    background = Ramp.lightBackground,
    surface = Ramp.lightSurface,
    raised = Ramp.lightRaised,
    hairline = Ramp.lightTextPrimary.copy(alpha = 0.10f),
    textPrimary = Ramp.lightTextPrimary,
    textSecondary = Ramp.lightTextSecondary,
    textMuted = Ramp.lightTextMuted,
    accent = Ramp.ember,
    accentInk = Ramp.emberInkLight,
    onAccent = Ramp.onEmber,
    positive = Ramp.positiveLight,
    negative = Ramp.negativeLight,
    syntaxKeyword = Ramp.keywordLight,
    syntaxString = Ramp.stringLight,
    syntaxComment = Ramp.commentLight,
    syntaxNumber = Ramp.numberLight,
    syntaxAnnotation = Ramp.annotationLight,
)

val LocalEmbersmithPalette = staticCompositionLocalOf { DarkPalette }
