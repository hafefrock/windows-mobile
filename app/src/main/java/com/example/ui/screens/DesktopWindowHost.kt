package com.example.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.data.ActiveWindow
import com.example.data.DesktopWindowState
import com.example.data.WindowSnapMode
import com.example.ui.components.DesktopWindowControls
import com.example.ui.components.LocalDesktopWindowControls
import kotlin.math.roundToInt

/**
 * Full Windows 11-style multi-window desktop host used exclusively in landscape mode.
 * Supports simultaneous open windows, z-order focus, drag-to-move, minimize/restore,
 * edge-to-edge maximize, and 50/50 side-by-side Snap Left / Snap Right layouts.
 */
@Composable
fun DesktopWindowHost(
    openWindows: List<DesktopWindowState>,
    focusedWindow: ActiveWindow,
    onFocusWindow: (ActiveWindow) -> Unit,
    onMinimizeWindow: (ActiveWindow) -> Unit,
    onToggleMaximizeWindow: (ActiveWindow) -> Unit,
    onSnapWindow: (ActiveWindow, WindowSnapMode) -> Unit,
    onMoveWindowBy: (ActiveWindow, Float, Float, Float, Float) -> Unit,
    modifier: Modifier = Modifier,
    windowContent: @Composable (ActiveWindow) -> Unit
) {
    val density = LocalDensity.current
    val visibleWindows = openWindows
        .filter { !it.isMinimized }
        .sortedBy { it.zIndex }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val workWidthDp = maxWidth
        val workHeightDp = maxHeight
        val workWidthPx = with(density) { workWidthDp.toPx() }
        val workHeightPx = with(density) { workHeightDp.toPx() }

        visibleWindows.forEachIndexed { idx, winState ->
            key(winState.window) {
                val isFocused = winState.window == focusedWindow

                val floatingW = (workWidthDp * 0.72f)
                    .coerceIn(360.dp, 760.dp)
                    .coerceAtMost((workWidthDp - 16.dp).coerceAtLeast(240.dp))
                val floatingH = (workHeightDp * 0.86f)
                    .coerceIn(220.dp, 590.dp)
                    .coerceAtMost((workHeightDp - 10.dp).coerceAtLeast(180.dp))

                val splitGap = 4.dp
                val halfW = ((workWidthDp - splitGap * 3) / 2f).coerceAtLeast(180.dp)
                val fullSplitH = (workHeightDp - splitGap * 2).coerceAtLeast(180.dp)

                val floatingWPx = with(density) { floatingW.toPx() }
                val floatingHPx = with(density) { floatingH.toPx() }
                val maxAbsX = ((workWidthPx - floatingWPx) / 2f).coerceAtLeast(0f)
                val maxAbsY = ((workHeightPx - floatingHPx) / 2f).coerceAtLeast(0f)

                val controls = DesktopWindowControls(
                    isDesktopMode = true,
                    isFocused = isFocused,
                    snapMode = winState.snapMode,
                    onFocus = { onFocusWindow(winState.window) },
                    onMinimize = { onMinimizeWindow(winState.window) },
                    onToggleMaximize = { onToggleMaximizeWindow(winState.window) },
                    onSnapLeft = { onSnapWindow(winState.window, WindowSnapMode.SNAP_LEFT) },
                    onSnapRight = { onSnapWindow(winState.window, WindowSnapMode.SNAP_RIGHT) },
                    onDragDelta = { delta ->
                        onMoveWindowBy(winState.window, delta.x, delta.y, maxAbsX, maxAbsY)
                    }
                )

                val frameModifier = when (winState.snapMode) {
                    WindowSnapMode.MAXIMIZED -> Modifier
                        .fillMaxSize()
                        .zIndex(idx.toFloat() + 1f)

                    WindowSnapMode.SNAP_LEFT -> Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = splitGap, y = 0.dp)
                        .width(halfW)
                        .height(fullSplitH)
                        .zIndex(idx.toFloat() + 1f)

                    WindowSnapMode.SNAP_RIGHT -> Modifier
                        .align(Alignment.CenterEnd)
                        .offset(x = -splitGap, y = 0.dp)
                        .width(halfW)
                        .height(fullSplitH)
                        .zIndex(idx.toFloat() + 1f)

                    WindowSnapMode.FLOATING -> Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                x = winState.offsetX.coerceIn(-maxAbsX, maxAbsX).roundToInt(),
                                y = winState.offsetY.coerceIn(-maxAbsY, maxAbsY).roundToInt()
                            )
                        }
                        .width(floatingW)
                        .height(floatingH)
                        .zIndex(idx.toFloat() + 1f)
                }

                Box(modifier = frameModifier) {
                    CompositionLocalProvider(LocalDesktopWindowControls provides controls) {
                        windowContent(winState.window)
                    }
                }
            }
        }

        // Jendela aplikasi Linux (display server Wayland, Phase 6 Tahap 2).
        LinuxSeamlessWindows(
            workWidth = workWidthDp,
            workHeight = workHeightDp,
            focusedAndroidWindow = focusedWindow
        )
    }
}
