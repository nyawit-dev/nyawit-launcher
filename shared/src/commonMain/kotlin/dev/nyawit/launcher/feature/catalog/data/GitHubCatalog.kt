package dev.nyawit.launcher.feature.catalog.data

import dev.nyawit.launcher.BuildConfig
import dev.nyawit.launcher.core.db.CachedAppEntity
import dev.nyawit.launcher.core.db.CatalogCacheMetaEntity
import dev.nyawit.launcher.core.db.getNyawitDatabase
import dev.nyawit.launcher.core.platform.AppPlatform
import dev.nyawit.launcher.core.platform.CustomAppData
import dev.nyawit.launcher.core.platform.currentAppPlatform
import dev.nyawit.launcher.core.platform.platformKey
import dev.nyawit.launcher.core.platform.readCatalogCache
import dev.nyawit.launcher.core.platform.writeCatalogCache
import dev.nyawit.launcher.feature.update.data.ReleaseAsset
import dev.nyawit.launcher.feature.update.data.UpdateRepository

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

private val catalogJson = Json { ignoreUnknownKeys = true }

object CatalogSources {
    const val PRIMARY_USER = BuildConfig.GITHUB_OWNER
    const val CONFIG_URL = BuildConfig.CATALOG_URL
}

/** Informasi pemilik/grup katalog. */
@Serializable
data class OwnerInfo(
    val name: String = "",
    val web: String? = null,
)

/** Entri versi untuk aplikasi eksternal (non-GitHub) atau daftar versi di catalog.json / releasesUrl. */
@Serializable
data class CatalogVersionEntry(
    val version: String = "",
    val tag: String = "",
    val title: String = "",
    val url: String? = null,
    val downloadUrl: String? = null,
    val downloads: Map<String, String> = emptyMap(),
    val fileName: String? = null,
    val changelog: String = "",
    val publishedAt: String = "",
    val assets: List<GithubAsset> = emptyList(),
)

/**
 * Satu entri katalog. Bisa berupa grup (`owner` + `repo`) maupun entri tunggal
 * (`type` + `name`) seperti format lama.
 *
 * type: user | org | repo | app | url
 * - user/org: ambil semua repo publik dari akun/organisasi.
 * - repo: ambil satu repo GitHub.
 * - app / url: entri manual (GitHub atau URL eksternal langsung / releasesUrl / versions).
 */
@Serializable
data class CatalogSource(
    val type: String? = null,
    val name: String? = null,
    val owner: OwnerInfo? = null,
    val repo: List<CatalogSource> = emptyList(),
    /** URL repo atau situs resmi aplikasi; mengganti URL GitHub yang dibuat dari `name`. */
    val url: String? = null,
    /** URL unduhan langsung installer (.apk/.msi/.exe/.dmg/.deb) untuk aplikasi non-GitHub. */
    val downloadUrl: String? = null,
    /** Versi aplikasi untuk entri `downloadUrl` tunggal. */
    val version: String? = null,
    /** URL JSON eksternal yang mengembalikan daftar versi/rilis aplikasi. */
    val releasesUrl: String? = null,
    /** Daftar versi statis untuk aplikasi non-GitHub langsung di catalog.json. */
    val versions: List<CatalogVersionEntry> = emptyList(),
    val label: String? = null,
    val description: String? = null,
    val category: String? = null,
    val platforms: List<String>? = null,
    val packageName: String? = null,
    val accent: String? = null,
    val hidden: Boolean = false,
    val pinned: Boolean = false,
)

@Serializable
data class DeveloperInfo(
    val name: String = "",
    val website: String? = null,
)

/**
 * Sumber distribusi aplikasi pada skema katalog v2 yang seragam.
 *
 * kind:
 * - "github": mengambil rilis otomatis dari repositori GitHub (`repo`).
 * - "url": sumber eksternal di luar GitHub, memakai `releases` (1 atau banyak versi)
 *          atau `releasesUrl` (feed JSON daftar versi).
 */
@Serializable
data class AppSourceConfig(
    val kind: String = "github",
    val repo: String? = null,
    val url: String? = null,
    val version: String? = null,
    val releasesUrl: String? = null,
    val releases: List<CatalogVersionEntry> = emptyList(),
)

@Serializable
data class CatalogAppEntry(
    val id: String,
    val name: String,
    val description: String = "",
    val category: String = "Aplikasi",
    val platforms: List<String> = listOf("android"),
    val accent: String? = null,
    val pinned: Boolean = false,
    val hidden: Boolean = false,
    val developer: DeveloperInfo? = null,
    val source: AppSourceConfig,
)

@Serializable
data class GithubDiscoveryEntry(
    val type: String = "org",
    val target: String,
    val exclude: List<String> = emptyList(),
)

@Serializable
data class CatalogConfig(
    val schemaVersion: Int = 2,
    val apps: List<CatalogAppEntry> = emptyList(),
    val autoDiscoverGithub: List<GithubDiscoveryEntry> = emptyList(),
    // Format lama tetap dipertahankan untuk kompatibilitas mundur
    val sources: List<CatalogSource> = emptyList(),
    /** Daftar `owner/repo` yang disembunyikan dari hasil deteksi user/org. */
    val exclude: List<String> = emptyList(),
)

/** Entri yang sudah dinormalisasi dari format grup maupun format lama. */
private data class ResolvedSource(
    val type: String,
    val name: String,
    val ownerName: String?,
    val ownerWeb: String?,
    val url: String?,
    val downloadUrl: String?,
    val version: String?,
    val releasesUrl: String?,
    val versions: List<CatalogVersionEntry>,
    val label: String?,
    val description: String?,
    val category: String?,
    val platforms: List<String>?,
    val packageName: String?,
    val accent: String?,
    val hidden: Boolean,
    val pinned: Boolean,
) {
    val hasDetail: Boolean
        get() = type.equals("app", ignoreCase = true) ||
            type.equals("url", ignoreCase = true) ||
            downloadUrl != null || releasesUrl != null || versions.isNotEmpty() ||
            label != null || description != null || category != null ||
            platforms != null || packageName != null || accent != null || pinned
}

private fun resolveSources(entries: List<CatalogSource>): List<ResolvedSource> {
    val result = mutableListOf<ResolvedSource>()
    for (entry in entries) {
        if (entry.repo.isNotEmpty()) {
            val groupOwner = entry.owner?.name?.takeIf { it.isNotBlank() }
            val groupWeb = entry.owner?.web
            for (repo in entry.repo) {
                val type = repo.type ?: "app"
                val rawName = repo.name ?: continue
                val name = if (type.lowercase() in setOf("user", "org") || "/" in rawName) {
                    rawName
                } else {
                    "${groupOwner ?: CatalogSources.PRIMARY_USER}/$rawName"
                }
                result += ResolvedSource(
                    type = type,
                    name = name,
                    ownerName = groupOwner,
                    ownerWeb = groupWeb,
                    url = repo.url,
                    downloadUrl = repo.downloadUrl,
                    version = repo.version,
                    releasesUrl = repo.releasesUrl,
                    versions = repo.versions,
                    label = repo.label,
                    description = repo.description,
                    category = repo.category,
                    platforms = repo.platforms,
                    packageName = repo.packageName,
                    accent = repo.accent,
                    hidden = repo.hidden,
                    pinned = repo.pinned,
                )
            }
        } else if (entry.type != null && entry.name != null) {
            result += ResolvedSource(
                type = entry.type,
                name = entry.name,
                ownerName = entry.owner?.name?.takeIf { it.isNotBlank() },
                ownerWeb = entry.owner?.web,
                url = entry.url,
                downloadUrl = entry.downloadUrl,
                version = entry.version,
                releasesUrl = entry.releasesUrl,
                versions = entry.versions,
                label = entry.label,
                description = entry.description,
                category = entry.category,
                platforms = entry.platforms,
                packageName = entry.packageName,
                accent = entry.accent,
                hidden = entry.hidden,
                pinned = entry.pinned,
            )
        }
    }
    return result
}

private val ACCENTS = listOf(
    0xFF3DDC97.toInt(), 0xFF5AA9E6.toInt(), 0xFFFFB454.toInt(),
    0xFFF2789F.toInt(), 0xFF9B8CFF.toInt(), 0xFF54C5EB.toInt(),
)

private val NON_APP_MARKERS = listOf(
    "assets", "asset", "docs", "doc", "website", "web", "portfolio", "blog",
    "config", "template", "starter", "dotfiles", "scripts", "library", "sdk",
    "backend", "server", "infra", "workflow", "readme", "gallery", "theme",
)

private val WEB_LANGUAGES = setOf("HTML", "CSS", "JavaScript", "TypeScript", "Vue", "Svelte", "Astro", "PHP")
private val APP_LANGUAGES = setOf("Kotlin", "Java", "Dart", "Swift", "Rust", "C++", "C#", "Objective-C")
private val APP_TOPICS = setOf("app", "android", "game", "launcher", "music", "desktop", "mobile", "android-tv")

@Serializable
data class GithubRepo(
    val name: String,
    @SerialName("full_name") val fullName: String,
    val description: String? = null,
    @SerialName("html_url") val htmlUrl: String,
    val language: String? = null,
    val topics: List<String> = emptyList(),
    val fork: Boolean = false,
    val archived: Boolean = false,
)

@Serializable
data class GithubAsset(val name: String, @SerialName("browser_download_url") val downloadUrl: String)

@Serializable
data class GithubRelease(
    @SerialName("tag_name") val tag: String = "",
    val name: String? = null,
    val body: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    val assets: List<GithubAsset> = emptyList(),
)

@Serializable
data class ReleaseDetails(
    val tag: String,
    val title: String,
    val changelog: String,
    val publishedAt: String = "",
)

data class AppVersionOption(
    val version: String,
    val title: String,
    val changelog: String = "",
    val publishedAt: String = "",
    val downloadUrl: String,
    val fileName: String,
    val isLatest: Boolean = false,
)

data class CatalogApp(
    val fullName: String,
    val name: String,
    val description: String,
    val repoUrl: String,
    val releaseUrl: String,
    val category: String,
    val packageName: String,
    val platforms: List<AppPlatform>,
    val accent: Int,
    val pinned: Boolean = false,
    val ownerWeb: String? = null,
    val directDownloadUrl: String? = null,
    val directVersion: String? = null,
    val releasesUrl: String? = null,
    val versions: List<CatalogVersionEntry> = emptyList(),
    val isExternalSource: Boolean = false,
    val isUserCustom: Boolean = false,
    val customAppId: String? = null,
)

private fun pickPlatformDownloadUrl(
    downloads: Map<String, String>,
    fallbackUrl: String?,
): String? {
    val platform = currentAppPlatform()
    val osKey = platformKey()

    if (downloads.isNotEmpty()) {
        val normalized = downloads.entries.associate { (k, v) -> k.trim().lowercase() to v.trim() }
        val keys = when (platform) {
            AppPlatform.TV -> listOf("tv", "android-tv", "android")
            AppPlatform.ANDROID -> listOf("android")
            AppPlatform.DESKTOP -> listOf(osKey, "desktop")
        }
        return keys.firstNotNullOfOrNull { key -> normalized[key]?.takeIf { it.isNotBlank() } }
    }

    val raw = fallbackUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val ext = raw.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()
    val compatible = when {
        ext.isBlank() -> true
        platform == AppPlatform.ANDROID || platform == AppPlatform.TV -> ext == "apk"
        osKey == "windows" -> ext in setOf("msi", "exe")
        osKey == "mac" -> ext in setOf("dmg", "pkg")
        osKey == "linux" -> ext in setOf("deb", "rpm")
        else -> true
    }
    return if (compatible) raw else null
}

private fun CatalogApp.toEntity(sortOrder: Int): CachedAppEntity = CachedAppEntity(
    fullName = fullName,
    name = name,
    description = description,
    repoUrl = repoUrl,
    releaseUrl = releaseUrl,
    category = category,
    packageName = packageName,
    platformsCsv = platforms.joinToString(",") { it.name },
    accent = accent,
    pinned = pinned,
    ownerWeb = ownerWeb,
    directDownloadUrl = directDownloadUrl,
    directVersion = directVersion,
    releasesUrl = releasesUrl,
    versionsJson = catalogJson.encodeToString(versions),
    isExternalSource = isExternalSource,
    sortOrder = sortOrder,
)

private fun CachedAppEntity.toCatalogApp(): CatalogApp {
    val parsedPlatforms = platformsCsv.split(',')
        .mapNotNull { token -> AppPlatform.entries.find { it.name == token } }
        .ifEmpty { listOf(AppPlatform.ANDROID) }
    val parsedVersions = runCatching {
        catalogJson.decodeFromString<List<CatalogVersionEntry>>(versionsJson)
    }.getOrDefault(emptyList())
    return CatalogApp(
        fullName = fullName,
        name = name,
        description = description,
        repoUrl = repoUrl,
        releaseUrl = releaseUrl,
        category = category,
        packageName = packageName,
        platforms = parsedPlatforms,
        accent = accent,
        pinned = pinned,
        ownerWeb = ownerWeb,
        directDownloadUrl = directDownloadUrl,
        directVersion = directVersion,
        releasesUrl = releasesUrl,
        versions = parsedVersions,
        isExternalSource = isExternalSource,
    )
}

fun inferFileNameFromUrl(url: String, fallbackAppName: String, version: String): String {
    val cleanPath = url.substringBefore('?').substringBefore('#')
    val lastSegment = cleanPath.substringAfterLast('/', "")
    if (lastSegment.isNotBlank() && '.' in lastSegment) {
        return lastSegment
    }
    val safeName = fallbackAppName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "app" }
    val ext = when (platformKey()) {
        "windows" -> "exe"
        "mac" -> "dmg"
        "linux" -> "deb"
        else -> "apk"
    }
    val cleanVer = version.removePrefix("v").ifBlank { "1.0.0" }
    return "$safeName-$cleanVer.$ext"
}

/** Mengubah entri aplikasi kustom milik pengguna menjadi [CatalogApp]. */
fun customAppToCatalogApp(custom: CustomAppData): CatalogApp {
    val trimmedUrl = custom.downloadUrl.trim()
    val cleanPlatformDownloads = custom.platformDownloads
        .mapNotNull { (k, v) -> v.trim().takeIf { it.isNotBlank() }?.let { k.trim().lowercase() to it } }
        .toMap()
    val forceGithub = custom.sourceKind.equals("github", ignoreCase = true)
    val githubSlug = if (forceGithub || cleanPlatformDownloads.isEmpty()) extractGithubRepoSlug(trimmedUrl) else null
    val isExternal = githubSlug == null
    val fullName = githubSlug ?: "custom/${custom.id}"
    val pkg = custom.packageName.trim().ifBlank {
        "dev.nyawit.custom." + custom.name.lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "app" }
    }
    val parsedPlatforms = custom.platforms.mapNotNull {
        when (it.trim().lowercase()) {
            "android" -> AppPlatform.ANDROID
            "tv" -> AppPlatform.TV
            "desktop" -> AppPlatform.DESKTOP
            else -> null
        }
    }.ifEmpty { listOf(AppPlatform.ANDROID, AppPlatform.DESKTOP) }

    val primaryFallbackUrl = trimmedUrl.ifBlank { cleanPlatformDownloads.values.firstOrNull().orEmpty() }
    val repoUrl = if (githubSlug != null) "https://github.com/$githubSlug" else primaryFallbackUrl
    val ver = custom.version.trim().ifBlank { "1.0.0" }
    val customVersions = if (isExternal && cleanPlatformDownloads.isNotEmpty() && custom.releasesUrl.isBlank()) {
        listOf(
            CatalogVersionEntry(
                version = ver,
                url = trimmedUrl.takeIf { it.isNotBlank() },
                downloads = cleanPlatformDownloads,
            ),
        )
    } else {
        emptyList()
    }

    return CatalogApp(
        fullName = fullName,
        name = custom.name.trim(),
        description = custom.description.trim().ifBlank {
            if (isExternal) {
                val host = primaryFallbackUrl.substringAfter("://").substringBefore('/').ifBlank { "eksternal" }
                "Aplikasi eksternal ($host)"
            } else {
                "Repositori GitHub ($githubSlug)"
            }
        },
        repoUrl = repoUrl,
        releaseUrl = if (githubSlug != null) "$repoUrl/releases" else primaryFallbackUrl,
        category = custom.category.trim().ifBlank { "Aplikasi" },
        packageName = pkg,
        platforms = parsedPlatforms,
        accent = ACCENTS[kotlin.math.abs(custom.id.hashCode()) % ACCENTS.size],
        directDownloadUrl = if (isExternal && custom.releasesUrl.isBlank() && customVersions.isEmpty()) primaryFallbackUrl.takeIf { it.isNotBlank() } else null,
        directVersion = ver,
        releasesUrl = custom.releasesUrl.trim().takeIf { it.isNotBlank() },
        versions = customVersions,
        isExternalSource = isExternal,
        isUserCustom = true,
        customAppId = custom.id,
    )
}

private fun extractGithubRepoSlug(input: String): String? {
    val trimmed = input.trim().removeSuffix("/")
    val slugPattern = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    if (slugPattern.matches(trimmed)) return trimmed
    val urlPattern = Regex("^https?://(?:www\\.)?github\\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)(?:/releases.*)?$", RegexOption.IGNORE_CASE)
    return urlPattern.find(trimmed)?.groupValues?.get(1)
}

private fun parseAccent(value: String?): Int? {
    val raw = value?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val hex = raw.removePrefix("#").removePrefix("0x").removePrefix("0X")
    val color = hex.toLongOrNull(16) ?: return null
    return if (hex.length == 6) (0xFF000000L or color).toInt() else color.toInt()
}

private fun parsePlatforms(values: List<String>?): List<AppPlatform>? {
    if (values.isNullOrEmpty()) return null
    val parsed = values.mapNotNull { value ->
        when (value.trim().lowercase()) {
            "android" -> AppPlatform.ANDROID
            "tv", "android-tv", "androidtv" -> AppPlatform.TV
            "desktop", "jvm", "jvm-desktop" -> AppPlatform.DESKTOP
            else -> null
        }
    }.distinct()
    return parsed.takeIf { it.isNotEmpty() }
}

private fun displayName(fullName: String): String =
    fullName.substringAfter('/').replace('-', ' ').replaceFirstChar { it.uppercase() }

private fun categoryOf(name: String, description: String): String {
    val text = "$name ${description}".lowercase()
    return when {
        "launcher" in text -> "Launcher"
        listOf("game", "tetris", "snake", "arcade", "2048").any { it in text } -> "Game"
        "music" in text || "player" in text -> "Musik"
        else -> "Aplikasi"
    }
}

private fun platformsOf(fullName: String, description: String): List<AppPlatform> {
    val name = fullName.lowercase()
    val text = "$name ${description.lowercase()}"
    return when {
        "launcher" in name -> listOf(AppPlatform.ANDROID, AppPlatform.TV, AppPlatform.DESKTOP)
        "music" in name -> listOf(AppPlatform.ANDROID, AppPlatform.TV)
        "tv" in text || "leanback" in text -> listOf(AppPlatform.ANDROID, AppPlatform.TV)
        "desktop" in text || "jvm" in text || "compose multiplatform" in text -> listOf(AppPlatform.DESKTOP)
        else -> listOf(AppPlatform.ANDROID)
    }
}

private val PACKAGE_OVERRIDES = mapOf(
    BuildConfig.GITHUB_REPO_FULL to BuildConfig.APP_ID,
    "nyawit-dev/nyawit-music" to "dev.nyawit.music",
    "nyawit-dev/garis_game" to "ngga.ring.garisgame",
    "nyawit-dev/garis-arcade" to "dev.nyawit.arcade",
)

private fun packageNameOf(fullName: String): String =
    PACKAGE_OVERRIDES[fullName] ?: "dev.nyawit." +
        fullName.substringAfter('/').lowercase().replace(Regex("[^a-z0-9]"), "")

private fun isAppRepo(repo: GithubRepo): Boolean {
    val text = "${repo.name} ${repo.description.orEmpty()}".lowercase()
    val tokens = text.split(Regex("[^a-z0-9]+")).toSet()
    if (NON_APP_MARKERS.any { it in tokens }) return false
    if (repo.language in WEB_LANGUAGES) return false
    if (repo.language in APP_LANGUAGES) return true
    return repo.topics.any { it.lowercase() in APP_TOPICS }
}

private fun buildApp(
    fullName: String,
    label: String? = null,
    description: String? = null,
    category: String? = null,
    platforms: List<String>? = null,
    packageName: String? = null,
    accent: String? = null,
    pinned: Boolean = false,
    ownerWeb: String? = null,
    fallbackDescription: String = "Aplikasi $fullName",
    repoUrl: String = "https://github.com/$fullName",
    seed: String = fullName,
    directDownloadUrl: String? = null,
    directVersion: String? = null,
    releasesUrl: String? = null,
    versions: List<CatalogVersionEntry> = emptyList(),
    isExternalSource: Boolean = false,
): CatalogApp {
    val name = label?.takeIf { it.isNotBlank() } ?: displayName(fullName)
    val desc = description?.takeIf { it.isNotBlank() } ?: fallbackDescription
    return CatalogApp(
        fullName = fullName,
        name = name,
        description = desc,
        repoUrl = repoUrl,
        releaseUrl = if (isExternalSource) repoUrl else "$repoUrl/releases/latest",
        category = category?.takeIf { it.isNotBlank() } ?: categoryOf(name, desc),
        packageName = packageName?.takeIf { it.isNotBlank() } ?: packageNameOf(fullName),
        platforms = parsePlatforms(platforms) ?: platformsOf(fullName, desc),
        accent = parseAccent(accent) ?: ACCENTS[kotlin.math.abs(seed.hashCode()) % ACCENTS.size],
        pinned = pinned,
        ownerWeb = ownerWeb?.takeIf { it.isNotBlank() },
        directDownloadUrl = directDownloadUrl?.takeIf { it.isNotBlank() },
        directVersion = directVersion?.takeIf { it.isNotBlank() },
        releasesUrl = releasesUrl?.takeIf { it.isNotBlank() },
        versions = versions,
        isExternalSource = isExternalSource,
    )
}


class GitHubCatalog(
    private val localCatalogJson: String? = null,
    /** Katalog bawaan yang dipakai bila GitHub dan cache tidak tersedia atau mode BUILD dipilih. */
    private val bundledCatalog: suspend () -> String? = { null },
    private val customCatalogUrlProvider: () -> String? = { null },
    private val useBundledOnlyProvider: () -> Boolean = { false },
    private val platformContext: Any? = null,
    private val client: HttpClient = HttpClient {
        install(ContentNegotiation) { json(catalogJson) }
    },
) {
    private suspend fun reposFrom(source: ResolvedSource): List<GithubRepo> = try {
        when (source.type.lowercase()) {
            "user" -> client.get("https://api.github.com/users/${source.name}/repos?per_page=100&type=public&sort=updated").body()
            "org" -> client.get("https://api.github.com/orgs/${source.name}/repos?per_page=100&type=public&sort=updated").body()
            "repo" -> listOf(client.get("https://api.github.com/repos/${source.name}").body<GithubRepo>())
            else -> emptyList()
        }
    } catch (_: Throwable) { emptyList() }

    private val db by lazy { runCatching { getNyawitDatabase(platformContext) }.getOrNull() }

    /**
     * Memuat katalog secara instan dari Room DB (`cached_apps`), cache file, atau katalog bawaan build.
     */
    suspend fun loadLocalApps(): List<CatalogApp> {
        if (useBundledOnlyProvider()) {
            val bundled = bundledCatalog()?.takeIf { it.isNotBlank() } ?: localCatalogJson
            return parseApps(bundled)
        }

        val roomApps = runCatching {
            db?.catalogDao()?.getCachedApps()?.map { it.toCatalogApp() }
        }.getOrNull().orEmpty()
        if (roomApps.isNotEmpty()) {
            return roomApps
        }

        val configJson = runCatching { db?.catalogDao()?.getCatalogMeta()?.rawJson }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: readCatalogCache(platformContext)
            ?: localCatalogJson
            ?: bundledCatalog()?.takeIf { it.isNotBlank() }
        val parsed = parseApps(configJson)
        if (parsed.isNotEmpty()) {
            runCatching {
                db?.catalogDao()?.replaceCachedApps(parsed.mapIndexed { idx, app -> app.toEntity(idx) })
            }
        }
        return parsed
    }

    /**
     * Mengambil katalog terbaru dari GitHub/Custom URL, menyimpannya ke Room DB & cache lokal,
     * dan mengembalikan daftar terbaru. Mengembalikan null jika mode bundled aktif atau saat offline.
     */
    suspend fun refreshRemoteApps(): List<CatalogApp>? {
        if (useBundledOnlyProvider()) return null
        val targetUrl = customCatalogUrlProvider()?.takeIf { it.isNotBlank() } ?: CatalogSources.CONFIG_URL
        val remoteJson = try {
            withTimeoutOrNull(6_000) {
                client.get(targetUrl).body<String>().takeIf { it.isNotBlank() }
            }
        } catch (_: Throwable) {
            null
        } ?: return null

        val parsed = parseApps(remoteJson)
        writeCatalogCache(remoteJson, platformContext)
        runCatching {
            val dao = db?.catalogDao() ?: return@runCatching
            dao.upsertCatalogMeta(
                CatalogCacheMetaEntity(
                    id = "default",
                    sourceUrl = targetUrl,
                    rawJson = remoteJson,
                    updatedAtMillis = 0L,
                ),
            )
            dao.replaceCachedApps(parsed.mapIndexed { idx, app -> app.toEntity(idx) })
        }
        return parsed
    }

    suspend fun loadApps(): List<CatalogApp> = refreshRemoteApps() ?: loadLocalApps()

    private suspend fun parseApps(configJson: String?): List<CatalogApp> {
        val config = configJson?.let {
            runCatching { catalogJson.decodeFromString<CatalogConfig>(it) }.getOrNull()
        } ?: CatalogConfig()

        // --- Skema v2: `apps` + `autoDiscoverGithub` ---
        val v2Apps = config.apps
            .filterNot { it.hidden }
            .map { entry ->
                val kind = entry.source.kind.trim().lowercase()
                val isGithub = kind == "github" && !entry.source.repo.isNullOrBlank()
                val fullName = if (isGithub) {
                    entry.source.repo.orEmpty().trim()
                } else {
                    val devSlug = entry.developer?.name?.trim()?.lowercase()?.replace(Regex("[^a-z0-9]+"), "-")?.trim('-').orEmpty()
                    val ownerPrefix = devSlug.ifBlank { "external" }
                    "$ownerPrefix/${entry.id}"
                }
                val repoUrl = when {
                    !entry.source.url.isNullOrBlank() -> entry.source.url.trim()
                    isGithub -> "https://github.com/$fullName"
                    else -> entry.developer?.website?.takeIf { it.isNotBlank() } ?: entry.source.releasesUrl.orEmpty()
                }
                val isDirectFallback = !isGithub && entry.source.releases.isEmpty() && !entry.source.url.isNullOrBlank()
                buildApp(
                    fullName = fullName,
                    label = entry.name,
                    description = entry.description,
                    category = entry.category,
                    platforms = entry.platforms,
                    packageName = entry.id,
                    accent = entry.accent,
                    pinned = entry.pinned,
                    ownerWeb = entry.developer?.website,
                    repoUrl = repoUrl,
                    seed = entry.id,
                    directDownloadUrl = if (isDirectFallback) entry.source.url else null,
                    directVersion = entry.source.version,
                    releasesUrl = if (!isGithub) entry.source.releasesUrl else null,
                    versions = if (!isGithub) entry.source.releases else emptyList(),
                    isExternalSource = !isGithub,
                )
            }

        val v2Exclude = config.autoDiscoverGithub.flatMap { it.exclude }.map { it.lowercase() }.toSet()
        val v2Discovered = config.autoDiscoverGithub
            .fold(emptyList<GithubRepo>()) { acc, disc ->
                acc + reposFrom(
                    ResolvedSource(
                        type = disc.type,
                        name = disc.target,
                        ownerName = disc.target,
                        ownerWeb = null,
                        url = null,
                        downloadUrl = null,
                        version = null,
                        releasesUrl = null,
                        versions = emptyList(),
                        label = null,
                        description = null,
                        category = null,
                        platforms = null,
                        packageName = null,
                        accent = null,
                        hidden = false,
                        pinned = false,
                    ),
                )
            }
            .filter { !it.archived && isAppRepo(it) && it.fullName.lowercase() !in v2Exclude }
            .map { repo ->
                buildApp(
                    fullName = repo.fullName,
                    description = repo.description,
                    fallbackDescription = "Aplikasi ${repo.fullName}",
                    repoUrl = repo.htmlUrl,
                    seed = repo.name,
                )
            }

        // --- Skema lama: `sources` (kompatibilitas mundur) ---
        val sources = resolveSources(config.sources)
        val primaryOwner = config.apps.firstNotNullOfOrNull { it.developer?.name?.takeIf(String::isNotBlank) }
            ?: sources.firstNotNullOfOrNull { it.ownerName }
            ?: CatalogSources.PRIMARY_USER

        val details = sources.filter { it.hasDetail }.associateBy { it.name.lowercase() }
        val hidden = (config.exclude + sources.filter { it.hidden }.map { it.name })
            .map { it.lowercase() }.toSet()

        // Entri dengan detail lengkap dibangun langsung dari konfigurasi — tidak perlu
        // memanggil GitHub API hanya untuk membuat daftar aplikasi.
        fun canBuildDirectly(source: ResolvedSource) =
            source.type.equals("app", ignoreCase = true) ||
                source.type.equals("url", ignoreCase = true) ||
                (source.type.equals("repo", ignoreCase = true) && source.hasDetail)

        val discovered = sources
            .filterNot { it.hidden && it.type.lowercase() in setOf("user", "org") }
            .filterNot { canBuildDirectly(it) }
            .fold(emptyList<GithubRepo>()) { acc, source -> acc + reposFrom(source) }
            .filter { !it.archived && (isAppRepo(it) || details.containsKey(it.fullName.lowercase())) }
            .distinctBy { it.fullName }
            .mapNotNull { repo ->
                if (repo.fullName.lowercase() in hidden) return@mapNotNull null
                val detail = details[repo.fullName.lowercase()]
                buildApp(
                    fullName = repo.fullName,
                    label = detail?.label,
                    description = detail?.description ?: repo.description,
                    category = detail?.category,
                    platforms = detail?.platforms,
                    packageName = detail?.packageName,
                    accent = detail?.accent,
                    pinned = detail?.pinned ?: false,
                    ownerWeb = detail?.ownerWeb,
                    fallbackDescription = "Aplikasi ${repo.fullName}",
                    repoUrl = detail?.url ?: repo.htmlUrl,
                    seed = repo.name,
                )
            }

        val manual = sources
            .filter { canBuildDirectly(it) }
            .mapNotNull { source ->
                if (source.name.lowercase() in hidden) return@mapNotNull null
                val isExternal = source.type.equals("url", ignoreCase = true) ||
                    source.downloadUrl != null ||
                    source.releasesUrl != null ||
                    source.versions.isNotEmpty() ||
                    (source.url != null && extractGithubRepoSlug(source.url) == null)
                buildApp(
                    fullName = source.name,
                    label = source.label,
                    description = source.description,
                    category = source.category,
                    platforms = source.platforms,
                    packageName = source.packageName,
                    accent = source.accent,
                    pinned = source.pinned,
                    ownerWeb = source.ownerWeb,
                    repoUrl = source.url ?: source.downloadUrl ?: "https://github.com/${source.name}",
                    directDownloadUrl = source.downloadUrl,
                    directVersion = source.version,
                    releasesUrl = source.releasesUrl,
                    versions = source.versions,
                    isExternalSource = isExternal,
                )
            }

        // Entri manual & v2 menimpa hasil deteksi dengan fullName yang sama.
        val combined = (v2Apps + manual + v2Discovered + discovered)
            .distinctBy { it.fullName.lowercase() }
            .sortedWith(
                compareBy(
                    { !it.pinned },
                    { it.fullName.substringBefore('/') != primaryOwner },
                    { it.name },
                ),
            )
        // Tidak ada daftar cadangan hardcode: hanya aplikasi yang tertulis di katalog yang tampil.
        return combined
    }

    private val releaseTagCache = mutableMapOf<String, Pair<String?, TimeSource.Monotonic.ValueTimeMark>>()
    private val releaseInfoCache = mutableMapOf<String, Pair<ReleaseDetails?, TimeSource.Monotonic.ValueTimeMark>>()
    private val versionsCache = mutableMapOf<String, Pair<List<AppVersionOption>, TimeSource.Monotonic.ValueTimeMark>>()

    fun close() { client.close() }

    /**
     * Mengambil daftar versi yang dapat dipasang oleh pengguna untuk aplikasi GitHub maupun sumber eksternal.
     */
    suspend fun listVersions(app: CatalogApp, forceRefresh: Boolean = false): List<AppVersionOption> {
        val cacheKey = app.fullName
        val cached = versionsCache[cacheKey]
        if (!forceRefresh && cached != null && cached.second.elapsedNow() < 5.minutes) {
            return cached.first
        }

        val options: List<AppVersionOption> = if (!app.isExternalSource) {
            try {
                val releases: List<GithubRelease> =
                    client.get("https://api.github.com/repos/${app.fullName}/releases?per_page=20").body()
                releases.mapIndexedNotNull { index, release ->
                    val releaseAssets = release.assets.map { ReleaseAsset(it.name, it.downloadUrl) }
                    val picked = UpdateRepository.pickBestAsset(releaseAssets) ?: return@mapIndexedNotNull null
                    val ver = release.tag.ifBlank { release.name.orEmpty() }.ifBlank { return@mapIndexedNotNull null }
                    AppVersionOption(
                        version = ver,
                        title = release.name?.takeIf { it.isNotBlank() } ?: ver,
                        changelog = release.body.orEmpty().trim(),
                        publishedAt = release.publishedAt.orEmpty(),
                        downloadUrl = picked.downloadUrl,
                        fileName = picked.name,
                        isLatest = index == 0,
                    )
                }.let { list ->
                    if (list.isNotEmpty() && list.none { it.isLatest }) {
                        list.mapIndexed { idx, opt -> opt.copy(isLatest = idx == 0) }
                    } else {
                        list
                    }
                }
            } catch (_: Throwable) {
                emptyList()
            }
        } else {
            val rawEntries: List<CatalogVersionEntry> = when {
                app.versions.isNotEmpty() -> app.versions
                !app.releasesUrl.isNullOrBlank() -> try {
                    val body = client.get(app.releasesUrl).body<String>()
                    runCatching { catalogJson.decodeFromString<List<CatalogVersionEntry>>(body) }.getOrNull()
                        ?: runCatching {
                            catalogJson.decodeFromString<List<GithubRelease>>(body).map { r ->
                                CatalogVersionEntry(
                                    tag = r.tag,
                                    title = r.name.orEmpty(),
                                    changelog = r.body.orEmpty(),
                                    publishedAt = r.publishedAt.orEmpty(),
                                    assets = r.assets,
                                )
                            }
                        }.getOrNull().orEmpty()
                } catch (_: Throwable) {
                    emptyList()
                }
                !app.directDownloadUrl.isNullOrBlank() -> listOf(
                    CatalogVersionEntry(
                        version = app.directVersion ?: "1.0.0",
                        url = app.directDownloadUrl,
                    ),
                )
                else -> emptyList()
            }

            rawEntries.mapIndexedNotNull { index, entry ->
                val ver = entry.version.ifBlank { entry.tag }.ifBlank { "1.0.0" }
                val pickedAsset = if (entry.assets.isNotEmpty()) {
                    UpdateRepository.pickBestAsset(entry.assets.map { ReleaseAsset(it.name, it.downloadUrl) })
                } else {
                    null
                }
                val resolvedUrl = pickedAsset?.downloadUrl
                    ?: pickPlatformDownloadUrl(entry.downloads, entry.downloadUrl ?: entry.url)
                    ?: return@mapIndexedNotNull null
                val resolvedFile = pickedAsset?.name ?: entry.fileName?.takeIf { it.isNotBlank() }
                    ?: inferFileNameFromUrl(resolvedUrl, app.name, ver)
                AppVersionOption(
                    version = ver,
                    title = entry.title.ifBlank { ver },
                    changelog = entry.changelog.trim(),
                    publishedAt = entry.publishedAt,
                    downloadUrl = resolvedUrl,
                    fileName = resolvedFile,
                    isLatest = index == 0,
                )
            }
        }

        versionsCache[cacheKey] = options to TimeSource.Monotonic.markNow()
        return options
    }

    suspend fun latestReleaseInfo(app: CatalogApp, forceRefresh: Boolean = false): ReleaseDetails? {
        if (app.isExternalSource) {
            val first = listVersions(app, forceRefresh).firstOrNull() ?: return null
            return ReleaseDetails(
                tag = first.version,
                title = first.title,
                changelog = first.changelog,
                publishedAt = first.publishedAt,
            )
        }
        return latestReleaseInfo(app.fullName, forceRefresh)
    }

    suspend fun latestReleaseTag(app: CatalogApp, forceRefresh: Boolean = false): String? {
        if (app.isExternalSource) {
            return listVersions(app, forceRefresh).firstOrNull()?.version
        }
        return latestReleaseTag(app.fullName, forceRefresh)
    }

    suspend fun latestReleaseInfo(fullName: String, forceRefresh: Boolean = false): ReleaseDetails? {
        val cached = releaseInfoCache[fullName]
        if (!forceRefresh && cached != null && cached.second.elapsedNow() < 5.minutes) {
            return cached.first
        }
        val details = try {
            val release: GithubRelease = client.get("https://api.github.com/repos/$fullName/releases/latest").body()
            ReleaseDetails(
                tag = release.tag,
                title = release.name?.ifBlank { release.tag } ?: release.tag,
                changelog = release.body.orEmpty().trim(),
                publishedAt = release.publishedAt.orEmpty(),
            )
        } catch (_: Throwable) {
            null
        }
        releaseInfoCache[fullName] = details to TimeSource.Monotonic.markNow()
        return details
    }

    suspend fun latestReleaseTag(fullName: String, forceRefresh: Boolean = false): String? {
        val cached = releaseTagCache[fullName]
        if (!forceRefresh && cached != null && cached.second.elapsedNow() < 5.minutes) {
            return cached.first
        }
        val tag = try {
            val release: GithubRelease = client.get("https://api.github.com/repos/$fullName/releases/latest").body()
            release.tag.ifBlank { null }
        } catch (_: Throwable) { null }
        releaseTagCache[fullName] = tag to TimeSource.Monotonic.markNow()
        return tag
    }

    suspend fun latestApkUrl(fullName: String): String? = try {
        val release: GithubRelease = client.get("https://api.github.com/repos/$fullName/releases/latest").body()
        val directApk = release.assets.firstOrNull { it.name.endsWith(".apk", true) }?.downloadUrl
        if (directApk != null) {
            directApk
        } else {
            // Jika rilis terbaru tidak memiliki file APK (misal rilis desktop saja), cari rilis sebelumnya yang memiliki APK
            val allReleases: List<GithubRelease> = client.get("https://api.github.com/repos/$fullName/releases").body()
            allReleases.firstNotNullOfOrNull { r ->
                r.assets.firstOrNull { it.name.endsWith(".apk", true) }?.downloadUrl
            }
        }
    } catch (_: Throwable) { null }
}
