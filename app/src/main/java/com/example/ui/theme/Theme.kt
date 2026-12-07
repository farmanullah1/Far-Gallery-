package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.R

enum class ThemeMode {
    System, Light, Dark, Amoled, HighContrast;

    fun next(): ThemeMode = when (this) {
        System -> Light
        Light -> Dark
        Dark -> Amoled
        Amoled -> HighContrast
        HighContrast -> System
    }

    fun labelRes(): Int = when (this) {
        System -> R.string.theme_system
        Light -> R.string.theme_light
        Dark -> R.string.theme_dark
        Amoled -> R.string.theme_amoled
        HighContrast -> R.string.theme_high_contrast
    }
}

object FarSpacing {
    val screenPadding: Dp = 16.dp
    val sectionGap: Dp = 12.dp
    val itemGap: Dp = 8.dp
    val tightGap: Dp = 4.dp
    val minTouch: Dp = 48.dp
    val bottomNavHeight: Dp = 56.dp
    val bottomDockClearance: Dp = 96.dp
}

object FarPalette {
    val Slate = Color(0xFF476A94) // calm neutral slate-blue default
    val Blue = Color(0xFF0A84FF)
    val Green = Color(0xFF2FA858)
    val Orange = Color(0xFFE68A00)
    val Purple = Color(0xFF9F5AF2)
    val NeonCyan = Color(0xFF00E5FF)
    val NeonPink = Color(0xFFFF2A85)
    val Pink = NeonPink
    val CameraYellow = Color(0xFFFFD60A)
    val RecordRed = Color(0xFFFF3B30)
    val curated = listOf(Slate, Blue, Green, Orange, Purple, NeonCyan, NeonPink)
}

@Immutable
data class FarSemanticColors(
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val info: Color,
    val cardBorder: Color,
    val elevatedSurface: Color,
)

/** Glass tokens consumed by Modifier.glass(). */
@Immutable
data class GlassTokens(
    val tint: Color,
    val tintStrong: Color,
    val borderTop: Color,
    val borderBottom: Color,
    val fallback: Color,
    val blur: Dp,
    val borderWidth: Dp = 0.75.dp,
    val highContrast: Boolean = false,
)

val LocalGlass = compositionLocalOf { lightGlass() }
val LocalReducedMotion = compositionLocalOf { false }
val LocalReduceTransparency = compositionLocalOf { false }
val LocalIsDark = compositionLocalOf { false }
val LocalHapticsEnabled = compositionLocalOf { true }
val LocalSemanticColors = compositionLocalOf { lightSemanticColors() }

private fun lightSemanticColors(highContrast: Boolean = false) = FarSemanticColors(
    success = if (highContrast) Color(0xFF0B5F23) else Color(0xFF1B873B),
    successContainer = Color(0xFFE6F4EA),
    warning = if (highContrast) Color(0xFF7D3B00) else Color(0xFFA85700),
    warningContainer = Color(0xFFFEF3E0),
    info = if (highContrast) Color(0xFF003FA3) else Color(0xFF0A66C2),
    cardBorder = if (highContrast) Color(0xCC000000) else Color(0x1F1A1C22),
    elevatedSurface = Color(0xFFFFFFFF),
)

private fun darkSemanticColors(amoled: Boolean, highContrast: Boolean = false) = FarSemanticColors(
    success = if (highContrast) Color(0xFF6DFF96) else Color(0xFF34C759),
    successContainer = Color(0xFF132E1C),
    warning = if (highContrast) Color(0xFFFFCE6B) else Color(0xFFFFB340),
    warningContainer = Color(0xFF2D210B),
    info = if (highContrast) Color(0xFF7AD7FF) else Color(0xFF64B5F6),
    cardBorder = when {
        highContrast -> Color(0xE6FFFFFF)
        amoled -> Color(0x3DFFFFFF)
        else -> Color(0x2DFFFFFF)
    },
    elevatedSurface = when {
        highContrast -> Color(0xFF000000)
        amoled -> Color(0xFF0C0D11)
        else -> Color(0xFF171A22)
    },
)

private fun lightGlass(highContrast: Boolean = false) = GlassTokens(
    tint = Color(0xFFFDFCF9).copy(alpha = if (highContrast) 0.99f else 0.78f),
    tintStrong = Color(0xFFFFFFFF).copy(alpha = if (highContrast) 1.0f else 0.92f),
    borderTop = if (highContrast) Color.Black else Color.White.copy(alpha = 0.98f),
    borderBottom = if (highContrast) Color.Black else Color(0xFF1A1C22).copy(alpha = 0.12f),
    fallback = if (highContrast) Color.White else Color(0xFFF7F5F0),
    blur = if (highContrast) 0.dp else 24.dp,
    borderWidth = if (highContrast) 1.5.dp else 0.75.dp,
    highContrast = highContrast,
)

private fun darkGlass(amoled: Boolean = false, highContrast: Boolean = false) = GlassTokens(
    tint = (if (amoled || highContrast) Color(0xFF090A0D) else Color(0xFF171A23)).copy(
        alpha = when {
            highContrast -> 0.98f
            amoled -> 0.85f
            else -> 0.78f
        }
    ),
    tintStrong = (if (amoled || highContrast) Color(0xFF0E1015) else Color(0xFF1E222E)).copy(alpha = if (highContrast) 1.0f else 0.92f),
    borderTop = if (highContrast) Color.White else Color.White.copy(alpha = if (amoled) 0.48f else 0.40f),
    borderBottom = if (highContrast) Color.White else Color.White.copy(alpha = if (amoled) 0.16f else 0.14f),
    fallback = when {
        highContrast -> Color.Black
        amoled -> Color(0xFF0E1015)
        else -> Color(0xFF1A1D26)
    },
    blur = if (highContrast) 0.dp else 24.dp,
    borderWidth = if (highContrast) 1.5.dp else 0.75.dp,
    highContrast = highContrast,
)

private fun legibleOnAccent(accent: Color): Color =
    if (accent.luminance() > 0.45f) Color(0xFF0B0B0F) else Color.White

private fun lightScheme(accent: Color, highContrast: Boolean = false): ColorScheme {
    val primary = if (highContrast && accent.luminance() > 0.25f) Color(0xFF003FA3) else accent
    return lightColorScheme(
        primary = primary,
        onPrimary = legibleOnAccent(primary),
        primaryContainer = primary.copy(alpha = if (highContrast) 0.18f else 0.14f),
        onPrimaryContainer = if (primary.luminance() > 0.45f) Color(0xFF0B0B0F) else primary,
        background = if (highContrast) Color.White else Color(0xFFF7F5F0),
        onBackground = if (highContrast) Color.Black else Color(0xFF111318),
        surface = Color(0xFFFFFFFF),
        onSurface = if (highContrast) Color.Black else Color(0xFF111318),
        surfaceVariant = if (highContrast) Color(0xFFECEEF2) else Color(0xFFEDEAE2),
        onSurfaceVariant = if (highContrast) Color(0xFF1C1C22) else Color(0xFF525660),
        outlineVariant = if (highContrast) Color(0xB3000000) else Color(0x221A1C22),
        error = if (highContrast) Color(0xFFB00020) else Color(0xFFD93025),
        onError = Color.White,
    )
}

private fun darkScheme(accent: Color, amoled: Boolean, highContrast: Boolean = false): ColorScheme {
    val primary = if (highContrast && accent.luminance() < 0.35f) Color(0xFF7AD7FF) else accent
    return darkColorScheme(
        primary = primary,
        onPrimary = legibleOnAccent(primary),
        primaryContainer = primary.copy(alpha = if (highContrast) 0.32f else 0.24f),
        onPrimaryContainer = Color.White,
        background = if (amoled || highContrast) Color.Black else Color(0xFF0A0C10),
        onBackground = Color(0xFFF4F5F7),
        surface = when {
            highContrast -> Color.Black
            amoled -> Color(0xFF0B0B0E)
            else -> Color(0xFF14171F)
        },
        onSurface = Color(0xFFF4F5F7),
        surfaceVariant = when {
            highContrast -> Color(0xFF16161C)
            amoled -> Color(0xFF16161B)
            else -> Color(0xFF1F232E)
        },
        onSurfaceVariant = when {
            highContrast -> Color(0xFFEAEAF0)
            amoled -> Color(0xFFC2C2CA)
            else -> Color(0xFFB3B8C5)
        },
        outlineVariant = when {
            highContrast -> Color(0xCCFFFFFF)
            amoled -> Color(0x3EFFFFFF)
            else -> Color(0x30FFFFFF)
        },
        error = if (highContrast) Color(0xFFFF6E68) else Color(0xFFFF453A),
        onError = Color.Black,
    )
}

internal fun enforceThemeContrast(base: ColorScheme, dark: Boolean, amoled: Boolean): ColorScheme = when {
    !dark -> base.copy(
        onBackground = if (base.onBackground.luminance() > 0.35f) Color(0xFF111318) else base.onBackground,
        onSurface = if (base.onSurface.luminance() > 0.35f) Color(0xFF111318) else base.onSurface,
        onSurfaceVariant = if (base.onSurfaceVariant.luminance() > 0.45f) Color(0xFF525660) else base.onSurfaceVariant,
    )
    amoled -> base.copy(
        background = Color.Black,
        onBackground = Color.White,
        surface = Color(0xFF0B0B0E),
        onSurface = Color.White,
        surfaceVariant = Color(0xFF16161B),
        onSurfaceVariant = Color(0xFFC2C2CA),
        outlineVariant = Color(0x3EFFFFFF),
    )
    else -> base.copy(
        onBackground = if (base.onBackground.luminance() < 0.7f) Color(0xFFF4F5F7) else base.onBackground,
        onSurface = if (base.onSurface.luminance() < 0.7f) Color(0xFFF4F5F7) else base.onSurface,
        onSurfaceVariant = if (base.onSurfaceVariant.luminance() < 0.45f) Color(0xFFB3B8C5) else base.onSurfaceVariant,
        outlineVariant = if (base.outlineVariant.alpha < 0.16f) Color(0x30FFFFFF) else base.outlineVariant,
    )
}

private val DisplayFont = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold),
)
private val BodyFont = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold),
)
val MonoFont = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
)

private val FarTypography = Typography(
    displayLarge = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.6).sp),
    displayMedium = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.4).sp),
    displaySmall = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp),
    headlineLarge = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.25).sp),
    headlineMedium = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 27.sp, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 24.sp),
    titleLarge = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.2.sp),
)

private val FarShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Spring for movement/size, short tween for opacity. */
object FarMotion {
    fun <T> spatial(reduced: Boolean = false): FiniteAnimationSpec<T> =
        if (reduced) tween(80) else spring(dampingRatio = 0.82f, stiffness = 380f)

    fun <T> effects(reduced: Boolean = false): FiniteAnimationSpec<T> =
        tween(if (reduced) 60 else 180, easing = FastOutSlowInEasing)
}

@Composable
fun rememberSystemReducedMotion(): Boolean {
    val ctx = LocalContext.current
    fun readScale(): Boolean = runCatching {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)

    var reduced by remember { mutableStateOf(readScale()) }
    DisposableEffect(ctx) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = readScale()
            }
        }
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        if (uri != null) {
            runCatching { ctx.contentResolver.registerContentObserver(uri, false, observer) }
        }
        onDispose {
            runCatching { ctx.contentResolver.unregisterContentObserver(observer) }
        }
    }
    return reduced
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun FarTheme(
    mode: ThemeMode = ThemeMode.System,
    accent: Color = FarPalette.Slate,
    useDynamicColor: Boolean = false,
    reduceMotion: Boolean = false,
    reduceTransparency: Boolean = false,
    hapticsEnabled: Boolean = true,
    forceDarkSystemBars: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val highContrast = mode == ThemeMode.HighContrast
    val dark = when (mode) {
        ThemeMode.System -> systemDark
        ThemeMode.Light -> false
        ThemeMode.Dark, ThemeMode.Amoled -> true
        ThemeMode.HighContrast -> systemDark
    }
    val amoled = dark && mode == ThemeMode.Amoled
    val ctx = LocalContext.current
    val scheme = remember(highContrast, dark, amoled, accent, useDynamicColor, ctx) {
        val baseScheme: ColorScheme = when {
            highContrast -> if (dark) darkScheme(accent, amoled = true, highContrast = true) else lightScheme(accent, highContrast = true)
            useDynamicColor && Build.VERSION.SDK_INT >= 31 ->
                runCatching {
                    if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
                }.getOrElse {
                    if (dark) darkScheme(accent, amoled) else lightScheme(accent)
                }
            dark -> darkScheme(accent, amoled)
            else -> lightScheme(accent)
        }
        enforceThemeContrast(baseScheme, dark, amoled || (highContrast && dark))
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            ctx.findActivity()?.window?.let { window ->
                runCatching {
                    val lightIcons = !(forceDarkSystemBars ?: dark)
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = lightIcons
                    controller.isAppearanceLightNavigationBars = lightIcons
                }
            }
        }
    }

    val systemReducedMotion = rememberSystemReducedMotion()
    val effectiveReducedMotion = reduceMotion || systemReducedMotion

    val glassTokens = remember(dark, amoled, highContrast) {
        if (dark) darkGlass(amoled, highContrast) else lightGlass(highContrast)
    }
    val semanticColors = remember(dark, amoled, highContrast) {
        if (dark) darkSemanticColors(amoled, highContrast) else lightSemanticColors(highContrast)
    }

    CompositionLocalProvider(
        LocalGlass provides glassTokens,
        LocalReducedMotion provides effectiveReducedMotion,
        LocalReduceTransparency provides (reduceTransparency || highContrast),
        LocalIsDark provides dark,
        LocalHapticsEnabled provides hapticsEnabled,
        LocalSemanticColors provides semanticColors,
        LocalContentColor provides scheme.onBackground,
    ) {
        MaterialTheme(colorScheme = scheme, typography = FarTypography, shapes = FarShapes) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = scheme.background,
                contentColor = scheme.onBackground,
                content = content,
            )
        }
    }
}
