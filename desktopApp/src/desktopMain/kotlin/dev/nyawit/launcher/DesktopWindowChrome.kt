package dev.nyawit.launcher

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import dev.nyawit.launcher.core.platform.LocalSettingsController
import dev.nyawit.launcher.core.ui.AppLanguage
import dev.nyawit.launcher.core.ui.ComicHalftonePattern
import dev.nyawit.launcher.core.ui.ComicSound
import dev.nyawit.launcher.core.ui.ComicSoundPlayer
import dev.nyawit.launcher.core.ui.LocalLanguageController
import dev.nyawit.launcher.feature.catalog.ui.BrandMark
import dev.nyawit.launcher.theme.LocalNyawitColors
import dev.nyawit.launcher.theme.NyawitType
import java.awt.Cursor
import java.awt.Frame
import java.awt.MouseInfo
import java.awt.Rectangle
import java.awt.Toolkit
import kotlin.math.abs

internal const val MIN_WINDOW_WIDTH_PX = 720
internal const val MIN_WINDOW_HEIGHT_PX = 520

/**
 * Mengatur batas maximize jendela undecorated agar tidak menutupi taskbar sistem (Windows/Linux).
 */
internal fun updateTaskbarSafeMaximizedBounds(window: Frame) {
    val gc = window.graphicsConfiguration ?: return
    val bounds = gc.bounds
    val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
    window.maximizedBounds = Rectangle(
        bounds.x + insets.left,
        bounds.y + insets.top,
        (bounds.width - insets.left - insets.right).coerceAtLeast(MIN_WINDOW_WIDTH_PX),
        (bounds.height - insets.top - insets.bottom).coerceAtLeast(MIN_WINDOW_HEIGHT_PX),
    )
}

/**
 * Kerangka jendela kustom untuk desktop (undecorated window):
 * - Outer border bergaya komik saat floating (hilang saat maximized agar rapat ke tepi layar)
 * - Custom title bar tanpa judul OS bawaan, lengkap dengan tombol Minimize, Maximize/Restore, dan Close
 * - Edge & corner resize handles saat floating
 */
@Composable
internal fun FrameWindowScope.DesktopWindowFrame(
    windowState: WindowState,
    icon: Painter?,
    hasTrayIcon: Boolean,
    onCloseRequest: (minimizeToTray: Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val c = LocalNyawitColors.current
    val settingsController = LocalSettingsController.current
    val isMaximized = windowState.placement == WindowPlacement.Maximized

    val toggleMaximize: () -> Unit = {
        updateTaskbarSafeMaximizedBounds(window)
        windowState.placement = if (isMaximized) {
            WindowPlacement.Floating
        } else {
            WindowPlacement.Maximized
        }
    }

    val outerBorderModifier = if (isMaximized) {
        Modifier
    } else {
        Modifier.border(
            width = 1.5.dp,
            color = if (c.isDark) c.BorderHighlight else c.ComicInk,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.Background)
            .then(outerBorderModifier),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            DesktopTitleBar(
                isMaximized = isMaximized,
                minimizeToTray = settingsController.minimizeToTray && hasTrayIcon,
                onMinimize = { windowState.isMinimized = true },
                onToggleMaximize = toggleMaximize,
                onClose = { onCloseRequest(settingsController.minimizeToTray) },
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                content()
            }
        }

        if (!isMaximized) {
            WindowResizeHandles(window = window)
        }
    }
}

@Composable
private fun FrameWindowScope.DesktopTitleBar(
    isMaximized: Boolean,
    minimizeToTray: Boolean,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
) {
    val c = LocalNyawitColors.current
    val isIndonesian = LocalLanguageController.current.language == AppLanguage.ID

    val minimizeLabel = if (isIndonesian) "Perkecil" else "Minimize"
    val maximizeLabel = when {
        isMaximized && isIndonesian -> "Pulihkan ukuran"
        isMaximized -> "Restore down"
        isIndonesian -> "Perbesar"
        else -> "Maximize"
    }
    val closeLabel = when {
        minimizeToTray && isIndonesian -> "Sembunyikan ke Tray"
        minimizeToTray -> "Hide to Tray"
        isIndonesian -> "Tutup"
        else -> "Close"
    }

    var lastPressMillis by remember { mutableLongStateOf(0L) }
    var lastPressX by remember { mutableStateOf(0f) }
    var lastPressY by remember { mutableStateOf(0f) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .background(c.Surface),
        ) {
            // Tekstur halftone halus selaras dengan AppSidebar & CatalogScreen
            ComicHalftonePattern(
                modifier = Modifier.matchParentSize(),
                dotColor = if (c.isDark) Color.White.copy(alpha = 0.03f) else Color.Black.copy(alpha = 0.025f),
                dotRadius = 1.1f,
                spacing = 18f,
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 10.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Area draggable utama (kiri + tengah) sekaligus mendukung double-click maximize
                WindowDraggableArea(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pointerInput(isMaximized) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (
                                        event.type == PointerEventType.Press &&
                                        event.buttons.isPrimaryPressed
                                    ) {
                                        val change = event.changes.firstOrNull() ?: continue
                                        val now = System.currentTimeMillis()
                                        val dx = abs(change.position.x - lastPressX)
                                        val dy = abs(change.position.y - lastPressY)
                                        if (now - lastPressMillis <= 350L && dx <= 6f && dy <= 6f) {
                                            lastPressMillis = 0L
                                            onToggleMaximize()
                                        } else {
                                            lastPressMillis = now
                                            lastPressX = change.position.x
                                            lastPressY = change.position.y
                                        }
                                    }
                                }
                            }
                        },
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BrandMark(size = 24)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = BuildConfig.APP_NAME.uppercase(),
                            style = NyawitType.Caption.copy(
                                fontSize = 12.sp,
                                letterSpacing = 1.2.sp,
                            ),
                            color = c.Text,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                // Kelompok tombol kontrol jendela kustom (Minimize, Maximize/Restore, Close)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WindowControlButton(
                        kind = WindowControlKind.MINIMIZE,
                        label = minimizeLabel,
                        isMaximized = isMaximized,
                        onClick = onMinimize,
                    )
                    WindowControlButton(
                        kind = WindowControlKind.MAXIMIZE,
                        label = maximizeLabel,
                        isMaximized = isMaximized,
                        onClick = onToggleMaximize,
                    )
                    WindowControlButton(
                        kind = WindowControlKind.CLOSE,
                        label = closeLabel,
                        isMaximized = isMaximized,
                        onClick = onClose,
                    )
                }
            }
        }

        // Garis tinta ganda horizontal selaras dengan spine AppSidebar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(if (c.isDark) Color(0xFF334155) else Color(0xFF0F172A)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(if (c.isDark) c.Primary.copy(alpha = 0.22f) else c.Border),
        )
    }
}

private enum class WindowControlKind {
    MINIMIZE,
    MAXIMIZE,
    CLOSE,
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WindowControlButton(
    kind: WindowControlKind,
    label: String,
    isMaximized: Boolean,
    onClick: () -> Unit,
) {
    val c = LocalNyawitColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    var isFocused by remember { mutableStateOf(false) }

    val isActive = isHovered || isFocused
    val isClose = kind == WindowControlKind.CLOSE

    // Crimson kontras tinggi (>= 5.2:1 dengan putih) saat tombol Tutup di-hover/fokus
    val closeHighlightBg = Color(0xFFD92638)

    val targetBg = when {
        isClose && (isActive || isPressed) -> closeHighlightBg
        isActive || isPressed -> c.SurfaceHighlight
        else -> c.SurfaceRaised
    }
    val targetGlyph = when {
        isClose && (isActive || isPressed) -> Color.White
        isClose && !isActive -> c.Text
        isActive -> if (c.isDark) c.Primary else c.Text
        else -> c.Text
    }
    val targetBorder = when {
        isClose && (isActive || isPressed) -> if (c.isDark) Color(0xFFFF8A95) else Color(0xFF0F172A)
        isFocused || isHovered -> c.Primary
        else -> c.ComicInk
    }

    val containerBg by animateColorAsState(targetBg, animationSpec = tween(100))
    val glyphColor by animateColorAsState(targetGlyph, animationSpec = tween(100))
    val borderColor by animateColorAsState(targetBorder, animationSpec = tween(100))

    val shadowOffset = 1.5.dp
    val targetPush = when {
        isPressed -> shadowOffset
        isActive -> (-0.5).dp
        else -> 0.dp
    }
    val currentPush by animateDpAsState(targetPush, animationSpec = tween(65))
    val shape = RoundedCornerShape(6.dp)

    TooltipArea(
        tooltip = {
            Box(
                modifier = Modifier
                    .background(c.SurfaceRaised, RoundedCornerShape(6.dp))
                    .border(1.5.dp, c.ComicInk, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = label,
                    style = NyawitType.Caption,
                    color = c.Text,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        delayMillis = 450,
        tooltipPlacement = TooltipPlacement.ComponentRect(
            anchor = Alignment.BottomCenter,
            alignment = Alignment.BottomCenter,
            offset = DpOffset(0.dp, 6.dp),
        ),
    ) {
        Box(
            modifier = Modifier
                .padding(end = shadowOffset, bottom = shadowOffset)
                .size(width = 34.dp, height = 26.dp),
        ) {
            // Hard comic offset shadow
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .offset(x = shadowOffset, y = shadowOffset)
                    .background(c.ComicShadow, shape)
                    .border(
                        width = 1.dp,
                        color = if (isFocused) c.Primary else c.ComicShadowRim,
                        shape = shape,
                    ),
            )

            // Keycap utama
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .offset(x = currentPush, y = currentPush)
                    .clip(shape)
                    .background(containerBg, shape)
                    .border(
                        width = if (isFocused) 2.dp else 1.5.dp,
                        color = borderColor,
                        shape = shape,
                    )
                    .pointerHoverIcon(PointerIcon.Hand)
                    .onFocusChanged { state -> isFocused = state.isFocused || state.hasFocus }
                    .semantics {
                        contentDescription = label
                        role = Role.Button
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = {
                            ComicSoundPlayer.play(ComicSound.CLICK)
                            onClick()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                WindowControlGlyph(
                    kind = kind,
                    isMaximized = isMaximized,
                    color = glyphColor,
                )
            }
        }
    }
}

@Composable
private fun WindowControlGlyph(
    kind: WindowControlKind,
    isMaximized: Boolean,
    color: Color,
) {
    Canvas(modifier = Modifier.size(11.dp)) {
        val strokePx = 1.8.dp.toPx()
        when (kind) {
            WindowControlKind.MINIMIZE -> {
                val y = size.height * 0.72f
                drawLine(
                    color = color,
                    start = Offset(0.5.dp.toPx(), y),
                    end = Offset(size.width - 0.5.dp.toPx(), y),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Square,
                )
            }

            WindowControlKind.MAXIMIZE -> {
                if (isMaximized) {
                    // Ikon restore: dua persegi tumpang tindih
                    val inset = 2.2.dp.toPx()
                    val frontSize = Size(size.width - inset, size.height - inset)
                    // Persegi belakang (kanan atas)
                    drawLine(
                        color = color,
                        start = Offset(inset, 0.5.dp.toPx()),
                        end = Offset(size.width - 0.5.dp.toPx(), 0.5.dp.toPx()),
                        strokeWidth = strokePx * 0.85f,
                        cap = StrokeCap.Square,
                    )
                    drawLine(
                        color = color,
                        start = Offset(size.width - 0.5.dp.toPx(), 0.5.dp.toPx()),
                        end = Offset(size.width - 0.5.dp.toPx(), size.height - inset),
                        strokeWidth = strokePx * 0.85f,
                        cap = StrokeCap.Square,
                    )
                    // Persegi depan (kiri bawah)
                    drawRect(
                        color = color,
                        topLeft = Offset(0.5.dp.toPx(), inset),
                        size = Size(frontSize.width - 0.5.dp.toPx(), frontSize.height - 0.5.dp.toPx()),
                        style = Stroke(width = strokePx * 0.9f, join = StrokeJoin.Miter),
                    )
                } else {
                    val pad = 0.8.dp.toPx()
                    drawRect(
                        color = color,
                        topLeft = Offset(pad, pad),
                        size = Size(size.width - pad * 2, size.height - pad * 2),
                        style = Stroke(width = strokePx, join = StrokeJoin.Miter),
                    )
                }
            }

            WindowControlKind.CLOSE -> {
                val pad = 1.dp.toPx()
                drawLine(
                    color = color,
                    start = Offset(pad, pad),
                    end = Offset(size.width - pad, size.height - pad),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Square,
                )
                drawLine(
                    color = color,
                    start = Offset(size.width - pad, pad),
                    end = Offset(pad, size.height - pad),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Square,
                )
            }
        }
    }
}

private enum class ResizeEdge(val awtCursor: Int) {
    LEFT(Cursor.W_RESIZE_CURSOR),
    RIGHT(Cursor.E_RESIZE_CURSOR),
    TOP(Cursor.N_RESIZE_CURSOR),
    BOTTOM(Cursor.S_RESIZE_CURSOR),
    TOP_LEFT(Cursor.NW_RESIZE_CURSOR),
    TOP_RIGHT(Cursor.NE_RESIZE_CURSOR),
    BOTTOM_LEFT(Cursor.SW_RESIZE_CURSOR),
    BOTTOM_RIGHT(Cursor.SE_RESIZE_CURSOR),
}

/**
 * Handle resize tipis di keempat sisi & sudut agar jendela undecorated tetap dapat
 * diubah ukurannya secara mulus menggunakan koordinat layar AWT.
 */
@Composable
private fun BoxScope.WindowResizeHandles(
    window: Frame,
    edgeThickness: Dp = 4.dp,
    cornerSize: Dp = 6.dp,
) {
    // Sisi horizontal & vertikal
    ResizeHandle(
        window = window,
        edge = ResizeEdge.TOP,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(horizontal = cornerSize)
            .height(edgeThickness),
    )
    ResizeHandle(
        window = window,
        edge = ResizeEdge.BOTTOM,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = cornerSize)
            .height(edgeThickness),
    )
    ResizeHandle(
        window = window,
        edge = ResizeEdge.LEFT,
        modifier = Modifier
            .align(Alignment.CenterStart)
            .fillMaxHeight()
            .padding(vertical = cornerSize)
            .width(edgeThickness),
    )
    ResizeHandle(
        window = window,
        edge = ResizeEdge.RIGHT,
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .padding(vertical = cornerSize)
            .width(edgeThickness),
    )

    // Empat sudut
    ResizeHandle(
        window = window,
        edge = ResizeEdge.TOP_LEFT,
        modifier = Modifier.align(Alignment.TopStart).size(cornerSize),
    )
    ResizeHandle(
        window = window,
        edge = ResizeEdge.TOP_RIGHT,
        modifier = Modifier.align(Alignment.TopEnd).size(cornerSize),
    )
    ResizeHandle(
        window = window,
        edge = ResizeEdge.BOTTOM_LEFT,
        modifier = Modifier.align(Alignment.BottomStart).size(cornerSize),
    )
    ResizeHandle(
        window = window,
        edge = ResizeEdge.BOTTOM_RIGHT,
        modifier = Modifier.align(Alignment.BottomEnd).size(cornerSize),
    )
}

@Composable
private fun ResizeHandle(
    window: Frame,
    edge: ResizeEdge,
    modifier: Modifier,
) {
    val pointerIcon = remember(edge) { PointerIcon(Cursor.getPredefinedCursor(edge.awtCursor)) }
    Box(
        modifier = modifier
            .pointerHoverIcon(pointerIcon)
            .pointerInput(edge, window) {
                var startMouseX = 0
                var startMouseY = 0
                var startBounds = Rectangle()

                detectDragGestures(
                    onDragStart = {
                        val pointer = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                        startMouseX = pointer.x
                        startMouseY = pointer.y
                        startBounds = Rectangle(window.bounds)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val pointer = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                        val dx = pointer.x - startMouseX
                        val dy = pointer.y - startMouseY

                        var newX = startBounds.x
                        var newY = startBounds.y
                        var newW = startBounds.width
                        var newH = startBounds.height

                        val minW = window.minimumSize?.width?.coerceAtLeast(MIN_WINDOW_WIDTH_PX) ?: MIN_WINDOW_WIDTH_PX
                        val minH = window.minimumSize?.height?.coerceAtLeast(MIN_WINDOW_HEIGHT_PX) ?: MIN_WINDOW_HEIGHT_PX

                        when (edge) {
                            ResizeEdge.RIGHT, ResizeEdge.TOP_RIGHT, ResizeEdge.BOTTOM_RIGHT -> {
                                newW = (startBounds.width + dx).coerceAtLeast(minW)
                            }
                            ResizeEdge.LEFT, ResizeEdge.TOP_LEFT, ResizeEdge.BOTTOM_LEFT -> {
                                val clampedW = (startBounds.width - dx).coerceAtLeast(minW)
                                newX = startBounds.x + (startBounds.width - clampedW)
                                newW = clampedW
                            }
                            else -> Unit
                        }

                        when (edge) {
                            ResizeEdge.BOTTOM, ResizeEdge.BOTTOM_LEFT, ResizeEdge.BOTTOM_RIGHT -> {
                                newH = (startBounds.height + dy).coerceAtLeast(minH)
                            }
                            ResizeEdge.TOP, ResizeEdge.TOP_LEFT, ResizeEdge.TOP_RIGHT -> {
                                val clampedH = (startBounds.height - dy).coerceAtLeast(minH)
                                newY = startBounds.y + (startBounds.height - clampedH)
                                newH = clampedH
                            }
                            else -> Unit
                        }

                        window.setBounds(newX, newY, newW, newH)
                    },
                )
            },
    )
}
