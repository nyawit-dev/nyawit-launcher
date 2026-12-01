package dev.nyawit.launcher.feature.catalog.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.nyawit.launcher.core.platform.AppPlatform
import dev.nyawit.launcher.core.platform.createDesktopShortcut
import dev.nyawit.launcher.core.platform.currentAppPlatform
import dev.nyawit.launcher.core.ui.ComicActionBurst
import dev.nyawit.launcher.core.ui.ComicBadge
import dev.nyawit.launcher.core.ui.ComicButton
import dev.nyawit.launcher.core.ui.ComicButtonVariant
import dev.nyawit.launcher.core.ui.ComicDivider
import dev.nyawit.launcher.core.ui.ComicFilterChip
import dev.nyawit.launcher.core.ui.ComicIconButton
import dev.nyawit.launcher.core.ui.ComicPanel
import dev.nyawit.launcher.core.ui.LocalResponsiveScale
import dev.nyawit.launcher.feature.catalog.data.AppVersionOption
import dev.nyawit.launcher.feature.catalog.data.CatalogApp
import dev.nyawit.launcher.feature.catalog.data.GitHubCatalog
import dev.nyawit.launcher.feature.catalog.data.ReleaseDetails
import dev.nyawit.launcher.theme.LocalNyawitColors
import dev.nyawit.launcher.theme.NyawitType
import nyawit_launcher.shared.generated.resources.Res
import nyawit_launcher.shared.generated.resources.btn_close
import nyawit_launcher.shared.generated.resources.chip_available
import nyawit_launcher.shared.generated.resources.chip_installed
import nyawit_launcher.shared.generated.resources.chip_unknown
import nyawit_launcher.shared.generated.resources.chip_update_available
import nyawit_launcher.shared.generated.resources.detail_category
import nyawit_launcher.shared.generated.resources.detail_developer
import nyawit_launcher.shared.generated.resources.detail_package_id
import nyawit_launcher.shared.generated.resources.detail_platform
import nyawit_launcher.shared.generated.resources.detail_status
import nyawit_launcher.shared.generated.resources.detail_verification_notice
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppDetailDialog(
    app: CatalogApp,
    status: AppStatus,
    catalog: GitHubCatalog? = null,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onInstall: () -> Unit,
    onInstallVersion: ((AppVersionOption) -> Unit)? = null,
    onRemoveCustomApp: (() -> Unit)? = null,
    onUpdate: () -> Unit,
    onOpen: () -> Unit,
    onUninstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalNyawitColors.current
    val responsiveScale = LocalResponsiveScale.current

    var releaseInfo by remember { mutableStateOf<ReleaseDetails?>(null) }
    var loadingChangelog by remember { mutableStateOf(false) }
    var availableVersions by remember { mutableStateOf<List<AppVersionOption>>(emptyList()) }
    var selectedVersion by remember { mutableStateOf<AppVersionOption?>(null) }

    LaunchedEffect(app.fullName) {
        if (catalog != null) {
            loadingChangelog = true
            val versions = catalog.listVersions(app)
            availableVersions = versions
            selectedVersion = versions.firstOrNull()
            releaseInfo = catalog.latestReleaseInfo(app)
            loadingChangelog = false
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        ComicPanel(
            shape = RoundedCornerShape(12.dp),
            backgroundColor = c.Surface,
            borderWidth = 2.5.dp,
            borderColor = if (c.isDark) c.Primary else Color(0xFF0F172A),
            shadowOffset = 6.dp,
            modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = responsiveScale.dp(600)),
        ) {
            Column {
                Column(
                    Modifier
                        .padding(22.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    // Header Bar with Category & Favorite Pin
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ComicBadge(
                                text = "DOKUMEN MODUL // DETAIL",
                                containerColor = c.Primary,
                                contentColor = c.OnPrimary,
                            )
                            if (onToggleFavorite != null) {
                                ComicBadge(
                                    text = if (isFavorite) "★ FAVORIT" else "☆ FAVORITKAN",
                                    containerColor = if (isFavorite) c.Warning else c.SurfaceHighlight,
                                    contentColor = if (isFavorite) c.OnWarning else c.Text,
                                    borderColor = if (isFavorite) c.Warning else c.BorderHighlight,
                                    onClick = onToggleFavorite,
                                )
                            }
                        }

                        ComicBadge(
                            text = app.category.uppercase(),
                            containerColor = c.SurfaceRaised,
                            contentColor = c.Muted,
                            borderColor = c.Border,
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    // Title header with icon
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = c.SurfaceRaised,
                            border = BorderStroke(2.dp, c.BorderHighlight),
                            modifier = Modifier.size(responsiveScale.dp(58)),
                        ) {
                            Box(Modifier.fillMaxSize(), Alignment.Center) {
                                AppIcon(
                                    fullName = app.fullName,
                                    fallbackName = app.name,
                                    size = responsiveScale.dp(48),
                                    shape = RoundedCornerShape(8.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(app.name, style = NyawitType.Title, fontWeight = FontWeight.Black, color = c.Text)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                app.fullName,
                                style = NyawitType.Caption,
                                color = c.Primary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Text(
                        app.description,
                        style = NyawitType.Body,
                        color = c.Text,
                    )

                    Spacer(Modifier.height(16.dp))

                    // Spec grid
                    Surface(
                        color = c.SurfaceRaised,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.5.dp, c.ComicInk),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                SpecItem(stringResource(Res.string.detail_developer), app.fullName.substringBefore('/'), c)
                                SpecItem(stringResource(Res.string.detail_category), app.category.uppercase(), c, c.Primary)
                            }
                            ComicDivider(dashed = true)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                SpecItem(stringResource(Res.string.detail_platform), app.platforms.joinToString(", ") { it.label() }, c)
                                SpecItem(
                                    stringResource(Res.string.detail_status),
                                    when (status) {
                                        AppStatus.NOT_INSTALLED -> stringResource(Res.string.chip_available)
                                        AppStatus.INSTALLED -> stringResource(Res.string.chip_installed)
                                        AppStatus.UPDATE_AVAILABLE -> stringResource(Res.string.chip_update_available)
                                        AppStatus.UNKNOWN -> stringResource(Res.string.chip_unknown)
                                    },
                                    c,
                                    valueColor = when (status) {
                                        AppStatus.INSTALLED -> c.Primary
                                        AppStatus.UPDATE_AVAILABLE -> c.Warning
                                        else -> c.Text
                                    },
                                )
                            }
                            ComicDivider(dashed = true)
                            SpecItem(stringResource(Res.string.detail_package_id), app.packageName, c)
                        }
                    }

                    // Version Selector Section (Manajemen Versi)
                    Spacer(Modifier.height(16.dp))
                    ComicPanel(
                        modifier = Modifier.fillMaxWidth(),
                        backgroundColor = c.SurfaceRaised,
                        borderWidth = 1.5.dp,
                        shadowOffset = 2.dp,
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "MANAJEMEN VERSI // PILIH VERSI",
                                    style = NyawitType.Overline,
                                    fontWeight = FontWeight.Black,
                                    color = c.Primary,
                                )
                                if (availableVersions.isNotEmpty()) {
                                    ComicBadge(
                                        text = "${availableVersions.size} RILIS",
                                        containerColor = c.Surface,
                                        contentColor = c.Text,
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            when {
                                loadingChangelog -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = c.Primary)
                                        Text("Memuat daftar versi tersedia...", style = NyawitType.Caption, color = c.Muted)
                                    }
                                }
                                availableVersions.isEmpty() -> {
                                    Text(
                                        text = "Tidak ada installer yang cocok untuk platform ini.",
                                        style = NyawitType.Caption,
                                        color = c.Muted,
                                    )
                                }
                                else -> {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        availableVersions.forEach { option ->
                                            val isSelected = selectedVersion?.version == option.version &&
                                                selectedVersion?.downloadUrl == option.downloadUrl
                                            val label = if (option.isLatest) "${option.version} ★" else option.version
                                            ComicFilterChip(
                                                text = label,
                                                selected = isSelected,
                                                onClick = { selectedVersion = option },
                                            )
                                        }
                                    }
                                    selectedVersion?.let { sel ->
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = "Berkas: ${sel.fileName}",
                                            style = NyawitType.Caption,
                                            color = c.Muted,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Changelog Section
                    Spacer(Modifier.height(14.dp))
                    ComicPanel(
                        modifier = Modifier.fillMaxWidth(),
                        backgroundColor = c.SurfaceRaised,
                        borderWidth = 1.5.dp,
                        shadowOffset = 2.dp,
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            val activeTag = selectedVersion?.version ?: releaseInfo?.tag
                            val activeChangelog = selectedVersion?.changelog?.takeIf { it.isNotBlank() }
                                ?: releaseInfo?.changelog.orEmpty()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "CATATAN RILIS // WHAT'S NEW",
                                    style = NyawitType.Overline,
                                    fontWeight = FontWeight.Black,
                                    color = c.Primary,
                                )
                                if (activeTag != null) {
                                    ComicBadge(
                                        text = activeTag,
                                        containerColor = c.Surface,
                                        contentColor = c.Text,
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            when {
                                loadingChangelog -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = c.Primary)
                                        Text("Memuat catatan rilis...", style = NyawitType.Caption, color = c.Muted)
                                    }
                                }
                                activeChangelog.isNotBlank() -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 160.dp)
                                            .verticalScroll(rememberScrollState()),
                                    ) {
                                        Text(
                                            text = activeChangelog,
                                            style = NyawitType.Caption,
                                            color = c.Text,
                                            lineHeight = 18.sp,
                                        )
                                    }
                                }
                                else -> {
                                    Text(
                                        text = "Tidak ada catatan rilis khusus untuk rilis ini.",
                                        style = NyawitType.Caption,
                                        color = c.Muted,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(
                        stringResource(Res.string.detail_verification_notice),
                        style = NyawitType.Caption,
                        color = c.Faint,
                    )

                    Spacer(Modifier.height(20.dp))

                    // Action buttons
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val chosen = selectedVersion
                        val installChosenOrDefault = {
                            if (chosen != null && onInstallVersion != null) {
                                onInstallVersion(chosen)
                            } else {
                                onInstall()
                            }
                            onDismiss()
                        }

                        when {
                            status == AppStatus.INSTALLED && chosen != null && !chosen.isLatest && onInstallVersion != null -> {
                                ComicButton(
                                    text = "PASANG ${chosen.version.uppercase()}",
                                    onClick = { onInstallVersion(chosen); onDismiss() },
                                    variant = ComicButtonVariant.WARNING,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    textStyle = NyawitType.Caption.copy(fontWeight = FontWeight.Black),
                                )
                            }

                            status == AppStatus.INSTALLED -> ComicButton(
                                text = "JALANKAN!",
                                onClick = { onOpen(); onDismiss() },
                                variant = ComicButtonVariant.PRIMARY,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                textStyle = NyawitType.Caption.copy(fontWeight = FontWeight.Black),
                            )

                            status == AppStatus.UPDATE_AVAILABLE -> ComicButton(
                                text = if (chosen != null && !chosen.isLatest) "PASANG ${chosen.version.uppercase()}" else "PERBARUI!",
                                onClick = {
                                    if (chosen != null && onInstallVersion != null) onInstallVersion(chosen) else onUpdate()
                                    onDismiss()
                                },
                                variant = ComicButtonVariant.WARNING,
                                burstBadge = "UP!",
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                textStyle = NyawitType.Caption.copy(fontWeight = FontWeight.Black),
                            )

                            else -> ComicButton(
                                text = if (chosen != null) "PASANG ${chosen.version.uppercase()}" else "PASANG SEKARANG!",
                                onClick = installChosenOrDefault,
                                variant = ComicButtonVariant.PRIMARY,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                textStyle = NyawitType.Caption.copy(fontWeight = FontWeight.Black),
                            )
                        }

                        if (status == AppStatus.INSTALLED || status == AppStatus.UPDATE_AVAILABLE) {
                            ComicButton(
                                text = "HAPUS!",
                                onClick = { onUninstall(); onDismiss() },
                                variant = ComicButtonVariant.DANGER,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                textStyle = NyawitType.Caption.copy(fontWeight = FontWeight.Black),
                            )
                        }

                        if (app.isUserCustom && onRemoveCustomApp != null) {
                            ComicButton(
                                text = "HAPUS KATALOG",
                                onClick = { onRemoveCustomApp(); onDismiss() },
                                variant = ComicButtonVariant.DANGER,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                textStyle = NyawitType.Caption.copy(fontWeight = FontWeight.Black),
                            )
                        }

                        if (status == AppStatus.INSTALLED && currentAppPlatform() == AppPlatform.DESKTOP) {
                            var shortcutNotice by remember { mutableStateOf<String?>(null) }
                            ComicButton(
                                text = shortcutNotice ?: "BUAT PINTASAN",
                                onClick = {
                                    val ok = createDesktopShortcut(app.packageName, app.name)
                                    shortcutNotice = if (ok) "TERBUAT!" else "GAGAL"
                                },
                                variant = ComicButtonVariant.SECONDARY,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                textStyle = NyawitType.Caption.copy(fontWeight = FontWeight.Bold),
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        ComicButton(
                            text = stringResource(Res.string.btn_close),
                            onClick = onDismiss,
                            variant = ComicButtonVariant.SECONDARY,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            textStyle = NyawitType.Caption.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
        }
    }
}

private fun AppPlatform.label() = when (this) {
    AppPlatform.ANDROID -> "Android"
    AppPlatform.TV -> "TV"
    AppPlatform.DESKTOP -> "Desktop"
}

@Composable
private fun SpecItem(label: String, value: String, c: dev.nyawit.launcher.theme.NyawitColors, valueColor: Color = c.Text) {
    Column {
        Text(label, style = NyawitType.Overline, color = c.Faint)
        Spacer(Modifier.height(3.dp))
        Text(
            value,
            style = NyawitType.Caption,
            color = valueColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
