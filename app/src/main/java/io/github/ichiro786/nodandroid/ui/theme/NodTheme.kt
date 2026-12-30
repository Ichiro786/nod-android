package io.github.ichiro786.nodandroid.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ichiro786.nodandroid.R
import io.github.ichiro786.nodandroid.data.settings.Appearance

private val LightPink = lightColorScheme(
    primary = Color(0xFF8E3B57),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFF91AC),
    onPrimaryContainer = Color(0xFF3B0A1E),
    secondary = Color(0xFF74565F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFD9E2),
    onSecondaryContainer = Color(0xFF3B0A1E),
    tertiary = Color(0xFF006A6F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFA6EEF2),
    onTertiaryContainer = Color(0xFF002022),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    onErrorContainer = Color(0xFF410002),
    errorContainer = Color(0xFFFFDAD6),
    background = Color(0xFFFFF8F8),
    onBackground = Color(0xFF22191C),
    surface = Color(0xFFFFF8F8),
    onSurface = Color(0xFF22191C),
    surfaceVariant = Color(0xFFF3DDE1),
    onSurfaceVariant = Color(0xFF534347),
    outline = Color(0xFF837277),
    outlineVariant = Color(0xFFE4CDD2),
    surfaceDim = Color(0xFFE6D6D9),
    surfaceBright = Color(0xFFFFF8F8),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFF0F2),
    surfaceContainer = Color(0xFFF6EAEC),
    surfaceContainerHigh = Color(0xFFF0E2E5),
    surfaceContainerHighest = Color(0xFFEADADD),
    inverseSurface = Color(0xFF382D31),
    inverseOnSurface = Color(0xFFFCECF0),
    inversePrimary = Color(0xFFFFB1C7),
)

private val DarkPink = darkColorScheme(
    primary = Color(0xFFFFB1C7),
    onPrimary = Color(0xFF56162F),
    primaryContainer = Color(0xFFFF91AC),
    onPrimaryContainer = Color(0xFF3B0A1E),
    secondary = Color(0xFFE2BDC8),
    onSecondary = Color(0xFF422A33),
    secondaryContainer = Color(0xFF5B3F49),
    onSecondaryContainer = Color(0xFFFFD9E2),
    tertiary = Color(0xFF85D4D9),
    onTertiary = Color(0xFF003739),
    tertiaryContainer = Color(0xFF004F53),
    onTertiaryContainer = Color(0xFFA6EEF2),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    onErrorContainer = Color(0xFFFFDAD6),
    errorContainer = Color(0xFF93000A),
    background = Color(0xFF171214),
    onBackground = Color(0xFFEFDFE2),
    surface = Color(0xFF171214),
    onSurface = Color(0xFFEFDFE2),
    surfaceVariant = Color(0xFF534347),
    onSurfaceVariant = Color(0xFFD8C1C6),
    outline = Color(0xFFA08B91),
    outlineVariant = Color(0xFF534347),
    surfaceDim = Color(0xFF171214),
    surfaceBright = Color(0xFF3E3437),
    surfaceContainerLowest = Color(0xFF120D0F),
    surfaceContainerLow = Color(0xFF21191C),
    surfaceContainer = Color(0xFF241C1F),
    surfaceContainerHigh = Color(0xFF302629),
    surfaceContainerHighest = Color(0xFF3B3034),
    inverseSurface = Color(0xFFEFDFE2),
    inverseOnSurface = Color(0xFF382D31),
    inversePrimary = Color(0xFF8E3B57),
)

internal val LocalNodDarkTheme = staticCompositionLocalOf { false }
internal val NodMono = TextStyle(
    fontFeatureSettings = "tnum",
    fontFamily = FontFamily(Font(R.font.geist_mono_variable)),
    fontSize = 13.sp,
    lineHeight = 19.sp,
)
internal val NodSheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NodTheme(appearance: Appearance, dark: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val base = when {
        appearance.dynamicColor && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkPink
        else -> LightPink
    }
    val colors = if (dark && appearance.amoled) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceVariant = Color(0xFF141414),
            surfaceDim = Color.Black,
            surfaceBright = Color(0xFF1C1C1C),
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF101010),
            surfaceContainerHigh = Color(0xFF151515),
            surfaceContainerHighest = Color(0xFF1C1C1C),
        )
    } else {
        base
    }

    CompositionLocalProvider(LocalNodDarkTheme provides dark) {
        MaterialExpressiveTheme(
            colorScheme = colors,
            motionScheme = MotionScheme.expressive(),
            shapes = Shapes(
                extraSmall = RoundedCornerShape(8.dp),
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(16.dp),
                large = RoundedCornerShape(24.dp),
                extraLarge = RoundedCornerShape(28.dp),
            ),
            typography = nodTypography(),
            content = content,
        )
    }
}

private fun nodTypography(): Typography {
    val defaults = Typography()
    // Compose matches the weight declared on each Font, so register each Geist instance.
    val ui = FontFamily(
        listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
            Font(
                R.font.geist_variable,
                weight = weight,
                variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
            )
        },
    )
    val display = FontFamily(Font(R.font.roboto_flex_headline, weight = FontWeight.ExtraBold))
    val headline = FontFamily(Font(R.font.roboto_flex_card_headline, weight = FontWeight.Bold))
    return Typography(
        displayLarge = defaults.displayLarge.copy(fontFamily = display, fontWeight = FontWeight.ExtraBold),
        displayMedium = defaults.displayMedium.copy(fontFamily = display, fontWeight = FontWeight.ExtraBold),
        displaySmall = defaults.displaySmall.copy(fontFamily = display, fontWeight = FontWeight.ExtraBold),
        headlineLarge = defaults.headlineLarge.copy(fontFamily = display, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, lineHeight = 40.sp),
        headlineMedium = defaults.headlineMedium.copy(fontFamily = headline, fontWeight = FontWeight.Bold),
        headlineSmall = defaults.headlineSmall.copy(fontFamily = headline, fontWeight = FontWeight.Bold),
        titleLarge = defaults.titleLarge.copy(fontFamily = ui, fontWeight = FontWeight.SemiBold),
        titleMedium = defaults.titleMedium.copy(letterSpacing = 0.sp, fontFamily = ui, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
        titleSmall = defaults.titleSmall.copy(fontFamily = ui),
        // Geist is drawn for tight setting; Material's Roboto tracking makes it look sparse.
        bodyLarge = defaults.bodyLarge.copy(fontFamily = ui, letterSpacing = 0.sp),
        bodyMedium = defaults.bodyMedium.copy(fontFamily = ui, letterSpacing = 0.sp),
        bodySmall = defaults.bodySmall.copy(fontFamily = ui, letterSpacing = .1.sp),
        labelLarge = defaults.labelLarge.copy(fontFamily = ui),
        labelMedium = defaults.labelMedium.copy(fontFamily = ui, letterSpacing = .1.sp),
        labelSmall = defaults.labelSmall.copy(fontFamily = ui),
    )
}
