package com.kkats.bharatroads.ui

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.RadioButtonColors
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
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
    TRANSLUCENT("Clean Solid-Frosted (Max Speed)"),
    LIQUID_GLASS("Adaptive Glass (Android 12+)")
}

enum class DeviceTier(val label: String) {
    CLEAN_TRANSLUCENT("Clean Translucent (Android 8-11 / Low-RAM)"),
    HYBRID_GLASS("Hybrid Translucent + Glass (Android 12+)"),
    FULL_GLASS("Full Adaptive Glass (High-RAM Android 12+)")
}

object DeviceCapability {
    fun detectTier(context: Context): DeviceTier {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return DeviceTier.CLEAN_TRANSLUCENT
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
    val warnAmber: Color,
    val dangerRed: Color,
    val chipFill: Color
)

fun bharatPalette(isDark: Boolean, glassActive: Boolean): BharatPalette {
    return if (isDark) {
        val alphaTop = if (glassActive) 0.88f else 0.96f
        val alphaBot = if (glassActive) 0.82f else 0.94f
        BharatPalette(
            isDark = true,
            bgBase = Color(0xFF070C1A),
            panelTop = Color(0xFF14203B).copy(alpha = alphaTop),
            panelBottom = Color(0xFF0B1326).copy(alpha = alphaBot),
            panelSolid = Color(0xFF0E172D),
            borderTop = Color(0xFFFFFFFF).copy(alpha = if (glassActive) 0.28f else 0.20f),
            borderBottom = Color(0xFF60A5FA).copy(alpha = 0.16f),
            textPrimary = Color(0xFFF6F8FF),
            textSecondary = Color(0xFFD2DEF5),
            textMuted = Color(0xFF8EA3C9),
            accentBlue = Color(0xFF2563EB),
            accentGlow = Color(0xFF60A5FA),
            saffron = Color(0xFFFF9933),
            indiaGreen = Color(0xFF34D399),
            warnAmber = Color(0xFFFBBF24),
            dangerRed = Color(0xFFF87171),
            chipFill = Color(0xFFFFFFFF).copy(alpha = 0.08f)
        )
    } else {
        val alphaTop = if (glassActive) 0.96f else 0.99f
        val alphaBot = if (glassActive) 0.93f else 0.98f
        BharatPalette(
            isDark = false,
            bgBase = Color(0xFFEEF3FA),
            panelTop = Color(0xFFFFFFFF).copy(alpha = alphaTop),
            panelBottom = Color(0xFFF5F8FE).copy(alpha = alphaBot),
            panelSolid = Color(0xFFFFFFFF),
            borderTop = Color(0xFFFFFFFF).copy(alpha = 0.98f),
            borderBottom = Color(0xFF1E3A8A).copy(alpha = 0.16f),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF334155),
            textMuted = Color(0xFF64748B),
            accentBlue = Color(0xFF1D64E6),
            accentGlow = Color(0xFF2563EB),
            saffron = Color(0xFFEA580C),
            indiaGreen = Color(0xFF059669),
            warnAmber = Color(0xFFD97706),
            dangerRed = Color(0xFFDC2626),
            chipFill = Color(0xFF0F172A).copy(alpha = 0.06f)
        )
    }
}

@Composable
fun bharatSwitchColors(palette: BharatPalette): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = palette.accentBlue,
    checkedBorderColor = palette.accentBlue,
    uncheckedThumbColor = if (palette.isDark) Color(0xFFCBD5E1) else Color(0xFF64748B),
    uncheckedTrackColor = palette.chipFill,
    uncheckedBorderColor = palette.textMuted.copy(alpha = 0.45f)
)

@Composable
fun bharatRadioColors(palette: BharatPalette): RadioButtonColors = RadioButtonDefaults.colors(
    selectedColor = palette.accentBlue,
    unselectedColor = palette.textMuted
)

@Composable
fun AdaptiveGlassSurface(
    palette: BharatPalette,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    elevation: Dp = 8.dp,
    solid: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val bgBrush = if (solid) {
        Brush.verticalGradient(listOf(palette.panelSolid, palette.panelSolid))
    } else {
        Brush.verticalGradient(listOf(palette.panelTop, palette.panelBottom))
    }
    val rimBrush = Brush.verticalGradient(listOf(palette.borderTop, palette.borderBottom))
    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = if (palette.isDark) Color.Black.copy(alpha = 0.50f) else Color(0xFF1E293B).copy(alpha = 0.14f),
                spotColor = if (palette.isDark) Color.Black.copy(alpha = 0.60f) else Color(0xFF1E293B).copy(alpha = 0.18f)
            )
            .clip(shape)
            .background(bgBrush)
            .border(width = 1.dp, brush = rimBrush, shape = shape),
        content = content
    )
}