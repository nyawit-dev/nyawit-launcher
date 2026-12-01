package dev.nyawit.launcher.feature.install

import dev.nyawit.launcher.BuildConfig
import dev.nyawit.launcher.core.platform.DesktopLog
import dev.nyawit.launcher.core.platform.checksumMatches
import dev.nyawit.launcher.core.platform.invalidateNativeRegistryCache
import dev.nyawit.launcher.core.platform.launcherHome
import dev.nyawit.launcher.core.platform.recordInstalled
import dev.nyawit.launcher.core.platform.terminateAppProcesses
import java.awt.Desktop
import java.awt.EventQueue
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

private val NATIVE_EXTENSIONS = setOf("msi", "exe", "dmg", "pkg", "deb", "rpm", "apk")

private fun safeFileName(fileName: String) =
    fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")

internal fun downloadDir(): File = launcherHome().resolve("downloads").apply { mkdirs() }

actual fun downloadedInstallerPath(request: InstallRequest): String =
    File(downloadDir(), safeFileName(request.fileName)).absolutePath

private enum class InstallerLaunch {
    /** Installer selesai dipasang tanpa interaksi (silent). */
    SILENT,
    /** Installer dibuka; pengguna menyelesaikan wizard pemasangan. */
    MANUAL,
    /** Installer gagal dibuka sama sekali. */
    FAILED,
}

private fun openWithDesktop(file: File): InstallerLaunch = try {
    Desktop.getDesktop().open(file)
    InstallerLaunch.MANUAL
} catch (_: Throwable) {
    InstallerLaunch.FAILED
}

private fun runPowershell(command: String, timeoutMinutes: Long = 5): Int = try {
    val process = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", command)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
    val finished = process.waitFor(timeoutMinutes, TimeUnit.MINUTES)
    if (finished) process.exitValue() else {
        process.destroyForcibly()
        -1
    }
} catch (_: Throwable) {
    -1
}

private fun runPowershellAsync(command: String): Boolean = try {
    ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", command)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
    true
} catch (_: Throwable) {
    false
}

/**
 * Menjalankan installer native di desktop.
 * Di Windows:
 * - MSI: dijalankan elevated dengan REBOOT=ReallySuppress /norestart.
 * - EXE: dicoba silent dengan flags non-konflik, jika interaktif langsung dibuka tanpa memblokir thread.
 */
private fun openNativeInstaller(file: File): InstallerLaunch {
    val os = System.getProperty("os.name").lowercase()
    val ext = file.extension.lowercase()
    val path = file.absolutePath.replace("'", "''")

    return when {
        os.contains("win") && ext == "msi" -> {
            // Coba silent elevated MSI terlebih dahulu dengan menyupresi reboot secara total
            DesktopLog.debug("Install", "Menjalankan MSI installer elevated silent: $path")
            val psSilent = "Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', '$path', '/qn', '/norestart', 'REBOOT=ReallySuppress') -Verb RunAs -Wait -PassThru"
            val exitCode = runPowershell(psSilent, timeoutMinutes = 5)
            DesktopLog.debug("Install", "Hasil MSI silent exit code: $exitCode")

            if (exitCode == 0 || exitCode == 3010 || exitCode == 1641) {
                runCatching { file.delete() }
                InstallerLaunch.SILENT
            } else {
                // Fallback: Luncurkan wizard MSI elevated interaktif tanpa memblokir thread 10 menit.
                // Hapus berkas installer otomatis di latar belakang setelah wizard ditutup pengguna.
                DesktopLog.debug("Install", "Membuka wizard MSI interaktif elevated: $path")
                val psGui = "Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', '$path', '/norestart', 'REBOOT=ReallySuppress') -Verb RunAs -Wait; Remove-Item -LiteralPath '$path' -Force -ErrorAction SilentlyContinue"
                if (runPowershellAsync(psGui)) InstallerLaunch.MANUAL else openWithDesktop(file)
            }
        }

        os.contains("win") && ext == "exe" -> {
            DesktopLog.debug("Install", "Menjalankan EXE installer: $path")
            // Cek tipe installer: Inno Setup vs NSIS
            val isLikelyInno = file.name.contains("setup", ignoreCase = true)
            val psSilent = if (isLikelyInno) {
                "Start-Process -FilePath '$path' -ArgumentList @('/VERYSILENT', '/NORESTART', '/SP-', '/SUPPRESSMSGBOXES') -Wait -PassThru"
            } else {
                "Start-Process -FilePath '$path' -ArgumentList @('/S', '/NORESTART') -Wait -PassThru"
            }
            val exitCode = runPowershell(psSilent, timeoutMinutes = 3)
            DesktopLog.debug("Install", "Hasil EXE silent exit code: $exitCode")

            if (exitCode == 0 || exitCode == 3010) {
                runCatching { file.delete() }
                InstallerLaunch.SILENT
            } else {
                // Luncurkan wizard EXE interaktif dengan elevasi jika diperlukan.
                // Hapus berkas installer otomatis di latar belakang setelah wizard ditutup pengguna.
                val psGui = "Start-Process -FilePath '$path' -Verb RunAs -Wait; Remove-Item -LiteralPath '$path' -Force -ErrorAction SilentlyContinue"
                if (runPowershellAsync(psGui)) InstallerLaunch.MANUAL else openWithDesktop(file)
            }
        }

        os.contains("linux") && ext == "deb" -> {
            val process = try {
                ProcessBuilder("pkexec", "dpkg", "-i", file.absolutePath).start()
            } catch (_: Throwable) { null }
            val ok = process?.waitFor(60, TimeUnit.SECONDS) == true && process.exitValue() == 0
            if (ok) {
                runCatching { file.delete() }
                InstallerLaunch.SILENT
            } else openWithDesktop(file)
        }

        else -> openWithDesktop(file)
    }
}

private fun psSingleQuote(value: String): String = "'" + value.replace("'", "''") + "'"

/**
 * Menjalankan self-update Nyawit Launcher di Windows secara tersembunyi (tanpa jendela terminal),
 * menunggu proses JVM saat ini keluar agar berkas `.cfg` dan runtime tidak terkunci,
 * memasang installer dengan elevasi UAC (`RunAs`) agar dapat menulis ke `C:\Program Files\`,
 * lalu membuka kembali launcher setelah pembaruan selesai.
 */
private fun launchWindowsSelfUpdate(installerFile: File): Boolean = try {
    val pid = ProcessHandle.current().pid()
    val rawCmd = System.getProperty("jpackage.app-path")
        ?: ProcessHandle.current().info().command().orElse(null)
    val relaunchExe = rawCmd?.takeIf {
        val f = File(it)
        f.isFile &&
            f.name.endsWith(".exe", ignoreCase = true) &&
            !f.name.equals("java.exe", ignoreCase = true) &&
            !f.name.equals("javaw.exe", ignoreCase = true)
    } ?: File("C:\\Program Files\\${BuildConfig.DESKTOP_PACKAGE_NAME}\\${BuildConfig.DESKTOP_PACKAGE_NAME}.exe")
        .takeIf { it.isFile }
        ?.absolutePath
        .orEmpty()

    val logFile = launcherHome().resolve("logs").apply { mkdirs() }.resolve("self-update.log")
    val scriptFile = File(
        System.getProperty("java.io.tmpdir"),
        "nyawit_self_update_${System.currentTimeMillis()}.ps1",
    )
    val isMsi = installerFile.extension.equals("msi", ignoreCase = true)
    val isLikelyInno = installerFile.name.contains("setup", ignoreCase = true)

    val scriptContent = buildString {
        appendLine("\$ErrorActionPreference = 'Continue'")
        appendLine("\$parentPid = $pid")
        appendLine("\$installerPath = ${psSingleQuote(installerFile.absolutePath)}")
        appendLine("\$relaunchExe = ${psSingleQuote(relaunchExe)}")
        appendLine("\$logPath = ${psSingleQuote(logFile.absolutePath)}")
        appendLine("\$isMsi = ${if (isMsi) "\$true" else "\$false"}")
        appendLine("\$isInno = ${if (isLikelyInno) "\$true" else "\$false"}")
        appendLine(
            """
            function Write-UpdateLog([string]@@msg) {
                @@ts = Get-Date -Format 'yyyy-MM-ddTHH:mm:ss'
                Add-Content -LiteralPath @@logPath -Value "@@ts @@msg" -ErrorAction SilentlyContinue
            }

            Write-UpdateLog "Self-update dimulai. Menunggu PID @@parentPid keluar..."
            Wait-Process -Id @@parentPid -Timeout 10 -ErrorAction SilentlyContinue
            if (Get-Process -Id @@parentPid -ErrorAction SilentlyContinue) {
                Stop-Process -Id @@parentPid -Force -ErrorAction SilentlyContinue
                Start-Sleep -Milliseconds 500
            } else {
                Start-Sleep -Milliseconds 300
            }

            @@exitCode = -1
            try {
                if (@@isMsi) {
                    Write-UpdateLog "Menjalankan MSI elevated silent: @@installerPath"
                    @@proc = Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', @@installerPath, '/qn', '/norestart', 'REBOOT=ReallySuppress') -Verb RunAs -Wait -PassThru
                    @@exitCode = @@proc.ExitCode
                    Write-UpdateLog "Hasil MSI silent exit code: @@exitCode"
                    if (@@exitCode -ne 0 -and @@exitCode -ne 3010 -and @@exitCode -ne 1641 -and @@exitCode -ne 1223) {
                        Write-UpdateLog "Fallback ke MSI elevated interaktif..."
                        @@proc2 = Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', @@installerPath, '/norestart', 'REBOOT=ReallySuppress') -Verb RunAs -Wait -PassThru
                        @@exitCode = @@proc2.ExitCode
                        Write-UpdateLog "Hasil MSI interaktif exit code: @@exitCode"
                    }
                } else {
                    @@silentArgs = if (@@isInno) {
                        @('/VERYSILENT', '/NORESTART', '/SP-', '/SUPPRESSMSGBOXES')
                    } else {
                        @('/S', '/NORESTART')
                    }
                    Write-UpdateLog "Menjalankan EXE elevated silent: @@installerPath"
                    @@proc = Start-Process -FilePath @@installerPath -ArgumentList @@silentArgs -Verb RunAs -Wait -PassThru
                    @@exitCode = @@proc.ExitCode
                    Write-UpdateLog "Hasil EXE silent exit code: @@exitCode"
                    if (@@exitCode -ne 0 -and @@exitCode -ne 3010 -and @@exitCode -ne 1223) {
                        Write-UpdateLog "Fallback ke EXE elevated interaktif..."
                        @@proc2 = Start-Process -FilePath @@installerPath -Verb RunAs -Wait -PassThru
                        @@exitCode = @@proc2.ExitCode
                        Write-UpdateLog "Hasil EXE interaktif exit code: @@exitCode"
                    }
                }
            } catch {
                Write-UpdateLog "Gagal menjalankan installer: @@(@@_.Exception.Message)"
            }

            if (@@exitCode -eq 0 -or @@exitCode -eq 3010 -or @@exitCode -eq 1641) {
                Remove-Item -LiteralPath @@installerPath -Force -ErrorAction SilentlyContinue
                Write-UpdateLog "Pembaruan selesai (exitCode=@@exitCode). Membuka ulang: @@relaunchExe"
                if (-not [string]::IsNullOrWhiteSpace(@@relaunchExe) -and (Test-Path -LiteralPath @@relaunchExe)) {
                    Start-Process -FilePath @@relaunchExe -WorkingDirectory (Split-Path -Parent @@relaunchExe)
                }
            } else {
                Write-UpdateLog "Pembaruan tidak selesai atau dibatalkan (exitCode=@@exitCode)."
            }

            Remove-Item -LiteralPath @@PSCommandPath -Force -ErrorAction SilentlyContinue
            """.trimIndent().replace("@@", "$"),
        )
    }

    scriptFile.writeText(scriptContent, Charsets.UTF_8)
    DesktopLog.debug("Install", "Meluncurkan skrip self-update PowerShell: ${scriptFile.absolutePath}")
    ProcessBuilder(
        "powershell.exe",
        "-NoProfile",
        "-NonInteractive",
        "-WindowStyle",
        "Hidden",
        "-ExecutionPolicy",
        "Bypass",
        "-File",
        scriptFile.absolutePath,
    )
        .directory(File(System.getProperty("java.io.tmpdir")))
        .redirectInput(ProcessBuilder.Redirect.from(File("NUL")))
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
    true
} catch (t: Throwable) {
    DesktopLog.error("Install", "Gagal meluncurkan skrip self-update Windows", t)
    false
}

actual fun installApp(
    request: InstallRequest,
    onProgress: (Float) -> Unit,
    shouldCancel: () -> Boolean,
    onResult: (Boolean, String) -> Unit,
) {
    val safeName = safeFileName(request.fileName)
    val ext = safeName.substringAfterLast('.', "").lowercase()

    // Tolak jika file berupa JAR atau bukan installer native resmi
    if (ext == "jar" || safeName.endsWith(".jar", true)) {
        onResult(
            false,
            "File .jar tidak didukung. ${BuildConfig.APP_NAME} hanya memasang installer native platform (.msi, .exe, .dmg, .pkg, .deb, .rpm)."
        )
        return
    }

    if (ext !in NATIVE_EXTENSIONS) {
        onResult(
            false,
            "Ekstensi file '$ext' tidak didukung. Hanya installer native (.msi, .exe, .dmg, .pkg, .deb, .rpm) yang didukung."
        )
        return
    }

    DesktopLog.debug("Install", "Mulai unduh/pasang: ${request.url} → $safeName")
    Thread {
        var connection: HttpURLConnection? = null
        try {
            val installer = File(downloadDir(), safeName)
            val reusable = (request.filePath?.let(::File) ?: installer)
                .takeIf { it.isFile && it.length() > 1024 }

            val target = if (reusable != null && checksumMatches(request.url, reusable)) {
                DesktopLog.debug("Install", "Menggunakan file installer yang sudah ada di disk: ${reusable.absolutePath}")
                EventQueue.invokeLater { onProgress(1f) }
                reusable
            } else {
                val temp = File(downloadDir(), "$safeName.part")
                connection = URI(request.url).toURL().openConnection() as HttpURLConnection
                connection.instanceFollowRedirects = true
                connection.connectTimeout = 10000
                connection.readTimeout = 30000
                val code = connection.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code")
                }
                connection.inputStream.use { input ->
                    FileOutputStream(temp).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        var read: Int
                        var written = 0L
                        val total = connection.contentLengthLong
                        while (input.read(buffer).also { read = it } != -1) {
                            if (shouldCancel()) {
                                temp.delete()
                                EventQueue.invokeLater { onResult(false, "Dibatalkan") }
                                return@Thread
                            }
                            output.write(buffer, 0, read)
                            written += read
                            if (total > 0) {
                                val p = (written.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                EventQueue.invokeLater { onProgress(p) }
                            } else {
                                // Jika ukuran tidak dilaporkan server (chunked), tampilkan progres dinamis agar UI aktif
                                val mb = written / (1024 * 1024f)
                                val p = (mb / (mb + 10f)).coerceIn(0.05f, 0.95f)
                                EventQueue.invokeLater { onProgress(p) }
                            }
                        }
                    }
                }
                if (temp.length() < 1024) throw IllegalStateException("File installer kosong atau rusak")
                Files.move(temp.toPath(), installer.toPath(), StandardCopyOption.REPLACE_EXISTING)
                if (!checksumMatches(request.url, installer)) {
                    installer.delete()
                    throw IllegalStateException("Checksum SHA-256 tidak cocok — unduhan dibatalkan")
                }
                installer
            }

            DesktopLog.debug("Install", "Berkas installer siap: ${target.absolutePath} (${target.length()} byte)")

            // Hentikan proses lama aplikasi target jika sedang berjalan (kecuali self-update launcher)
            if (!request.restartAfterInstall) {
                val targetAppName = request.appName ?: safeName.substringBefore('-').substringBefore('.')
                terminateAppProcesses(null, null, targetAppName)
            }

            val os = System.getProperty("os.name").lowercase()
            // Jika ini pembaruan mandiri launcher sendiri (self-update) di Windows:
            // Proses launcher yang sedang berjalan mengunci berkas .cfg dan runtime di C:\Program Files\.
            // Jalankan skrip PowerShell tersembunyi yang menunggu proses ini keluar, meminta elevasi UAC untuk installer,
            // lalu membuka ulang launcher versi terbaru.
            if (request.restartAfterInstall && os.contains("win")) {
                if (launchWindowsSelfUpdate(target)) {
                    EventQueue.invokeLater {
                        onResult(true, "Memasang pembaruan launcher... Aplikasi akan dimulai ulang.")
                    }
                    Thread {
                        Thread.sleep(600)
                        kotlin.system.exitProcess(0)
                    }.start()
                } else {
                    EventQueue.invokeLater {
                        onResult(false, "Gagal memulai pembaruan otomatis. Jalankan installer dari ${target.absolutePath}")
                    }
                }
                return@Thread
            }

            // Jalankan installer native (.msi/.exe/.deb/.rpm/.dmg/.pkg/.apk)
            val launch = openNativeInstaller(target)
            invalidateNativeRegistryCache()
            DesktopLog.debug("Install", "Hasil peluncuran installer ${target.name}: $launch")

            when (launch) {
                InstallerLaunch.SILENT -> {
                    recordInstalled(request.registryKey, request.version)
                    // Berkas installer telah terpasang secara silent, hapus untuk menghemat ruang disk
                    runCatching { target.delete() }
                    EventQueue.invokeLater {
                        onResult(
                            true,
                            if (request.restartAfterInstall) {
                                "Pembaruan ${target.name} berhasil dipasang — restart launcher untuk menerapkannya"
                            } else {
                                "${target.name} berhasil dipasang"
                            },
                        )
                    }
                }

                InstallerLaunch.MANUAL -> {
                    recordInstalled(request.registryKey, request.version)
                    EventQueue.invokeLater {
                        onResult(
                            true,
                            "Installer ${target.name} dibuka — ikuti konfirmasi pemasangan hingga selesai",
                        )
                    }
                }

                InstallerLaunch.FAILED -> EventQueue.invokeLater {
                    onResult(false, "Gagal membuka installer ${target.name} — jalankan file dari ~/.nyawit-launcher/downloads/")
                }
            }
        } catch (t: Throwable) {
            DesktopLog.error("Install", "Gagal mengunduh/memasang ${request.fileName}", t)
            EventQueue.invokeLater { onResult(false, "Gagal membuka installer: ${t.message ?: "unknown"}") }
        } finally {
            connection?.disconnect()
        }
    }.start()
}

actual fun canInstallPackages(platformContext: Any?): Boolean = true
actual fun openInstallPermissionSettings(platformContext: Any?): Boolean = false

actual fun cleanupDownloadedFiles(platformContext: Any?) {
    try {
        val dir = downloadDir()
        val files = dir.listFiles() ?: return
        val now = System.currentTimeMillis()
        for (file in files) {
            // Hapus file part yang usang (> 30 menit)
            if (file.name.endsWith(".part") && (now - file.lastModified() > 30 * 60 * 1000L)) {
                file.delete()
                continue
            }
            // Hapus installer launcher versi lama
            val nameLower = file.name.lowercase()
            if (nameLower.contains("nyawit-launcher") || nameLower.contains("nyawitlauncher")) {
                if (!nameLower.contains(BuildConfig.VERSION.lowercase())) {
                    file.delete()
                }
            }
        }
    } catch (_: Throwable) {}
}

actual fun getDownloadedFilesSize(platformContext: Any?): Long {
    return try {
        val dir = downloadDir()
        val files = dir.listFiles() ?: return 0L
        files.sumOf { if (it.isFile) it.length() else 0L }
    } catch (_: Throwable) {
        0L
    }
}

actual fun clearAllDownloadedFiles(platformContext: Any?): Long {
    return try {
        val dir = downloadDir()
        val files = dir.listFiles() ?: return 0L
        var totalDeleted = 0L
        for (file in files) {
            if (file.isFile) {
                val len = file.length()
                if (file.delete()) {
                    totalDeleted += len
                }
            }
        }
        totalDeleted
    } catch (_: Throwable) {
        0L
    }
}

fun cleanupDownloadedInstallersForApp(displayName: String, packageName: String) {
    runCatching {
        val dir = downloadDir()
        val nameClean = displayName.lowercase().replace(Regex("[^a-z0-9]"), "")
        val pkgClean = packageName.substringAfterLast('.').lowercase().replace(Regex("[^a-z0-9]"), "")
        dir.listFiles()?.filter { file ->
            val f = file.name.lowercase().replace(Regex("[^a-z0-9]"), "")
            (nameClean.isNotBlank() && f.contains(nameClean)) || (pkgClean.isNotBlank() && f.contains(pkgClean))
        }?.forEach { it.delete() }
    }
}
