package com.vyrel.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class Palette(val bg: Color, val panel: Color, val raised: Color, val muted: Color, val text: Color)

val DarkPalette = Palette(Color(0xFF000000), Color(0xFF121212), Color(0xFF242424), Color(0xFFB3B3B3), Color.White)
val LightPalette = Palette(Color.White, Color(0xFFF4F4F6), Color(0xFFE8E8EC), Color(0xFF6B6B70), Color.Black)
val LocalPalette = staticCompositionLocalOf { DarkPalette }

object Theme {
    val accent = Color(0xFFE5283B)
    val bg: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.bg
    val panel: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.panel
    val raised: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.raised
    val muted: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.muted
    val text: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.text

    fun stableHash(s: String): Int {
        var h = 5381L
        for (cp in s.codePoints().toArray()) h = (h * 33 + cp) and 0x7FFFFFFFL
        return h.toInt()
    }

    fun seedColor(seed: String, saturation: Float = 0.55f, brightness: Float = 0.62f, shift: Float = 0f): Color {
        val h = (stableHash(seed) % 360) / 360f
        return Color.hsv(((h + shift) % 1f) * 360f, saturation, brightness)
    }
}

@Composable
fun VyrelTheme(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) {
        darkColorScheme(
            primary = Theme.accent, onPrimary = Color.White, background = p.bg, onBackground = p.text,
            surface = p.bg, onSurface = p.text, surfaceVariant = p.raised, onSurfaceVariant = p.muted,
            surfaceContainer = p.panel, surfaceContainerHigh = p.raised, surfaceContainerHighest = p.raised,
            surfaceContainerLow = p.panel, outline = p.muted
        )
    } else {
        lightColorScheme(
            primary = Theme.accent, onPrimary = Color.White, background = p.bg, onBackground = p.text,
            surface = p.bg, onSurface = p.text, surfaceVariant = p.raised, onSurfaceVariant = p.muted,
            surfaceContainer = p.panel, surfaceContainerHigh = p.raised, surfaceContainerHighest = p.raised,
            surfaceContainerLow = p.panel, outline = p.muted
        )
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

@Composable
fun CoverView(seed: String, size: Dp = 48.dp, radius: Dp = 6.dp, icon: ImageVector = Icons.Filled.MusicNote) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(
                Brush.linearGradient(
                    listOf(Theme.seedColor(seed), Theme.seedColor(seed, 0.7f, 0.42f, 0.08f))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(size * 0.45f))
    }
}

@Composable
fun PillButton(
    text: String,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (filled) Theme.accent else Theme.raised)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 13.dp, horizontal = 22.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val c = (if (filled) Color.White else Theme.accent).let { if (enabled) it else it.copy(alpha = 0.45f) }
        if (icon != null) {
            Icon(icon, null, tint = c, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = c, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun BrandMark(size: Dp = 44.dp) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(size).clip(CircleShape).background(Theme.accent), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.GraphicEq, null, tint = Color.White, modifier = Modifier.size(size * 0.55f))
        }
        Spacer(Modifier.width(8.dp))
        Text("Vyrel", fontSize = (size.value * 0.8f).sp, fontWeight = FontWeight.ExtraBold, color = Theme.text)
    }
}
