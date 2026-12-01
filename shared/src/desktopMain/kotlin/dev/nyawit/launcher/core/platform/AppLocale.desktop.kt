package dev.nyawit.launcher.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import dev.nyawit.launcher.core.ui.AppLanguage
import java.util.Locale

@Composable
actual fun ProvideAppLocale(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    Locale.setDefault(Locale.forLanguageTag(language.code))
    key(language) {
        content()
    }
}
