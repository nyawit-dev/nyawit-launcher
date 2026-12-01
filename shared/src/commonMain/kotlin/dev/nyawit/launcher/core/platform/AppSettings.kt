package dev.nyawit.launcher.core.platform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import dev.nyawit.launcher.core.db.CustomAppEntity
import dev.nyawit.launcher.core.db.getNyawitDatabase
import dev.nyawit.launcher.core.ui.AppLanguage
import dev.nyawit.launcher.core.ui.ComicSoundPlayer
import dev.nyawit.launcher.core.ui.LanguageController
import dev.nyawit.launcher.core.ui.ScalePreference
import dev.nyawit.launcher.theme.ThemeController
import dev.nyawit.launcher.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class CatalogSourceMode {
    GITHUB,
    BUNDLED,
}

@Serializable
data class CustomAppData(
    val id: String,
    val name: String,
    val sourceKind: String = "url",
    val downloadUrl: String = "",
    val version: String = "1.0.0",
    val packageName: String = "",
    val category: String = "Aplikasi",
    val description: String = "",
    val platforms: List<String> = listOf("android", "desktop"),
    val releasesUrl: String = "",
    val platformDownloads: Map<String, String> = emptyMap(),
)

@Serializable
data class LauncherSettingsData(
    val themeMode: String = ThemeMode.CYBER_OBSIDIAN.name,
    val language: String = AppLanguage.ID.name,
    val scalePreference: String = ScalePreference.AUTO.name,
    val autoCheckUpdates: Boolean = false,
    val favorites: List<String> = emptyList(),
    val recentlyUsed: List<String> = emptyList(),
    val soundEffectsEnabled: Boolean = true,
    val customCatalogUrl: String = "",
    val minimizeToTray: Boolean = true,
    val startOnBoot: Boolean = false,
    val catalogSourceMode: String = CatalogSourceMode.GITHUB.name,
    val customApps: List<CustomAppData> = emptyList(),
)

expect fun readLauncherSettings(platformContext: Any?): String?

expect fun writeLauncherSettings(content: String, platformContext: Any?)

class SettingsController(
    private val platformContext: Any?,
    val themeController: ThemeController,
    val languageController: LanguageController,
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val dbScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db by lazy { runCatching { getNyawitDatabase(platformContext) }.getOrNull() }

    var scalePreference by mutableStateOf(ScalePreference.AUTO)
        private set

    var autoCheckUpdates by mutableStateOf(false)
        private set

    var favorites by mutableStateOf<Set<String>>(emptySet())
        private set

    var recentlyUsed by mutableStateOf<List<String>>(emptyList())
        private set

    var soundEffectsEnabled by mutableStateOf(true)
        private set

    var customCatalogUrl by mutableStateOf("")
        private set

    var minimizeToTray by mutableStateOf(true)
        private set

    var startOnBoot by mutableStateOf(false)
        private set

    var catalogSourceMode by mutableStateOf(CatalogSourceMode.GITHUB)
        private set

    var customApps by mutableStateOf<List<CustomAppData>>(emptyList())
        private set

    init {
        load()
        loadCustomAppsFromRoom()
        ComicSoundPlayer.enabled = soundEffectsEnabled
        themeController.onModeChanged = { save() }
        languageController.onLanguageChanged = { save() }
    }

    private fun loadCustomAppsFromRoom() {
        dbScope.launch {
            val dao = db?.catalogDao() ?: return@launch
            val fromRoom = runCatching { dao.getCustomApps().map { it.toCustomAppData() } }.getOrDefault(emptyList())
            if (fromRoom.isNotEmpty()) {
                customApps = fromRoom
            } else if (customApps.isNotEmpty()) {
                // Migrasi otomatis aplikasi kustom lama ke Room DB
                runCatching { dao.upsertCustomApps(customApps.map { it.toEntity() }) }
            }
        }
    }

    private fun CustomAppData.toEntity(): CustomAppEntity = CustomAppEntity(
        id = id,
        name = name,
        sourceKind = sourceKind,
        downloadUrl = downloadUrl,
        version = version,
        packageName = packageName,
        category = category,
        description = description,
        platformsCsv = platforms.joinToString(","),
        releasesUrl = releasesUrl,
        platformDownloadsJson = json.encodeToString(platformDownloads),
    )

    private fun CustomAppEntity.toCustomAppData(): CustomAppData = CustomAppData(
        id = id,
        name = name,
        sourceKind = sourceKind,
        downloadUrl = downloadUrl,
        version = version,
        packageName = packageName,
        category = category,
        description = description,
        platforms = platformsCsv.split(',').map { it.trim() }.filter { it.isNotBlank() },
        releasesUrl = releasesUrl,
        platformDownloads = runCatching {
            json.decodeFromString<Map<String, String>>(platformDownloadsJson)
        }.getOrDefault(emptyMap()),
    )

    fun load() {
        val raw = readLauncherSettings(platformContext) ?: return
        try {
            val data = json.decodeFromString<LauncherSettingsData>(raw)
            val savedTheme = ThemeMode.entries.find { it.name.equals(data.themeMode, ignoreCase = true) }
            if (savedTheme != null) {
                themeController.set(savedTheme)
            }
            val savedLang = AppLanguage.entries.find { it.name.equals(data.language, ignoreCase = true) }
            if (savedLang != null) {
                languageController.set(savedLang)
            }
            scalePreference = ScalePreference.fromKey(data.scalePreference)
            autoCheckUpdates = data.autoCheckUpdates
            favorites = data.favorites.toSet()
            recentlyUsed = data.recentlyUsed
            soundEffectsEnabled = data.soundEffectsEnabled
            ComicSoundPlayer.enabled = data.soundEffectsEnabled
            customCatalogUrl = data.customCatalogUrl
            minimizeToTray = data.minimizeToTray
            startOnBoot = data.startOnBoot
            catalogSourceMode = CatalogSourceMode.entries.find {
                it.name.equals(data.catalogSourceMode, ignoreCase = true)
            } ?: CatalogSourceMode.GITHUB
            customApps = data.customApps
        } catch (_: Throwable) {
            // Fallback ke default bila terjadi korupsi file konfigurasi
        }
    }

    fun save() {
        try {
            val data = LauncherSettingsData(
                themeMode = themeController.mode.name,
                language = languageController.language.name,
                scalePreference = scalePreference.name,
                autoCheckUpdates = autoCheckUpdates,
                favorites = favorites.toList(),
                recentlyUsed = recentlyUsed,
                soundEffectsEnabled = soundEffectsEnabled,
                customCatalogUrl = customCatalogUrl,
                minimizeToTray = minimizeToTray,
                startOnBoot = startOnBoot,
                catalogSourceMode = catalogSourceMode.name,
                customApps = customApps,
            )
            writeLauncherSettings(json.encodeToString(data), platformContext)
        } catch (_: Throwable) {}
    }

    fun isFavorite(packageName: String): Boolean = favorites.contains(packageName)

    fun toggleFavorite(packageName: String) {
        favorites = if (favorites.contains(packageName)) {
            favorites - packageName
        } else {
            favorites + packageName
        }
        save()
    }

    fun markUsed(packageName: String) {
        recentlyUsed = (listOf(packageName) + (recentlyUsed - packageName)).take(12)
        save()
    }

    fun setTheme(mode: ThemeMode) {
        themeController.set(mode)
        save()
    }

    fun setLanguage(lang: AppLanguage) {
        languageController.set(lang)
        save()
    }

    fun setScale(pref: ScalePreference) {
        scalePreference = pref
        save()
    }

    fun setAutoCheck(enabled: Boolean) {
        autoCheckUpdates = enabled
        save()
    }

    fun updateSoundEffects(enabled: Boolean) {
        soundEffectsEnabled = enabled
        ComicSoundPlayer.enabled = enabled
        save()
    }

    fun updateCustomCatalog(url: String) {
        customCatalogUrl = url.trim()
        save()
    }

    fun updateMinimizeToTray(enabled: Boolean) {
        minimizeToTray = enabled
        save()
    }

    fun updateStartOnBoot(enabled: Boolean) {
        startOnBoot = enabled
        save()
    }

    fun updateCatalogSourceMode(mode: CatalogSourceMode) {
        catalogSourceMode = mode
        save()
    }

    fun addCustomApp(app: CustomAppData) {
        customApps = (customApps.filterNot { it.id == app.id } + app)
        save()
        dbScope.launch {
            runCatching { db?.catalogDao()?.upsertCustomApp(app.toEntity()) }
        }
    }

    fun removeCustomApp(id: String) {
        customApps = customApps.filterNot { it.id == id }
        save()
        dbScope.launch {
            runCatching { db?.catalogDao()?.deleteCustomApp(id) }
        }
    }

    fun exportSettings(): String = json.encodeToString(
        LauncherSettingsData(
            themeMode = themeController.mode.name,
            language = languageController.language.name,
            scalePreference = scalePreference.name,
            autoCheckUpdates = autoCheckUpdates,
            favorites = favorites.toList(),
            recentlyUsed = recentlyUsed,
            soundEffectsEnabled = soundEffectsEnabled,
            customCatalogUrl = customCatalogUrl,
            minimizeToTray = minimizeToTray,
            startOnBoot = startOnBoot,
            customApps = customApps,
        ),
    )

    fun importSettings(jsonString: String): Boolean {
        return try {
            val data = json.decodeFromString<LauncherSettingsData>(jsonString.trim())
            val savedTheme = ThemeMode.entries.find { it.name.equals(data.themeMode, ignoreCase = true) }
            if (savedTheme != null) {
                themeController.set(savedTheme)
            }
            val savedLang = AppLanguage.entries.find { it.name.equals(data.language, ignoreCase = true) }
            if (savedLang != null) {
                languageController.set(savedLang)
            }
            scalePreference = ScalePreference.fromKey(data.scalePreference)
            autoCheckUpdates = data.autoCheckUpdates
            favorites = data.favorites.toSet()
            recentlyUsed = data.recentlyUsed
            soundEffectsEnabled = data.soundEffectsEnabled
            ComicSoundPlayer.enabled = data.soundEffectsEnabled
            customCatalogUrl = data.customCatalogUrl
            minimizeToTray = data.minimizeToTray
            startOnBoot = data.startOnBoot
            catalogSourceMode = CatalogSourceMode.entries.find {
                it.name.equals(data.catalogSourceMode, ignoreCase = true)
            } ?: CatalogSourceMode.GITHUB
            customApps = data.customApps
            save()
            true
        } catch (_: Throwable) {
            false
        }
    }
}

val LocalSettingsController = staticCompositionLocalOf<SettingsController> {
    error("SettingsController not provided")
}
