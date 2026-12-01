package dev.nyawit.launcher.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import dev.nyawit.launcher.core.ui.AppLanguage
import java.util.Locale

@Composable
actual fun ProvideAppLocale(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    Locale.setDefault(Locale.forLanguageTag(language.code))
    val baseDensity = LocalDensity.current
    // Memicu rememberResourceEnvironment() memperbarui stringResource() secara langsung
    // tanpa key(language) agar state navigasi dan katalog tidak ter-reset.
    val localeAwareDensity = remember(baseDensity, language) {
        val microOffset = if (language == AppLanguage.EN) 1e-5f else 0f
        Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale + microOffset,
        )
    }
    CompositionLocalProvider(LocalDensity provides localeAwareDensity) {
        content()
    }
}
