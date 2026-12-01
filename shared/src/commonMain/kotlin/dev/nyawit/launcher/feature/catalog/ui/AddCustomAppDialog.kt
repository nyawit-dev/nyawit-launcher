package dev.nyawit.launcher.feature.catalog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.nyawit.launcher.core.platform.AppPlatform
import dev.nyawit.launcher.core.platform.CustomAppData
import dev.nyawit.launcher.core.platform.currentAppPlatform
import dev.nyawit.launcher.core.ui.ComicBadge
import dev.nyawit.launcher.core.ui.ComicButton
import dev.nyawit.launcher.core.ui.ComicButtonVariant
import dev.nyawit.launcher.core.ui.ComicDivider
import dev.nyawit.launcher.core.ui.ComicFilterChip
import dev.nyawit.launcher.core.ui.ComicIconButton
import dev.nyawit.launcher.core.ui.ComicNotice
import dev.nyawit.launcher.core.ui.ComicNoticeType
import dev.nyawit.launcher.core.ui.ComicPanel
import dev.nyawit.launcher.core.ui.LocalResponsiveScale
import dev.nyawit.launcher.theme.LocalNyawitColors
import dev.nyawit.launcher.theme.NyawitType
import nyawit_launcher.shared.generated.resources.Res
import nyawit_launcher.shared.generated.resources.btn_cancel
import org.jetbrains.compose.resources.stringResource

/**
 * Dialog untuk menambahkan aplikasi mengikuti skema katalog v2 (`kind = "url"` atau `kind = "github"`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddCustomAppDialog(
    onSave: (CustomAppData) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalNyawitColors.current
    val responsiveScale = LocalResponsiveScale.current
    val currentPlatform = remember { currentAppPlatform() }

    var sourceKind by remember { mutableStateOf("url") }
    var name by remember { mutableStateOf("") }
    var githubRepo by remember { mutableStateOf("") }
    var releasesUrl by remember { mutableStateOf("") }
    var version by remember { mutableStateOf("1.0.0") }
    var packageName by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Aplikasi") }
    var selectedPlatforms by remember {
        mutableStateOf(
            when (currentPlatform) {
                AppPlatform.DESKTOP -> setOf("desktop")
                AppPlatform.TV -> setOf("tv", "android")
                AppPlatform.ANDROID -> setOf("android")
            },
        )
    }
    val platformUrls = remember { mutableStateMapOf<String, String>() }
    var validationError by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = c.Primary,
        unfocusedBorderColor = c.ComicInk,
        focusedTextColor = c.Text,
        unfocusedTextColor = c.Text,
        cursorColor = c.Primary,
        focusedLabelColor = c.Primary,
        unfocusedLabelColor = c.Muted,
    )

    Dialog(onDismissRequest = onDismiss) {
        ComicPanel(
            shape = RoundedCornerShape(12.dp),
            backgroundColor = c.Surface,
            borderWidth = 2.5.dp,
            borderColor = if (c.isDark) c.Primary else Color(0xFF0F172A),
            shadowOffset = 6.dp,
            modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = responsiveScale.dp(560)),
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        ComicBadge(
                            text = "SKEMA V2 // CUSTOM APP",
                            containerColor = c.Primary,
                            contentColor = c.OnPrimary,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "TAMBAH APLIKASI",
                            style = NyawitType.Title,
                            fontWeight = FontWeight.Black,
                            color = c.Text,
                        )
                    }
                    ComicIconButton(
                        onClick = onDismiss,
                        size = 36.dp,
                        variant = ComicButtonVariant.SECONDARY,
                    ) {
                        Text("✕", style = NyawitType.Caption, fontWeight = FontWeight.Black, color = c.Text)
                    }
                }

                if (validationError != null) {
                    ComicNotice(
                        text = validationError.orEmpty(),
                        type = ComicNoticeType.DANGER,
                        onDismiss = { validationError = null },
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("JENIS SUMBER (KIND)", style = NyawitType.Overline, fontWeight = FontWeight.Black, color = c.Primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ComicFilterChip(
                            text = "URL Eksternal (url)",
                            selected = sourceKind == "url",
                            onClick = { sourceKind = "url"; validationError = null },
                        )
                        ComicFilterChip(
                            text = "GitHub (github)",
                            selected = sourceKind == "github",
                            onClick = { sourceKind = "github"; validationError = null },
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; validationError = null },
                    label = { Text("Nama Aplikasi *") },
                    placeholder = { Text("Contoh: My Game / My Tool") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = packageName,
                    onValueChange = { packageName = it },
                    label = { Text("ID / Package Name (Opsional)") },
                    placeholder = { Text("com.contoh.aplikasi") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("PLATFORM TARGET", style = NyawitType.Overline, fontWeight = FontWeight.Black, color = c.Primary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("android" to "Android", "tv" to "Android TV", "desktop" to "Desktop").forEach { (key, label) ->
                            val isSelected = key in selectedPlatforms
                            ComicFilterChip(
                                text = label,
                                selected = isSelected,
                                onClick = {
                                    val next = if (isSelected) selectedPlatforms - key else selectedPlatforms + key
                                    if (next.isNotEmpty()) selectedPlatforms = next
                                },
                            )
                        }
                    }
                }

                if (sourceKind == "github") {
                    OutlinedTextField(
                        value = githubRepo,
                        onValueChange = { githubRepo = it; validationError = null },
                        label = { Text("Repositori GitHub *") },
                        placeholder = { Text("owner/repo atau https://github.com/owner/repo") },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    OutlinedTextField(
                        value = version,
                        onValueChange = { version = it },
                        label = { Text("Versi Rilis") },
                        placeholder = { Text("1.0.0") },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "DOWNLOADS PER PLATFORM",
                            style = NyawitType.Overline,
                            fontWeight = FontWeight.Black,
                            color = c.Primary,
                        )
                        if ("android" in selectedPlatforms) {
                            OutlinedTextField(
                                value = platformUrls["android"].orEmpty(),
                                onValueChange = { platformUrls["android"] = it; validationError = null },
                                label = { Text("URL Android (.apk)") },
                                placeholder = { Text("https://example.com/app-android.apk") },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if ("tv" in selectedPlatforms) {
                            OutlinedTextField(
                                value = platformUrls["tv"].orEmpty(),
                                onValueChange = { platformUrls["tv"] = it; validationError = null },
                                label = { Text("URL Android TV (.apk, opsional)") },
                                placeholder = { Text("Kosongkan jika sama dengan URL Android") },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if ("desktop" in selectedPlatforms) {
                            OutlinedTextField(
                                value = platformUrls["windows"].orEmpty(),
                                onValueChange = { platformUrls["windows"] = it; validationError = null },
                                label = { Text("URL Windows (.msi / .exe)") },
                                placeholder = { Text("https://example.com/app-windows.msi") },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = platformUrls["linux"].orEmpty(),
                                onValueChange = { platformUrls["linux"] = it; validationError = null },
                                label = { Text("URL Linux (.deb / .rpm, opsional)") },
                                placeholder = { Text("https://example.com/app-linux.deb") },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = platformUrls["mac"].orEmpty(),
                                onValueChange = { platformUrls["mac"] = it; validationError = null },
                                label = { Text("URL macOS (.dmg / .pkg, opsional)") },
                                placeholder = { Text("https://example.com/app-mac.dmg") },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = releasesUrl,
                        onValueChange = { releasesUrl = it; validationError = null },
                        label = { Text("Atau URL Feed JSON Versi (releasesUrl, opsional)") },
                        placeholder = { Text("https://example.com/releases.json") },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Deskripsi (Opsional)") },
                    maxLines = 2,
                    colors = fieldColors,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("KATEGORI", style = NyawitType.Overline, fontWeight = FontWeight.Black, color = c.Primary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("Aplikasi", "Game", "Musik", "Utilitas").forEach { cat ->
                            ComicFilterChip(
                                text = cat,
                                selected = category == cat,
                                onClick = { category = cat },
                            )
                        }
                    }
                }

                ComicDivider(dashed = true)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ComicButton(
                        text = stringResource(Res.string.btn_cancel),
                        onClick = onDismiss,
                        variant = ComicButtonVariant.SECONDARY,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        textStyle = NyawitType.Caption.copy(fontWeight = FontWeight.Bold),
                    )
                    Spacer(Modifier.widthIn(min = 10.dp))
                    ComicButton(
                        text = "SIMPAN APLIKASI",
                        onClick = {
                            val cleanName = name.trim()
                            val cleanRepo = githubRepo.trim()
                            val cleanReleases = releasesUrl.trim()
                            val cleanPlatformUrls = platformUrls
                                .mapNotNull { (k, v) -> v.trim().takeIf { it.isNotBlank() }?.let { k to it } }
                                .toMap()
                            val invalidPlatformUrl = cleanPlatformUrls.values.firstOrNull {
                                !it.startsWith("http://", true) && !it.startsWith("https://", true)
                            }
                            val githubPattern = Regex("^(?:https?://(?:www\\.)?github\\.com/)?[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+(?:/releases.*)?$", RegexOption.IGNORE_CASE)

                            when {
                                cleanName.isBlank() -> validationError = "Nama aplikasi wajib diisi."
                                sourceKind == "github" && !githubPattern.matches(cleanRepo.removeSuffix("/")) ->
                                    validationError = "Isi repositori GitHub dengan format owner/repo atau URL GitHub."
                                sourceKind == "url" && invalidPlatformUrl != null ->
                                    validationError = "Semua URL platform harus diawali http:// atau https://."
                                sourceKind == "url" && cleanReleases.isNotBlank() &&
                                    !cleanReleases.startsWith("http://", true) && !cleanReleases.startsWith("https://", true) ->
                                    validationError = "URL releasesUrl harus diawali http:// atau https://."
                                sourceKind == "url" && cleanReleases.isBlank() && cleanPlatformUrls.isEmpty() ->
                                    validationError = "Isi minimal satu URL platform atau URL releasesUrl."
                                else -> {
                                    val seed = if (sourceKind == "github") cleanRepo else cleanReleases.ifBlank { cleanPlatformUrls.values.firstOrNull().orEmpty() }
                                    val id = cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "app" } +
                                        "-" + (seed.hashCode().toUInt().toString(16))
                                    onSave(
                                        CustomAppData(
                                            id = id,
                                            name = cleanName,
                                            sourceKind = sourceKind,
                                            downloadUrl = if (sourceKind == "github") cleanRepo else cleanReleases,
                                            version = version.trim().ifBlank { "1.0.0" },
                                            packageName = packageName.trim(),
                                            category = category,
                                            description = description.trim(),
                                            platforms = selectedPlatforms.toList(),
                                            releasesUrl = if (sourceKind == "url") cleanReleases else "",
                                            platformDownloads = if (sourceKind == "url") cleanPlatformUrls else emptyMap(),
                                        ),
                                    )
                                }
                            }
                        },
                        variant = ComicButtonVariant.PRIMARY,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        textStyle = NyawitType.Caption.copy(fontWeight = FontWeight.Black),
                    )
                }
            }
        }
    }
}
