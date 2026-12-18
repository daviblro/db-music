package app.musicplayer.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import app.musicplayer.R
import app.musicplayer.data.AppSettings
import app.musicplayer.data.ThemeMode

/** Derives a tone of [seed]'s hue (lightness 0..1, saturation scaled). */
private fun tone(seed: Long, lightness: Float, sat: Float = 1f): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(Color(seed).toArgb(), hsl)
    hsl[1] = (hsl[1] * sat).coerceIn(0f, 1f)
    hsl[2] = lightness
    return Color(ColorUtils.HSLToColor(hsl))
}

fun seedScheme(seed: Long, dark: Boolean, amoled: Boolean): ColorScheme = if (dark) {
    darkColorScheme(
        primary = tone(seed, 0.80f, 0.9f),
        onPrimary = tone(seed, 0.18f),
        primaryContainer = tone(seed, 0.30f, 0.6f),
        onPrimaryContainer = tone(seed, 0.90f),
        secondary = tone(seed, 0.78f, 0.35f),
        onSecondary = tone(seed, 0.18f, 0.3f),
        secondaryContainer = tone(seed, 0.30f, 0.30f),
        onSecondaryContainer = tone(seed, 0.90f, 0.3f),
        tertiary = tone(seed + 0x404000, 0.78f, 0.5f),
        background = if (amoled) Color.Black else tone(seed, 0.07f, 0.15f),
        onBackground = Color(0xFFE2E2E9),
        surface = if (amoled) Color.Black else tone(seed, 0.07f, 0.15f),
        onSurface = Color(0xFFE2E2E9),
        surfaceVariant = tone(seed, 0.25f, 0.15f),
        onSurfaceVariant = Color(0xFFC4C6D0),
        surfaceContainerLowest = if (amoled) Color.Black else tone(seed, 0.05f, 0.15f),
        surfaceContainerLow = if (amoled) Color(0xFF0A0A0A) else tone(seed, 0.09f, 0.15f),
        surfaceContainer = if (amoled) Color(0xFF111111) else tone(seed, 0.11f, 0.15f),
        surfaceContainerHigh = if (amoled) Color(0xFF181818) else tone(seed, 0.14f, 0.15f),
        surfaceContainerHighest = if (amoled) Color(0xFF202020) else tone(seed, 0.18f, 0.15f),
        outline = Color(0xFF8E9099),
        outlineVariant = Color(0xFF44474F),
    )
} else {
    lightColorScheme(
        primary = tone(seed, 0.40f, 0.9f),
        onPrimary = Color.White,
        primaryContainer = tone(seed, 0.90f, 0.8f),
        onPrimaryContainer = tone(seed, 0.12f),
        secondary = tone(seed, 0.40f, 0.3f),
        secondaryContainer = tone(seed, 0.88f, 0.35f),
        onSecondaryContainer = tone(seed, 0.12f, 0.3f),
        background = tone(seed, 0.98f, 0.4f),
        surface = tone(seed, 0.98f, 0.4f),
        surfaceVariant = tone(seed, 0.90f, 0.2f),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = tone(seed, 0.96f, 0.3f),
        surfaceContainer = tone(seed, 0.94f, 0.3f),
        surfaceContainerHigh = tone(seed, 0.92f, 0.3f),
        surfaceContainerHighest = tone(seed, 0.90f, 0.3f),
    )
}

private fun ColorScheme.amoled(): ColorScheme = copy(
    background = Color.Black, surface = Color.Black,
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF111111), surfaceContainerHigh = Color(0xFF181818),
    surfaceContainerHighest = Color(0xFF202020),
)

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, weights: List<Int>) = FontFamily(weights.map { w ->
    Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
})

/** Geometric display face (Google Sans, OFL) used for titles and headlines. */
val SansFamily = variable(R.font.google_sans, listOf(400, 500, 600, 700))

/** Monospaced face for eyebrows, timers and numbers. */
val MonoFamily = variable(R.font.roboto_mono, listOf(400, 500, 600, 700))

private val AppTypography = Typography().let { t ->
    t.copy(
        displayLarge = t.displayLarge.copy(fontFamily = SansFamily),
        displayMedium = t.displayMedium.copy(fontFamily = SansFamily),
        displaySmall = t.displaySmall.copy(fontFamily = SansFamily, fontWeight = FontWeight.Bold),
        headlineLarge = t.headlineLarge.copy(fontFamily = SansFamily, fontWeight = FontWeight.Bold, fontSize = 33.5.sp, lineHeight = 38.5.sp),
        headlineMedium = t.headlineMedium.copy(fontFamily = SansFamily),
        headlineSmall = t.headlineSmall.copy(fontFamily = SansFamily),
        titleLarge = t.titleLarge.copy(fontFamily = SansFamily),
        labelSmall = t.labelSmall.copy(letterSpacing = 1.2.sp),
    )
}

/** Small uppercase spaced section label, e.g. "LOOK & FEEL", "RECENTLY PLAYED". */
val EyebrowStyle = TextStyle(fontFamily = MonoFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)

@Composable
fun AppTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val ctx = LocalContext.current
    val scheme = when {
        settings.materialYou && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(ctx).let { if (settings.amoled) it.amoled() else it } else dynamicLightColorScheme(ctx)
        else -> seedScheme(settings.palette.seed, dark, settings.amoled)
    }
    MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
}
