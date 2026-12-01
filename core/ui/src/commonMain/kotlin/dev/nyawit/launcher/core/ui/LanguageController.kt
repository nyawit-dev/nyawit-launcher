package dev.nyawit.launcher.core.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Pilihan bahasa yang didukung di Nyawit Launcher.
 */
enum class AppLanguage(val code: String, val label: String, val nativeName: String) {
    ID("id", "Bahasa Indonesia", "Bahasa Indonesia"),
    EN("en", "English", "English"),
}

/**
 * Pengontrol bahasa aktif yang dapat dialihkan secara runtime.
 */
class LanguageController(initialLanguage: AppLanguage = AppLanguage.ID) {
    var language by mutableStateOf(initialLanguage)
        private set

    var onLanguageChanged: ((AppLanguage) -> Unit)? = null

    fun set(newLang: AppLanguage) {
        language = newLang
        onLanguageChanged?.invoke(newLang)
    }

    fun toggle() {
        val next = if (language == AppLanguage.ID) AppLanguage.EN else AppLanguage.ID
        set(next)
    }
}

val LocalLanguageController = compositionLocalOf { LanguageController() }
