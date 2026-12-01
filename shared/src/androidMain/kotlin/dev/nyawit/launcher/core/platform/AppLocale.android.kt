package dev.nyawit.launcher.core.platform

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import dev.nyawit.launcher.core.ui.AppLanguage
import java.util.Locale

@Composable
actual fun ProvideAppLocale(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val locale = remember(language) { Locale.forLanguageTag(language.code) }
    Locale.setDefault(locale)

    val context = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val localizedConfig = remember(baseConfig, locale) {
        Configuration(baseConfig).apply {
            setLocale(locale)
        }
    }
    val localizedContext = remember(context, localizedConfig) {
        context.createConfigurationContext(localizedConfig)
    }

    CompositionLocalProvider(
        LocalConfiguration provides localizedConfig,
        LocalContext provides localizedContext,
    ) {
        key(language) {
            content()
        }
    }
}
