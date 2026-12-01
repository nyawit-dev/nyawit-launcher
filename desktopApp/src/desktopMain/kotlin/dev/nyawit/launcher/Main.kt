package dev.nyawit.launcher

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.nyawit.launcher.core.platform.readLauncherSettings
import org.jetbrains.skia.Image
import java.awt.Dimension

private fun windowIcon() =
    object {}.javaClass.classLoader.getResourceAsStream("nyawit.png")?.use { it.readBytes() }
        ?.let { Image.makeFromEncoded(it).toComposeImageBitmap() }
        ?.let { BitmapPainter(it) }

fun main() = application {
    val icon = remember { windowIcon() }
    var isVisible by remember { mutableStateOf(true) }
    val windowState = rememberWindowState(width = 1120.dp, height = 740.dp)

    fun handleClose(minimizeToTray: Boolean) {
        if (minimizeToTray && icon != null) {
            isVisible = false
        } else {
            exitApplication()
        }
    }

    // Integrasi System Tray (Windows / Linux taskbar notification area)
    if (icon != null) {
        Tray(
            icon = icon,
            tooltip = BuildConfig.APP_NAME,
            onAction = {
                isVisible = true
                windowState.isMinimized = false
            },
            menu = {
                Item(
                    text = "Buka ${BuildConfig.APP_NAME}",
                    onClick = {
                        isVisible = true
                        windowState.isMinimized = false
                    },
                )
                Separator()
                Item(
                    text = "Keluar",
                    onClick = ::exitApplication,
                )
            },
        )
    }

    Window(
        onCloseRequest = {
            val raw = readLauncherSettings(null)
            val minimizeToTray = raw == null || !raw.contains("\"minimizeToTray\":false")
            handleClose(minimizeToTray)
        },
        visible = isVisible,
        state = windowState,
        undecorated = true,
        resizable = true,
        icon = icon,
    ) {
        LaunchedEffect(window) {
            window.title = BuildConfig.APP_NAME
            window.minimumSize = Dimension(MIN_WINDOW_WIDTH_PX, MIN_WINDOW_HEIGHT_PX)
            updateTaskbarSafeMaximizedBounds(window)
        }

        LauncherApp(
            windowChrome = { content ->
                DesktopWindowFrame(
                    windowState = windowState,
                    icon = icon,
                    hasTrayIcon = icon != null,
                    onCloseRequest = ::handleClose,
                    content = content,
                )
            },
        )
    }
}
