package dev.jmakovicka.fintozzi.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

// Set of Material typography styles to start with
val Typography = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    )
)

/**
 * Returns a copy of this [TextStyle] with its [TextStyle.fontSize] and [TextStyle.lineHeight]
 * increased by [delta].
 */
fun TextStyle.increaseFontSize(delta: TextUnit = 1.sp): TextStyle {
    require(delta.isSp) { "delta must be specified in sp" }
    return copy(
        fontSize = if (fontSize.isSp) (fontSize.value + delta.value).sp else fontSize,
        lineHeight = if (lineHeight.isSp) (lineHeight.value + delta.value).sp else lineHeight,
    )
}
