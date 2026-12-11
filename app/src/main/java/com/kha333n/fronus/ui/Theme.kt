package com.kha333n.fronus.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import com.kha333n.fronus.R

/**
 * "Colour means energy": the chrome is monochrome, colour only marks where energy comes from.
 */
object C {
    val bg = Color(0xFF0C0F13)
    val card = Color(0xFF141920)
    val raised = Color(0xFF1B212A)
    val hairline = Color.White.copy(alpha = 0.06f)
    val hairline2 = Color.White.copy(alpha = 0.08f)
    val text = Color(0xFFF3F1EC)
    val muted = Color(0xFF9AA3AD)
    val soft = Color(0xFFC9CED3)        // body text on tinted cards
    val disabled = Color(0xFF3A434E)
    val radioOff = Color(0xFF4A535E)
    val track = Color(0xFF232A33)       // empty battery cells, bar tracks
    val switchOff = Color(0xFF2A313A)
    val info = Color(0xFF6B7480)        // neutral events, own use + losses

    val sun = Color(0xFFFFC04D)
    val battery = Color(0xFF5EE0A8)
    val grid = Color(0xFF7DA8FF)
    val house = Color(0xFFF3F1EC)
    val alert = Color(0xFFFF7A6B)

    val glass = Color(0xCC141920)       // rgba(20,25,32,.8)
}

private fun geist(weight: Int) = Font(
    R.font.geist, FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Geist variable font, weights 300–700. */
val Geist = FontFamily(geist(300), geist(400), geist(500), geist(600), geist(700))

/** Numbers: tabular figures, slightly tightened. */
val Num = TextStyle(fontFamily = Geist, fontFeatureSettings = "tnum", letterSpacing = (-0.02).em)

@Composable
fun FronusTheme(content: @Composable () -> Unit) {
    val base = Typography()
    val typography = Typography(
        displayLarge = base.displayLarge.copy(fontFamily = Geist),
        displayMedium = base.displayMedium.copy(fontFamily = Geist),
        displaySmall = base.displaySmall.copy(fontFamily = Geist),
        headlineLarge = base.headlineLarge.copy(fontFamily = Geist),
        headlineMedium = base.headlineMedium.copy(fontFamily = Geist),
        headlineSmall = base.headlineSmall.copy(fontFamily = Geist),
        titleLarge = base.titleLarge.copy(fontFamily = Geist),
        titleMedium = base.titleMedium.copy(fontFamily = Geist),
        titleSmall = base.titleSmall.copy(fontFamily = Geist),
        bodyLarge = base.bodyLarge.copy(fontFamily = Geist),
        bodyMedium = base.bodyMedium.copy(fontFamily = Geist),
        bodySmall = base.bodySmall.copy(fontFamily = Geist),
        labelLarge = base.labelLarge.copy(fontFamily = Geist),
        labelMedium = base.labelMedium.copy(fontFamily = Geist),
        labelSmall = base.labelSmall.copy(fontFamily = Geist),
    )
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.text, onPrimary = C.bg,
            secondary = C.text, onSecondary = C.bg,
            background = C.bg, onBackground = C.text,
            surface = C.card, onSurface = C.text,
            surfaceVariant = C.raised, onSurfaceVariant = C.muted,
            surfaceContainer = C.raised, surfaceContainerHigh = C.raised, surfaceContainerHighest = C.raised,
            surfaceContainerLow = C.card, surfaceContainerLowest = C.bg,
            outline = C.radioOff, outlineVariant = C.hairline2,
            error = C.alert, onError = C.bg,
        ),
        typography = typography,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides C.text,
            LocalTextStyle provides TextStyle(fontFamily = Geist, color = C.text),
            content = content,
        )
    }
}
