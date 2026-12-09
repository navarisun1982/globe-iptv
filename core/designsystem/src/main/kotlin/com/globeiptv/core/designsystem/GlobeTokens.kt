package com.globeiptv.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Canonical design tokens from Stitch "Globe — Cinematic Streaming" (14221362671920030543)
 * and "Dark Cinema Minimalism" Android TV (10218187616205325780).
 * Pure Compose UI/Foundation — safe to consume from both :app-mobile (material3)
 * and :app-tv (tv.material3) without mixing Material toolkits.
 */
object GlobeColors {
    val NearBlack = Color(0xFF0A0A0F)
    val ElectricCyan = Color(0xFF00E5FF)
    val OnPrimary = Color(0xFF001F24)
    val PrimaryContainer = Color(0xFF00363D)
    val OnPrimaryContainer = Color(0xFF9CF0FF)
    val Secondary = Color(0xFF7DB4BE)
    val OnSecondary = Color(0xFF001F24)

    val Surface = Color(0xFF0A0A0F)
    val SurfaceContainerLow = Color(0xFF121218)
    val SurfaceContainer = Color(0xFF16161F)
    val SurfaceContainerHigh = Color(0xFF1F1F2B)

    val OnSurface = Color(0xFFF3EFF7)
    val OnSurfaceVariant = Color(0xFFACAAB1)
    val Outline = Color(0xFF47464C)
    val OutlineVariant = Color(0xFF282834)
    val Scrim = Color(0xFF0A0A0F)
    val Error = Color(0xFFFF5449)
    val OnError = Color(0xFF410002)
}

object GlobeMetrics {
    val TvOverscanPadding = PaddingValues(horizontal = 48.dp, vertical = 27.dp)
    val MobilePagePadding = 16.dp
    val CardCornerRadius = 12.dp
    val ButtonCornerRadius = 8.dp
    val FocusBorderWidth = 2.dp
    const val TvFocusScale = 1.05f
}

/**
 * Locks temporal media controls (seekbar, -10s/+10s skip controls) to LTR
 * even when app chrome mirrors to RTL in Arabic.
 */
@Composable
fun LtrTemporalBox(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(modifier = modifier, content = content)
    }
}
