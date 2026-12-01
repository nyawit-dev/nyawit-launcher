package dev.nyawit.launcher.feature.install

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import dev.nyawit.launcher.core.platform.resolvePackage

actual fun uninstallApp(
    packageName: String,
    displayName: String,
    platformContext: Any?,
    onResult: (Boolean, String) -> Unit,
) {
    val context = platformContext as? Context
    val main = Handler(Looper.getMainLooper())
    if (context == null) {
        main.post { onResult(false, "Konteks Android tidak tersedia") }
        return
    }
    val targetPackage = resolvePackage(packageName, displayName, context) ?: packageName
    val packageUri = Uri.fromParts("package", targetPackage, null)
    val needsNewTaskFlag = context !is Activity

    fun Intent.prepareFlags() = apply {
        if (needsNewTaskFlag) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    main.post {
        try {
            val candidates = listOf(
                Intent(Intent.ACTION_DELETE, packageUri).prepareFlags(),
                @Suppress("DEPRECATION")
                Intent(Intent.ACTION_UNINSTALL_PACKAGE, packageUri).apply {
                    putExtra(Intent.EXTRA_RETURN_RESULT, false)
                    prepareFlags()
                },
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri).prepareFlags(),
            )

            var launched = false
            for (candidate in candidates) {
                try {
                    context.startActivity(candidate)
                    launched = true
                    break
                } catch (_: ActivityNotFoundException) {
                    // Coba fallback berikutnya
                }
            }

            if (launched) {
                onResult(true, "Konfirmasi penghapusan $displayName ditampilkan")
            } else {
                onResult(false, "Tidak ada penangan penghapusan aplikasi di perangkat ini")
            }
        } catch (t: Throwable) {
            onResult(false, "Gagal membuka penghapusan: ${t.message ?: "unknown"}")
        }
    }
}
