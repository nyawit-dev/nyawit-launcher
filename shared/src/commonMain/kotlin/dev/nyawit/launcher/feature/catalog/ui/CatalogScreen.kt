package dev.nyawit.launcher.feature.catalog.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.nyawit.launcher.BuildConfig
import dev.nyawit.launcher.BundledCatalog
import dev.nyawit.launcher.core.platform.AppPlatform
import dev.nyawit.launcher.core.platform.CatalogSourceMode
import dev.nyawit.launcher.core.platform.appVersion
import dev.nyawit.launcher.core.platform.currentAppPlatform
import dev.nyawit.launcher.core.platform.LocalSettingsController
import dev.nyawit.launcher.core.platform.observeAppResume
import dev.nyawit.launcher.core.platform.installedVersion
import dev.nyawit.launcher.core.platform.launchInstalledApp
import dev.nyawit.launcher.core.platform.lastLaunchError
import dev.nyawit.launcher.core.platform.localCatalogOverride
import dev.nyawit.launcher.core.ui.BackHandler
import dev.nyawit.launcher.core.ui.ComicActionBurst
import dev.nyawit.launcher.core.ui.ComicBadge
import dev.nyawit.launcher.core.ui.ComicButton
import dev.nyawit.launcher.core.ui.ComicButtonVariant
import dev.nyawit.launcher.core.ui.ComicHalftonePattern
import dev.nyawit.launcher.core.ui.ComicSound
import dev.nyawit.launcher.core.ui.ComicSoundPlayer
import dev.nyawit.launcher.core.ui.LocalResponsiveScale
import dev.nyawit.launcher.core.ui.ScreenKind
import dev.nyawit.launcher.core.ui.rememberDeviceProfile
import dev.nyawit.launcher.feature.catalog.data.AppVersionOption
import dev.nyawit.launcher.feature.catalog.data.CatalogApp
import dev.nyawit.launcher.feature.catalog.data.GitHubCatalog
import dev.nyawit.launcher.feature.catalog.data.customAppToCatalogApp
import dev.nyawit.launcher.feature.install.InstallRequest
import dev.nyawit.launcher.feature.install.cleanupDownloadedFiles
import dev.nyawit.launcher.feature.install.downloadedInstallerPath
import dev.nyawit.launcher.feature.install.installApp
import dev.nyawit.launcher.feature.install.uninstallApp
import dev.nyawit.launcher.feature.update.applyUpdate
import dev.nyawit.launcher.feature.update.data.ReleaseInfo
import dev.nyawit.launcher.feature.update.data.UpdateRepository
import dev.nyawit.launcher.feature.update.ui.UpdateConfirmDialog
import dev.nyawit.launcher.feature.update.ui.UpdateDialog
import dev.nyawit.launcher.theme.LocalNyawitColors
import dev.nyawit.launcher.theme.NyawitType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nyawit_launcher.shared.generated.resources.Res
import nyawit_launcher.shared.generated.resources.action_continue
import nyawit_launcher.shared.generated.resources.brand_tagline
import nyawit_launcher.shared.generated.resources.btn_retry
import nyawit_launcher.shared.generated.resources.error_catalog_load
import nyawit_launcher.shared.generated.resources.nav_apps
import nyawit_launcher.shared.generated.resources.notice_check_failed
import nyawit_launcher.shared.generated.resources.notice_downloading_app
import nyawit_launcher.shared.generated.resources.notice_open_failed
import nyawit_launcher.shared.generated.resources.notice_open_failed_detail
import nyawit_launcher.shared.generated.resources.notice_opening_installer
import nyawit_launcher.shared.generated.resources.notice_platform_not_supported
import nyawit_launcher.shared.generated.resources.notice_timeout
import nyawit_launcher.shared.generated.resources.notice_up_to_date
import nyawit_launcher.shared.generated.resources.notice_update_failed
import nyawit_launcher.shared.generated.resources.notice_update_installed
import nyawit_launcher.shared.generated.resources.notice_updating_launcher
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

private data class Notice(
    val text: String,
    val error: Boolean = false,
    val actionLabel: String? = null,
    val onAction: () -> Unit = {},
)

private fun isNewer(latest: String, installed: String): Boolean {
    fun parse(v: String) = v.removePrefix("v").trim().split(".").mapNotNull { it.toIntOrNull() }
    val a = parse(latest)
    val b = parse(installed)
    for (i in 0 until maxOf(a.size, b.size)) {
        val av = a.getOrElse(i) { 0 }
        val bv = b.getOrElse(i) { 0 }
        if (av != bv) return av > bv
    }
    return false
}

/**
 * Layar tunggal: daftar aplikasi dan tombol pasang.
 * Tidak ada drawer, pencarian, kategori, dialog detail, atau konfirmasi pembaruan.
 */
@Composable
fun CatalogScreen(modifier: Modifier, platformContext: Any?) {
    val profile = rememberDeviceProfile()
    val currentPlatform = remember { currentAppPlatform() }
    val version = remember { appVersion(platformContext) }
    val settingsController = LocalSettingsController.current
    val catalog = remember(settingsController.customCatalogUrl, settingsController.catalogSourceMode) {
        GitHubCatalog(
            localCatalogJson = localCatalogOverride(),
            bundledCatalog = { BundledCatalog.JSON },
            customCatalogUrlProvider = { settingsController.customCatalogUrl },
            useBundledOnlyProvider = { settingsController.catalogSourceMode == CatalogSourceMode.BUNDLED },
            platformContext = platformContext,
        )
    }
    val updater = remember { UpdateRepository() }
    val scope = rememberCoroutineScope()

    var apps by remember { mutableStateOf<List<CatalogApp>>(emptyList()) }
    var statuses by remember { mutableStateOf<Map<String, AppStatus>>(emptyMap()) }
    var busyApps by remember { mutableStateOf<Set<String>>(emptySet()) }
    var cancelledApps by remember { mutableStateOf<Set<String>>(emptySet()) }
    var progress by remember { mutableStateOf<Map<String, Float>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<Notice?>(null) }
    var selfBusy by remember { mutableStateOf(false) }
    var selfUpdateDone by remember { mutableStateOf(false) }
    var updateTag by remember { mutableStateOf<String?>(null) }
    var pendingSelfRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
    var showUpToDateDialog by remember { mutableStateOf(false) }
    var selfUpdatePhase by remember { mutableStateOf(FlowPhase.IDLE) }
    var selfUpdateProgress by remember { mutableStateOf<Float?>(null) }
    var selfUpdateMessage by remember { mutableStateOf("") }
    var selfUpdateCancelled by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    var statusKey by remember { mutableStateOf(0) }
    var detailApp by remember { mutableStateOf<CatalogApp?>(null) }
    var showAddCustomApp by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(AppPage.APPS) }
    var query by remember { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) {
            cleanupDownloadedFiles(platformContext)
        }
    }

    LaunchedEffect(page) {
        if (page == AppPage.APPS && profile.kind == ScreenKind.TV) {
            delay(200)
            runCatching { searchFocus.requestFocus() }
        }
    }

    // Pengaman: jangan biarkan tombol "Cek pembaruan" nyangkut loading bila callback installer hilang.
    LaunchedEffect(selfBusy) {
        if (selfBusy) {
            delay(180_000)
            selfBusy = false
            notice = Notice(getString(Res.string.notice_timeout), error = true)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            catalog.close()
            updater.close()
        }
    }

    // Kembali dari dialog pasang/hapus sistem: status harus dihitung ulang dari perangkat.
    DisposableEffect(platformContext) {
        val dispose = observeAppResume(platformContext) { statusKey++ }
        onDispose(dispose)
    }

    LaunchedEffect(notice) {
        if (notice != null && notice?.actionLabel == null) {
            delay(5000)
            notice = null
        }
    }

    // Handler tombol Back remote TV / Android: tidak menutup aplikasi jika sedang di halaman pengaturan/detail
    BackHandler(enabled = showAddCustomApp || detailApp != null || page != AppPage.APPS || drawerState.isOpen) {
        when {
            showAddCustomApp -> showAddCustomApp = false
            detailApp != null -> detailApp = null
            drawerState.isOpen -> scope.launch { drawerState.close() }
            page != AppPage.APPS -> page = AppPage.APPS
        }
    }

    /** Menjalankan unduhan dan pemasangan pembaruan launcher. */
    fun startSelfUpdate(release: ReleaseInfo, showProgressDialog: Boolean) {
        if (selfBusy) return
        val asset = updater.pickAsset(release) ?: run {
            if (showProgressDialog) {
                selfUpdatePhase = FlowPhase.ERROR
                selfUpdateMessage = "Paket installer untuk platform ini tidak ditemukan pada rilis ${release.tag}."
            } else {
                scope.launch {
                    notice = Notice(getString(Res.string.notice_update_failed, "Installer tidak ditemukan"), error = true)
                }
            }
            return
        }
        selfBusy = true
        selfUpdateCancelled = false
        if (showProgressDialog) {
            selfUpdatePhase = FlowPhase.DOWNLOADING
            selfUpdateProgress = 0f
            selfUpdateMessage = "Mengunduh ${asset.name} (${release.tag})..."
        } else {
            scope.launch {
                notice = Notice(getString(Res.string.notice_updating_launcher, release.tag))
            }
        }
        applyUpdate(
            InstallRequest(
                url = asset.downloadUrl,
                fileName = asset.name,
                version = release.tag.removePrefix("v"),
                registryKey = BuildConfig.APP_ID,
                platformContext = platformContext,
                restartAfterInstall = true,
            ),
            onProgress = { p -> selfUpdateProgress = p },
            shouldCancel = { selfUpdateCancelled },
        ) { ok, msg ->
            selfBusy = false
            scope.launch {
                if (selfUpdateCancelled) {
                    selfUpdatePhase = FlowPhase.IDLE
                    selfUpdateProgress = null
                    notice = Notice("Pembaruan launcher dibatalkan")
                } else if (showProgressDialog) {
                    selfUpdatePhase = if (ok) FlowPhase.DONE else FlowPhase.ERROR
                    selfUpdateMessage = if (ok) msg else getString(Res.string.notice_update_failed, msg)
                } else {
                    notice = Notice(
                        if (ok) getString(Res.string.notice_update_installed, release.tag)
                        else getString(Res.string.notice_update_failed, msg),
                        error = !ok,
                    )
                }
            }
        }
    }

    /** Pembaruan otomatis hanya dipanggil bila pengaturan autoCheckUpdates aktif. */
    fun autoUpdate(release: ReleaseInfo) = startSelfUpdate(release, showProgressDialog = false)

    fun checkUpdates() {
        if (selfBusy) return
        selfBusy = true
        selfUpdatePhase = FlowPhase.CHECKING
        selfUpdateProgress = null
        selfUpdateMessage = "Memeriksa versi terbaru launcher..."
        scope.launch {
            try {
                val release = withContext(Dispatchers.Default) { updater.latestFor(BuildConfig.GITHUB_REPO_FULL, forceRefresh = true) }
                if (release == null) {
                    selfBusy = false
                    selfUpdatePhase = FlowPhase.ERROR
                    selfUpdateMessage = getString(Res.string.notice_check_failed)
                    return@launch
                }
                selfBusy = false
                selfUpdatePhase = FlowPhase.IDLE
                if (isNewer(release.tag, version)) {
                    updateTag = release.tag
                    pendingSelfRelease = release
                } else {
                    showUpToDateDialog = true
                }
            } catch (t: Throwable) {
                selfBusy = false
                selfUpdatePhase = FlowPhase.ERROR
                selfUpdateMessage = "Gagal mengecek pembaruan: ${t.message ?: "unknown"}"
            }
        }
    }

    /** Menjalankan unduhan/instalasi dari request yang sudah disiapkan. */
    fun startInstall(app: CatalogApp, request: InstallRequest) {
        if (app.fullName in busyApps) return
        cancelledApps = cancelledApps - app.fullName
        busyApps = busyApps + app.fullName
        progress = progress + (app.fullName to 0f)
        scope.launch {
            notice = Notice(
                if (request.filePath != null) getString(Res.string.notice_opening_installer, app.name)
                else getString(Res.string.notice_downloading_app, app.name),
            )
        }
        val cachedPath = downloadedInstallerPath(request)
        // Status lama (mis. sisa penghapusan yang belum tersegarkan) tidak boleh terbawa saat unduh.
        scope.launch {
            val installed = withContext(Dispatchers.Default) {
                installedVersion(app.packageName, platformContext, app.name)
            }
            if (installed == null) {
                statuses = statuses + (app.fullName to AppStatus.NOT_INSTALLED)
            }
        }
        installApp(
            request,
            onProgress = { progress = progress + (app.fullName to it) },
            shouldCancel = { app.fullName in cancelledApps },
        ) { ok, msg ->
            busyApps = busyApps - app.fullName
            progress = progress - app.fullName
            cancelledApps = cancelledApps - app.fullName
            if (ok) {
                ComicSoundPlayer.play(ComicSound.SUCCESS)
                scope.launch(Dispatchers.Default) {
                    cleanupDownloadedFiles(platformContext)
                }
            }
            scope.launch {
                val installed = withContext(Dispatchers.Default) {
                    installedVersion(app.packageName, platformContext, app.name)
                }
                statuses = statuses + (
                    app.fullName to if (installed != null) AppStatus.INSTALLED else AppStatus.NOT_INSTALLED
                )
            }
            scope.launch {
                notice = Notice(
                    text = "${app.name}: $msg",
                    error = !ok,
                    actionLabel = if (!ok && cachedPath.isNotBlank()) getString(Res.string.action_continue) else null,
                    onAction = { startInstall(app, request.copy(filePath = cachedPath)) },
                )
            }
            // Hitung ulang dari perangkat: installer sistem bisa selesai setelah callback ini.
            statusKey++
        }
    }

    /** Membatalkan antrean atau proses unduhan yang sedang berjalan. */
    fun cancelInstall(app: CatalogApp) {
        if (app.fullName in busyApps) {
            cancelledApps = cancelledApps + app.fullName
            notice = Notice("Membatalkan proses ${app.name}...")
        }
    }

    /** Memasang versi spesifik yang dipilih pengguna dari manajemen versi. */
    fun installVersion(app: CatalogApp, option: AppVersionOption) {
        if (app.fullName in busyApps) return
        startInstall(
            app,
            InstallRequest(
                url = option.downloadUrl,
                fileName = option.fileName,
                version = option.version.removePrefix("v"),
                registryKey = app.packageName,
                platformContext = platformContext,
                appName = app.name,
            ),
        )
    }

    /** Unduh lalu pasang aplikasi sekali ketuk (versi terbaru). */
    fun install(app: CatalogApp) {
        if (app.fullName in busyApps) return
        scope.launch {
            if (app.isExternalSource) {
                val latestOption = withContext(Dispatchers.Default) {
                    catalog.listVersions(app).firstOrNull()
                }
                if (latestOption == null) {
                    notice = Notice(getString(Res.string.notice_platform_not_supported, app.name), error = true)
                    return@launch
                }
                installVersion(app, latestOption)
                return@launch
            }
            val selected = withContext(Dispatchers.Default) {
                if (currentPlatform == AppPlatform.DESKTOP) {
                    val release = updater.latestFor(app.fullName)
                    val asset = release?.let { updater.pickAsset(it) }
                    Triple(asset?.downloadUrl, asset?.name, release?.tag?.removePrefix("v") ?: "1.0.0")
                } else {
                    Triple(catalog.latestApkUrl(app.fullName), "${app.fullName.replace('/', '_')}.apk", "1.0.0")
                }
            }
            val url = selected.first
            val fileName = selected.second
            if (url == null || fileName == null) {
                notice = Notice(getString(Res.string.notice_platform_not_supported, app.name), error = true)
                return@launch
            }
            startInstall(
                app,
                InstallRequest(
                    url = url,
                    fileName = fileName,
                    version = selected.third,
                    registryKey = app.packageName,
                    platformContext = platformContext,
                    appName = app.name,
                ),
            )
        }
    }

    /** Pembaruan memakai jalur unduh yang sama dengan instalasi. */
    fun update(app: CatalogApp) = install(app)

    fun uninstall(app: CatalogApp) {
        uninstallApp(app.packageName, app.name, platformContext) { ok, msg ->
            notice = Notice("${app.name}: $msg", error = !ok)
            if (ok) {
                statusKey++
                scope.launch {
                    repeat(12) {
                        delay(600)
                        val installed = withContext(Dispatchers.Default) {
                            installedVersion(app.packageName, platformContext, app.name)
                        }
                        if (installed == null) {
                            statuses = statuses + (app.fullName to AppStatus.NOT_INSTALLED)
                            statusKey++
                            return@launch
                        }
                    }
                }
            }
        }
    }

    fun open(app: CatalogApp) {
        settingsController.markUsed(app.packageName)
        if (!launchInstalledApp(app.packageName, platformContext, app.name)) {
            val detail = lastLaunchError()?.takeIf { it.isNotBlank() }
            scope.launch {
                notice = Notice(
                    if (detail != null) getString(Res.string.notice_open_failed_detail, app.name, detail)
                    else getString(Res.string.notice_open_failed, app.name),
                    error = true,
                )
            }
        }
    }

    LaunchedEffect(reloadKey, settingsController.catalogSourceMode, settingsController.customCatalogUrl) {
        try {
            // 1. Tampilkan instan dari cache lokal / bawaan build (0ms, aman saat offline)
            val cachedOrBundled = catalog.loadLocalApps()
            if (cachedOrBundled.isNotEmpty()) {
                apps = cachedOrBundled
                loading = false
            }
            // 2. Segarkan diam-diam dari GitHub raw / URL kustom saat online
            val fresh = catalog.refreshRemoteApps()
            if (!fresh.isNullOrEmpty()) {
                apps = fresh
                error = null
            }
        } catch (t: Throwable) {
            if (apps.isEmpty()) {
                error = t.message ?: "Gagal memuat katalog"
            }
        } finally {
            loading = false
        }
        if (settingsController.autoCheckUpdates) {
            val release = withContext(Dispatchers.Default) { updater.latest() }
            if (!selfUpdateDone && release != null && isNewer(release.tag, version)) {
                selfUpdateDone = true
                updateTag = release.tag
                autoUpdate(release)
            }
        }
    }

    val allApps = remember(apps, settingsController.customApps) {
        val custom = settingsController.customApps.map(::customAppToCatalogApp)
        (custom + apps).distinctBy { it.fullName.lowercase() }
    }

    // Status dihitung terpisah dari katalog agar bisa disegarkan setelah pasang/hapus
    // tanpa mengunduh ulang daftar aplikasi dari GitHub.
    LaunchedEffect(allApps, statusKey) {
        statuses = coroutineScope {
            allApps.map { app ->
                async(Dispatchers.Default) {
                    val installed = installedVersion(app.packageName, platformContext, app.name)
                    val tag = if (installed == null) null else runCatching { catalog.latestReleaseTag(app) }.getOrNull()
                    val status = when {
                        installed == null -> AppStatus.NOT_INSTALLED
                        tag == null || !isNewer(tag, installed) -> AppStatus.INSTALLED
                        else -> AppStatus.UPDATE_AVAILABLE
                    }
                    app.fullName to status
                }
            }.awaitAll().toMap()
        }
    }

    val updateCount = statuses.values.count { it == AppStatus.UPDATE_AVAILABLE }
    val installedCount = statuses.values.count { it == AppStatus.INSTALLED || it == AppStatus.UPDATE_AVAILABLE }
    val favorites = settingsController.favorites
    val favoritesSet = remember(favorites) { favorites.toSet() }

    val platformMatchedApps = allApps.filter { app ->
        when (currentPlatform) {
            AppPlatform.DESKTOP -> AppPlatform.DESKTOP in app.platforms
            else -> AppPlatform.ANDROID in app.platforms || AppPlatform.TV in app.platforms
        }
    }

    val visibleApps = platformMatchedApps
        .filter { app ->
            query.isBlank() ||
                app.name.contains(query, true) ||
                app.description.contains(query, true) ||
                app.category.contains(query, true)
        }
        .sortedBy { it.name.lowercase() }

    val isCompactLayout = (profile.kind == ScreenKind.PHONE || profile.widthDp < 860f) && profile.kind != ScreenKind.TV
    val isPhone = profile.kind == ScreenKind.PHONE
    val c = LocalNyawitColors.current
    val responsiveScale = LocalResponsiveScale.current

    val content = @Composable {
        Box(
            Modifier
                .fillMaxSize()
                .background(c.Background),
        ) {
            ComicHalftonePattern(
                modifier = Modifier.matchParentSize(),
                dotColor = if (c.isDark) Color.White.copy(alpha = 0.025f) else Color.Black.copy(alpha = 0.02f),
                dotRadius = 1.0f,
                spacing = 22f,
            )

            Column(
                Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = if (isCompactLayout) 16.dp else 24.dp,
                        vertical = if (isCompactLayout) 14.dp else 20.dp,
                    ),
            ) {
            if (isCompactLayout) {
                MobileHeader(
                    version = version,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    updateAvailable = updateCount > 0 || updateTag != null,
                )
                Spacer(Modifier.height(14.dp))
            } else if (page == AppPage.APPS && profile.kind == ScreenKind.TV) {
                // TV Leanback: Single-line streamlined control bar (Hemat ruang vertikal layar 10-foot)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(Modifier.width(280.dp)) {
                        CatalogSearchBar(query, { query = it }, searchFocus)
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ComicBadge(
                            text = "${visibleApps.size} MODUL",
                            containerColor = c.SurfaceRaised,
                            contentColor = c.Text,
                            borderColor = c.BorderHighlight,
                        )
                        if (updateCount > 0) {
                            ComicBadge(
                                text = "⚡ $updateCount UPDATE!",
                                containerColor = c.Warning,
                                contentColor = c.OnWarning,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            } else if (page == AppPage.APPS) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ComicActionBurst(
                                text = "BOOM!",
                                burstColor = Color(0xFFFFDE00),
                                textColor = Color(0xFF0F172A),
                                size = 36.dp,
                            )
                            Text(
                                "ISSUE #1 // " + stringResource(Res.string.nav_apps).uppercase(),
                                style = NyawitType.Title,
                                fontWeight = FontWeight.Black,
                                color = c.Text,
                                maxLines = 1,
                                softWrap = false,
                            )
                            ComicBadge(
                                text = "EDISI UTAMA",
                                containerColor = c.Primary,
                                contentColor = c.OnPrimary,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            stringResource(Res.string.brand_tagline),
                            style = NyawitType.Caption,
                            color = c.Muted,
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ComicButton(
                            text = "+ TAMBAH",
                            onClick = { showAddCustomApp = true },
                            variant = ComicButtonVariant.SECONDARY,
                            shadowOffset = 2.dp,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            textStyle = NyawitType.Caption.copy(fontWeight = FontWeight.Black),
                        )
                        ComicBadge(
                            text = "${visibleApps.size} MODUL",
                            containerColor = c.SurfaceRaised,
                            contentColor = c.Text,
                            borderColor = c.BorderHighlight,
                        )
                        if (updateCount > 0) {
                            ComicBadge(
                                text = "⚡ $updateCount UPDATE!",
                                containerColor = c.Warning,
                                contentColor = c.OnWarning,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            AnimatedVisibility(
                visible = notice != null,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut(),
            ) {
                notice?.let { n ->
                    NoticeBanner(
                        text = n.text,
                        isError = n.error,
                        busy = false,
                        progress = null,
                        onCancel = {},
                        actionLabel = n.actionLabel,
                        onAction = n.onAction,
                        onDismiss = { notice = null },
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    if (targetState.ordinal > initialState.ordinal) {
                        (slideInHorizontally(tween(220)) { it / 3 } + fadeIn(tween(220)))
                            .togetherWith(slideOutHorizontally(tween(180)) { -it / 4 } + fadeOut(tween(180)))
                    } else {
                        (slideInHorizontally(tween(220)) { -it / 3 } + fadeIn(tween(220)))
                            .togetherWith(slideOutHorizontally(tween(180)) { it / 4 } + fadeOut(tween(180)))
                    }
                },
                label = "ComicPageTransition",
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { targetPage ->
                when (targetPage) {
                    AppPage.APPS -> {
                        Column(Modifier.fillMaxSize()) {
                            if (profile.kind != ScreenKind.TV) {
                                if (isCompactLayout) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(Modifier.weight(1f)) {
                                            CatalogSearchBar(query, { query = it }, searchFocus)
                                        }
                                        ComicButton(
                                            text = "+ TAMBAH",
                                            onClick = { showAddCustomApp = true },
                                            variant = ComicButtonVariant.SECONDARY,
                                            shadowOffset = 2.dp,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                            textStyle = NyawitType.Caption.copy(fontWeight = FontWeight.Black),
                                        )
                                    }
                                } else {
                                    CatalogSearchBar(query, { query = it }, searchFocus)
                                }
                                Spacer(Modifier.height(14.dp))
                            }

                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                when {
                                    loading -> LoadingPlaceholder()
                                    error != null -> Column(
                                        Modifier.fillMaxSize(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Text(stringResource(Res.string.error_catalog_load), style = NyawitType.Title, color = c.Text)
                                        Spacer(Modifier.height(6.dp))
                                        Text(error ?: "", style = NyawitType.Caption, color = c.Muted)
                                        Spacer(Modifier.height(18.dp))
                                        ComicButton(
                                            text = stringResource(Res.string.btn_retry),
                                            onClick = { error = null; loading = true; reloadKey++ },
                                            variant = ComicButtonVariant.PRIMARY,
                                        )
                                    }
                                    visibleApps.isEmpty() -> EmptyState()
                                    else -> {
                                        val showSpotlight = query.isBlank()
                                        if (responsiveScale.columns == 1) {
                                            AppList(
                                                apps = visibleApps,
                                                statuses = statuses,
                                                busyApps = busyApps,
                                                progress = progress,
                                                favorites = favoritesSet,
                                                showSpotlight = showSpotlight,
                                                selectedCategory = "__ALL__",
                                                updateCount = updateCount,
                                                onInstall = { install(it) },
                                                onOpen = { open(it) },
                                                onDetail = { detailApp = it },
                                                onToggleFavorite = { settingsController.toggleFavorite(it.packageName) },
                                                onCancel = { cancelInstall(it) },
                                            )
                                        } else {
                                            AppGrid(
                                                columns = responsiveScale.columns,
                                                apps = visibleApps,
                                                statuses = statuses,
                                                busyApps = busyApps,
                                                progress = progress,
                                                favorites = favoritesSet,
                                                showSpotlight = showSpotlight,
                                                selectedCategory = "__ALL__",
                                                updateCount = updateCount,
                                                onInstall = { install(it) },
                                                onOpen = { open(it) },
                                                onDetail = { detailApp = it },
                                                onToggleFavorite = { settingsController.toggleFavorite(it.packageName) },
                                                onCancel = { cancelInstall(it) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    AppPage.SETTINGS -> SettingsScreen(
                        platformContext = platformContext,
                        onCatalogCacheCleared = { reloadKey++ },
                        onBack = { page = AppPage.APPS },
                    )
                    AppPage.ABOUT -> AboutScreen(
                        version = version,
                        platformContext = platformContext,
                        onOpenSettings = { page = AppPage.SETTINGS },
                        onBack = { page = AppPage.APPS },
                    )
                }
            }
        }
    }
}

    if (isCompactLayout) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = c.Surface,
                    drawerContentColor = c.Text,
                    modifier = Modifier.width(responsiveScale.sidebarWidth),
                ) {
                    AppSidebar(
                        page = page,
                        version = version,
                        updateTag = updateTag,
                        total = visibleApps.size,
                        updateCount = updateCount,
                        selfBusy = selfBusy,
                        onNavigate = { page = it },
                        onUpdate = { checkUpdates() },
                        onClose = { scope.launch { drawerState.close() } },
                    )
                }
            },
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = c.Background,
            ) {
                content()
            }
        }
    } else {
        Row(Modifier.fillMaxSize().background(c.Background)) {
            AppSidebar(
                page = page,
                version = version,
                updateTag = updateTag,
                total = visibleApps.size,
                updateCount = updateCount,
                selfBusy = selfBusy,
                onNavigate = { page = it },
                onUpdate = { checkUpdates() },
                modifier = Modifier.width(responsiveScale.sidebarWidth),
            )
            Box(Modifier.weight(1f).fillMaxSize().background(c.Background)) { content() }
        }
    }

    detailApp?.let { app ->
        AppDetailDialog(
            app = app,
            status = statuses[app.fullName] ?: AppStatus.NOT_INSTALLED,
            catalog = catalog,
            isFavorite = settingsController.isFavorite(app.packageName),
            onToggleFavorite = { settingsController.toggleFavorite(app.packageName) },
            onInstall = { install(app) },
            onInstallVersion = { option -> installVersion(app, option) },
            onRemoveCustomApp = app.customAppId?.let { id ->
                { settingsController.removeCustomApp(id) }
            },
            onUpdate = { update(app) },
            onOpen = { open(app) },
            onUninstall = { uninstall(app) },
            onDismiss = { detailApp = null },
        )
    }

    if (showAddCustomApp) {
        AddCustomAppDialog(
            onSave = { custom ->
                settingsController.addCustomApp(custom)
                showAddCustomApp = false
                statusKey++
            },
            onDismiss = { showAddCustomApp = false },
        )
    }

    pendingSelfRelease?.let { release ->
        val asset = updater.pickAsset(release)
        UpdateConfirmDialog(
            currentVersion = version,
            newVersion = release.tag.removePrefix("v"),
            installerName = asset?.name ?: release.tag,
            isUpToDate = false,
            onConfirm = {
                pendingSelfRelease = null
                startSelfUpdate(release, showProgressDialog = true)
            },
            onDismiss = { pendingSelfRelease = null },
        )
    }

    if (showUpToDateDialog) {
        UpdateConfirmDialog(
            currentVersion = version,
            newVersion = version,
            installerName = "",
            isUpToDate = true,
            onConfirm = { showUpToDateDialog = false },
            onDismiss = { showUpToDateDialog = false },
        )
    }

    if (selfUpdatePhase != FlowPhase.IDLE) {
        UpdateDialog(
            phase = selfUpdatePhase,
            progress = selfUpdateProgress,
            message = selfUpdateMessage,
            onCancel = {
                selfUpdateCancelled = true
                selfBusy = false
                selfUpdatePhase = FlowPhase.IDLE
            },
            onDismiss = {
                selfUpdatePhase = FlowPhase.IDLE
                selfUpdateProgress = null
            },
        )
    }
}

@Composable
private fun AppList(
    apps: List<CatalogApp>,
    statuses: Map<String, AppStatus>,
    busyApps: Set<String>,
    progress: Map<String, Float>,
    favorites: Set<String> = emptySet(),
    showSpotlight: Boolean,
    selectedCategory: String,
    updateCount: Int,
    onInstall: (CatalogApp) -> Unit,
    onOpen: (CatalogApp) -> Unit,
    onDetail: (CatalogApp) -> Unit,
    onToggleFavorite: ((CatalogApp) -> Unit)? = null,
    onCancel: ((CatalogApp) -> Unit)? = null,
) {
    val featuredApp = if (showSpotlight && apps.isNotEmpty()) apps.first() else null
    val listApps = if (showSpotlight && apps.isNotEmpty()) apps.drop(1) else apps

    LazyColumn(
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (featuredApp != null) {
            item(key = "__SPOTLIGHT__") {
                FeaturedApp(
                    app = featuredApp,
                    status = statuses[featuredApp.fullName] ?: AppStatus.NOT_INSTALLED,
                    isFavorite = featuredApp.packageName in favorites,
                    onToggleFavorite = { onToggleFavorite?.invoke(featuredApp) },
                    onOpen = { onOpen(featuredApp) },
                    onInstall = { onInstall(featuredApp) },
                    onDetail = { onDetail(featuredApp) },
                )
            }
        }
        item(key = "__SECTION_HEADER__") {
            SectionTitle(
                category = selectedCategory,
                total = apps.size,
                updateCount = updateCount,
            )
        }
        items(count = listApps.size, key = { listApps[it].fullName }) { index ->
            val app = listApps[index]
            AppCard(
                app = app,
                status = statuses[app.fullName] ?: AppStatus.NOT_INSTALLED,
                busy = app.fullName in busyApps,
                progress = progress[app.fullName],
                isFavorite = app.packageName in favorites,
                onToggleFavorite = { onToggleFavorite?.invoke(app) },
                onCancel = { onCancel?.invoke(app) },
                onDetail = { onDetail(app) },
                onInstall = { onInstall(app) },
                onOpen = { onOpen(app) },
            )
        }
    }
}

@Composable
private fun AppGrid(
    columns: Int,
    apps: List<CatalogApp>,
    statuses: Map<String, AppStatus>,
    busyApps: Set<String>,
    progress: Map<String, Float>,
    favorites: Set<String> = emptySet(),
    showSpotlight: Boolean,
    selectedCategory: String,
    updateCount: Int,
    onInstall: (CatalogApp) -> Unit,
    onOpen: (CatalogApp) -> Unit,
    onDetail: (CatalogApp) -> Unit,
    onToggleFavorite: ((CatalogApp) -> Unit)? = null,
    onCancel: ((CatalogApp) -> Unit)? = null,
) {
    val featuredApp = if (showSpotlight && apps.isNotEmpty()) apps.first() else null
    val gridApps = if (showSpotlight && apps.isNotEmpty()) apps.drop(1) else apps
    val responsiveScale = LocalResponsiveScale.current

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = responsiveScale.dp(330)),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (featuredApp != null) {
            item(key = "__SPOTLIGHT__", span = { GridItemSpan(maxLineSpan) }) {
                FeaturedApp(
                    app = featuredApp,
                    status = statuses[featuredApp.fullName] ?: AppStatus.NOT_INSTALLED,
                    isFavorite = featuredApp.packageName in favorites,
                    onToggleFavorite = { onToggleFavorite?.invoke(featuredApp) },
                    onOpen = { onOpen(featuredApp) },
                    onInstall = { onInstall(featuredApp) },
                    onDetail = { onDetail(featuredApp) },
                )
            }
        }
        item(key = "__SECTION_HEADER__", span = { GridItemSpan(maxLineSpan) }) {
            SectionTitle(
                category = selectedCategory,
                total = apps.size,
                updateCount = updateCount,
            )
        }
        items(count = gridApps.size, key = { gridApps[it].fullName }) { index ->
            val app = gridApps[index]
            AppCard(
                app = app,
                status = statuses[app.fullName] ?: AppStatus.NOT_INSTALLED,
                busy = app.fullName in busyApps,
                progress = progress[app.fullName],
                isFavorite = app.packageName in favorites,
                onToggleFavorite = { onToggleFavorite?.invoke(app) },
                onCancel = { onCancel?.invoke(app) },
                onDetail = { onDetail(app) },
                onInstall = { onInstall(app) },
                onOpen = { onOpen(app) },
            )
        }
    }
}
