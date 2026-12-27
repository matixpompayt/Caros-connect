package pl.mati.carosconnect

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/**
 * Własna czcionka aplikacji. Czcionka z motywu telefonu (np. Xiaomi) bywa bez polskich liter:
 * „ś”, „ć”, „ę” wskakiwały wtedy z innej, niżej i cieńsze. Roboto, licencja OFL (assets/font_roboto_OFL.txt).
 */
val AppFont = FontFamily(
    Font(R.font.roboto_400, FontWeight.Normal),
    Font(R.font.roboto_500, FontWeight.Medium),
    Font(R.font.roboto_600, FontWeight.SemiBold),
    Font(R.font.roboto_700, FontWeight.Bold),
)

/** Typografia Material z [AppFont] – okna, przyciski i zwykłe napisy. */
val AppType: Typography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = AppFont), displayMedium = displayMedium.copy(fontFamily = AppFont), displaySmall = displaySmall.copy(fontFamily = AppFont),
        headlineLarge = headlineLarge.copy(fontFamily = AppFont), headlineMedium = headlineMedium.copy(fontFamily = AppFont), headlineSmall = headlineSmall.copy(fontFamily = AppFont),
        titleLarge = titleLarge.copy(fontFamily = AppFont), titleMedium = titleMedium.copy(fontFamily = AppFont), titleSmall = titleSmall.copy(fontFamily = AppFont),
        bodyLarge = bodyLarge.copy(fontFamily = AppFont), bodyMedium = bodyMedium.copy(fontFamily = AppFont), bodySmall = bodySmall.copy(fontFamily = AppFont),
        labelLarge = labelLarge.copy(fontFamily = AppFont), labelMedium = labelMedium.copy(fontFamily = AppFont), labelSmall = labelSmall.copy(fontFamily = AppFont),
    )
}
