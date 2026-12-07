package com.example.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalGlass
import com.example.ui.theme.LocalIsDark
import com.example.ui.theme.LocalReduceTransparency

/**
 * Frosted translucent editorial glass backed by specular vertical gradients, hairline borders,
 * and solid-surface fallback when reduce-transparency or high contrast is enabled.
 */
enum class GlassKind { Bar, Chip, Sheet, Overlay }

@Immutable
object FarGlassState

@Composable
fun rememberGlass(): FarGlassState = remember { FarGlassState }

fun Modifier.glassSource(state: FarGlassState): Modifier = this

@Composable
fun Modifier.glass(
    state: FarGlassState,
    shape: Shape,
    kind: GlassKind = GlassKind.Bar,
    forceFallback: Boolean = false,
    elevated: Boolean = true,
): Modifier {
    val g = LocalGlass.current
    val isDark = LocalIsDark.current
    val reduce = LocalReduceTransparency.current || forceFallback
    val border = remember(g.borderTop, g.borderBottom) {
        Brush.verticalGradient(listOf(g.borderTop, g.borderBottom))
    }
    val base = if (elevated && !g.highContrast) {
        val shadowAlpha = if (isDark) 0.30f else 0.10f
        this.shadow(
            elevation = if (kind == GlassKind.Sheet || kind == GlassKind.Overlay) 14.dp else 10.dp,
            shape = shape,
            ambientColor = Color.Black.copy(shadowAlpha),
            spotColor = Color.Black.copy(shadowAlpha),
        )
    } else {
        this
    }

    if (reduce) {
        return base.clip(shape)
            .background(if (g.highContrast) g.fallback else g.fallback.copy(alpha = 0.97f))
            .border(g.borderWidth, border, shape)
    }

    val surfaceBrush = remember(g, kind) {
        when (kind) {
            GlassKind.Sheet, GlassKind.Overlay -> Brush.verticalGradient(
                listOf(g.tintStrong.copy(alpha = 0.96f), g.fallback.copy(alpha = 0.93f))
            )
            GlassKind.Chip -> Brush.verticalGradient(
                listOf(g.tintStrong.copy(alpha = 0.92f), g.tint.copy(alpha = 0.86f))
            )
            GlassKind.Bar -> Brush.verticalGradient(
                listOf(g.tintStrong.copy(alpha = 0.94f), g.tint.copy(alpha = 0.88f))
            )
        }
    }

    return base.clip(shape)
        .background(surfaceBrush)
        .border(g.borderWidth, border, shape)
}

@Composable
fun GlassSurface(
    state: FarGlassState,
    shape: Shape,
    modifier: Modifier = Modifier,
    kind: GlassKind = GlassKind.Bar,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.glass(state, shape, kind), content = content)
}

/** Editorial frosted-glass card used uniformly across Settings, Files, Albums, Tools, and Diagnostics. */
@Composable
fun EditorialGlassCard(
    glass: FarGlassState,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    kind: GlassKind = GlassKind.Chip,
    elevated: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    verticalSpacing: Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .glass(glass, shape, kind, elevated = elevated)
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            content = content,
        )
    }
}

/** Subtle ambient wash behind utility/editorial screens so frosted glass cards show gentle depth; off on AMOLED/HighContrast. */
@Composable
fun Modifier.editorialBackdrop(
    enabled: Boolean = true,
): Modifier {
    if (!enabled) return this
    val g = LocalGlass.current
    val isDark = LocalIsDark.current
    val bg = MaterialTheme.colorScheme.background
    val primary = MaterialTheme.colorScheme.primary
    if (g.highContrast || bg == Color.Black) {
        return this.background(bg)
    }
    val topGlow = primary.copy(alpha = if (isDark) 0.08f else 0.055f)
    val warmEdge = if (isDark) Color(0xFF192234).copy(alpha = 0.35f) else Color(0xFFEBE4D8).copy(alpha = 0.45f)
    val brush = remember(bg, topGlow, warmEdge) {
        Brush.linearGradient(
            colors = listOf(topGlow, bg, warmEdge),
            start = Offset(0f, 0f),
            end = Offset(900f, 1600f),
        )
    }
    return this.background(bg).background(brush)
}

