package com.ftapps.pathayam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

internal val Emerald10 = Color(0xFF002117)
internal val Emerald20 = Color(0xFF003828)
internal val Emerald30 = Color(0xFF00513B)
internal val Emerald40 = Color(0xFF0E7C61)
internal val Emerald80 = Color(0xFF5FDDB5)
internal val Emerald90 = Color(0xFFB6F5DD)
internal val Emerald95 = Color(0xFFDDFBEE)

internal val Saffron10 = Color(0xFF2B1700)
internal val Saffron20 = Color(0xFF482900)
internal val Saffron30 = Color(0xFF673D00)
internal val Saffron40 = Color(0xFF9E5F00)
internal val Saffron80 = Color(0xFFFFB955)
internal val Saffron90 = Color(0xFFFFDDB0)

internal val Coral10 = Color(0xFF410002)
internal val Coral20 = Color(0xFF68000A)
internal val Coral30 = Color(0xFF8F1D1F)
internal val Coral40 = Color(0xFFC2413A)
internal val Coral80 = Color(0xFFFFB4A9)
internal val Coral90 = Color(0xFFFFDAD5)

internal val Ink6 = Color(0xFF0D1311)
internal val Ink10 = Color(0xFF161D1A)
internal val Ink12 = Color(0xFF1A211E)
internal val Ink17 = Color(0xFF242B28)
internal val Ink22 = Color(0xFF2F3633)
internal val Ink90 = Color(0xFFDDE4E0)
internal val Paper92 = Color(0xFFE4EBE7)
internal val Paper94 = Color(0xFFEAF1ED)
internal val Paper96 = Color(0xFFF0F6F2)
internal val Paper98 = Color(0xFFF7FBF8)
internal val Paper100 = Color(0xFFFFFFFF)
internal val Mist30 = Color(0xFF3F4945)
internal val Mist50 = Color(0xFF6F7975)
internal val Mist80 = Color(0xFFBEC9C3)
internal val Mist90 = Color(0xFFDAE5DF)

internal val ErrorLight = Color(0xFFBA1A1A)
internal val ErrorDark = Color(0xFFFFB4AB)

val ChartViolet = Color(0xFF7C5CFF)
val ChartSaffron = Color(0xFFFFB020)
val ChartCoral = Color(0xFFFF7A59)
val ChartEmerald = Color(0xFF14B886)
val ChartSky = Color(0xFF2E9BFF)
val ChartRose = Color(0xFFE85D9C)
val ChartPalette = listOf(ChartEmerald, ChartSaffron, ChartViolet, ChartCoral, ChartSky, ChartRose)

val BrandGradientStart = Color(0xFF0C7459)
val BrandGradientMiddle = Color(0xFF0B6457)
val BrandGradientEnd = Color(0xFF0B4F4A)
val BrandGradient: Brush = Brush.linearGradient(listOf(BrandGradientStart, BrandGradientMiddle, BrandGradientEnd))

private val ToneOkOnLight = Color(0xFF0B6E58)
private val ToneSoonOnLight = Color(0xFF8F5A00)
private val ToneDueOnLight = Color(0xFFB83A2E)

object ToneTextColors {
    val ok: Color
        @Composable @ReadOnlyComposable get() = if (isLightScheme()) ToneOkOnLight else ChartEmerald
    val soon: Color
        @Composable @ReadOnlyComposable get() = if (isLightScheme()) ToneSoonOnLight else ChartSaffron
    val due: Color
        @Composable @ReadOnlyComposable get() = if (isLightScheme()) ToneDueOnLight else ChartCoral
}

@Composable
@ReadOnlyComposable
fun isLightScheme(): Boolean = MaterialTheme.colorScheme.surface.luminance() > 0.5f
