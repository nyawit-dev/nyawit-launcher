package dev.nyawit.launcher.core.platform

import androidx.compose.runtime.Composable
import dev.nyawit.launcher.core.ui.AppLanguage

@Composable
expect fun ProvideAppLocale(
    language: AppLanguage,
    content: @Composable () -> Unit,
)
