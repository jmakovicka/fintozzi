package dev.jmakovicka.fintozzi.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = Purple80,
    secondary = PurpleGrey80,
    tertiary = Pink80
)

private val LightColorScheme = lightColorScheme(
    primary = Purple40,
    secondary = PurpleGrey40,
    tertiary = Pink40
)

@Immutable
data class FintozziExtendedColors(
    val positiveAmount: Color,
    val negativeAmount: Color,
    val positiveAmountMuted: Color,
    val negativeAmountMuted: Color,
    val transferAmount: Color,
    val splitIndicator: Color,
    val payeeText: Color,
    val futureDate: Color,
    val statusRestored: Color,
    val statusPending: Color,
    val statusUnreconciled: Color,
    val statusCleared: Color,
    val statusReconciled: Color,
)

private val LightExtendedColors = FintozziExtendedColors(
    positiveAmount = PositiveAmountLight,
    negativeAmount = NegativeAmountLight,
    positiveAmountMuted = PositiveAmountMutedLight,
    negativeAmountMuted = NegativeAmountMutedLight,
    transferAmount = TransferAmountLight,
    splitIndicator = SplitIndicatorLight,
    payeeText = PayeeTextLight,
    futureDate = FutureDateLight,
    statusRestored = StatusRestoredLight,
    statusPending = StatusPendingLight,
    statusUnreconciled = StatusUnreconciledLight,
    statusCleared = StatusClearedLight,
    statusReconciled = StatusReconciledLight,
)

private val DarkExtendedColors = FintozziExtendedColors(
    positiveAmount = PositiveAmountDark,
    negativeAmount = NegativeAmountDark,
    positiveAmountMuted = PositiveAmountMutedDark,
    negativeAmountMuted = NegativeAmountMutedDark,
    transferAmount = TransferAmountDark,
    splitIndicator = SplitIndicatorDark,
    payeeText = PayeeTextDark,
    futureDate = FutureDateDark,
    statusRestored = StatusRestoredDark,
    statusPending = StatusPendingDark,
    statusUnreconciled = StatusUnreconciledDark,
    statusCleared = StatusClearedDark,
    statusReconciled = StatusReconciledDark,
)

val LocalFintozziColors = staticCompositionLocalOf { LightExtendedColors }

@Composable
fun FintozziTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalFintozziColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
