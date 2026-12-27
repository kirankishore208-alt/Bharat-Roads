package com.kkats.bharatroads.ui

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class SurfaceMode(val label: String) {
    AUTO("Auto (Recommended)"),
    TRANSLUCENT("Clean Translucent (Max Speed)"),
    LIQUID_GLASS("Liquid Glass (Android 12+)")
}

enum class DeviceTier(val label: String) {
    CLEAN_TRANSLUCENT("Clean Translucent (Android 8â€“11 / Low-RAM)"),
    HYBRID_GLASS("Hybrid Translucent + Glass (Android 12+)"),
    FULL_GLASS("Full Adaptive Glass (High-RAM Android 12+)")
}

object DeviceCapability {
    fun detectTier(context: Context): DeviceTier {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return DeviceTier.CLEAN_TRANSLUCENT
        }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am == null || am.isLowRamDevice) return DeviceTier.CLEAN_TRANSLUCENT
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val totalGb = info.totalMem / (1024.0 * 1024.0 * 1024.0)
        return if (totalGb >= 5.5) DeviceTier.FULL_GLASS else DeviceTier.HYBRID_GLASS
    }

    fun isGlassActive(mode: SurfaceMode, tier: DeviceTier): Boolean = when (mode) {
        SurfaceMode.TRANSLUCENT -> false
        SurfaceMode.LIQUID_GLASS -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        SurfaceMode.AUTO -> tier != DeviceTier.CLEAN_TRANSLUCENT
    }
}

@Immutable
data class BharatPalette(
    val isDark: Boolean,
    val bgBase: Color,
    val panelTop: Color,
    val panelBottom: Color,
    val panelSolid: Color,
    val borderTop: Color,
    val borderBottom: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accentBlue: Color,
    val accentGlow: Color,
    val saffron: Color,
    val indiaGreen: Color,
    val chipFill: Color
)

fun bharatPalette(isDark: Boolean, glassActive: Boolean): BharatPalette {
    return if (isDark) {
        val alphaTop = if (glassActive) 0.72f else 0.84f
        val alphaBot = if (glassActive) 0.62f else 0.78f
        BharatPalette(
            isDark = true,
            bgBase = Color(0xFF070C1A),
            panelTop = Color(0xFF15203B).copy(alpha = alphaTop),
            panelBottom = Color(0xFF0C1326).copy(alpha = alphaBot),
            panelSolid = Color(0xFF0F182F),
            borderTop = Color(0xFFFFFFFF).copy(alpha = if (glassActive) 0.34f else 0.24f),
            borderBottom = Color(0xFF7CA7FF).copy(alpha = 0.14f),
            textPrimary = Color(0xFFF6F8FF),
            textSecondary = Color(0xFFD0DCF5),
            textMuted = Color(0xFF8EA2C9),
            accentBlue = Color(0xFF3385FF),
            accentGlow = Color(0xFF60A5FA),
            saffron = Color(0xFFFF9933),
            indiaGreen = Color(0xFF34D399),
            chipFill = Color(0xFFFFFFFF).copy(alpha = 0.08f)
        )
    } else {
        val alphaTop = if (glassActive) 0.84f else 0.92f
        val alphaBot = if (glassActive) 0.78f else 0.88f
        BharatPalette(
            isDark = false,
            bgBase = Color(0xFFEEF3FA),
            panelTop = Color(0xFFFFFFFF).copy(alpha = alphaTop),
            panelBottom = Color(0xFFF3F7FD).copy(alpha = alphaBot),
            panelSolid = Color(0xFFFFFFFF),
            borderTop = Color(0xFFFFFFFF).copy(alpha = 0.96f),
            borderBottom = Color(0xFF1E3A8A).copy(alpha = 0.14f),
            textPrimary = Color(0xFF0E172A),
            textSecondary = Color(0xFF334155),
            textMuted = Color(0xFF64748B),
            accentBlue = Color(0xFF1D64E6),
            accentGlow = Color(0xFF3B82F6),
            saffron = Color(0xFFEA580C),
            indiaGreen = Color(0xFF059669),
            chipFill = Color(0xFF0F172A).copy(alpha = 0.06f)
        )
    }
}

/**
 * Adaptive Translucent / Frosted Panel:
 * Zero heavy live blur behind the moving 60fps map, preserving crisp specular rims
 * so Android 8 through Android 16 all stay silky smooth and cool.
 */
@Composable
fun AdaptiveGlassSurface(
    palette: BharatPalette,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    elevation: Dp = 8.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val bgBrush = Brush.verticalGradient(listOf(palette.panelTop, palette.panelBottom))
    val rimBrush = Brush.verticalGradient(listOf(palette.borderTop, palette.borderBottom))
    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = if (palette.isDark) Color.Black.copy(alpha = 0.55f) else Color(0xFF1E293B).copy(alpha = 0.18f),
                spotColor = if (palette.isDark) Color.Black.copy(alpha = 0.65f) else Color(0xFF1E293B).copy(alpha = 0.22f)
            )
            .clip(shape)
            .background(bgBrush)
            .border(width = 1.dp, brush = rimBrush, shape = shape),
        content = content
    )
}