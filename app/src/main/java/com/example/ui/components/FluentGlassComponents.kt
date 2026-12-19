package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.InstalledApp
import com.example.ui.theme.FluentDanger
import com.example.ui.theme.FluentWindowBlue
import com.example.ui.theme.FluentWindowCyan
import com.example.ui.theme.LocalFluentTokens

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import com.example.data.WindowSnapMode

data class DesktopWindowControls(
    val isDesktopMode: Boolean = false,
    val isFocused: Boolean = true,
    val snapMode: WindowSnapMode = WindowSnapMode.FLOATING,
    val onFocus: () -> Unit = {},
    val onMinimize: () -> Unit = {},
    val onToggleMaximize: () -> Unit = {},
    val onSnapLeft: () -> Unit = {},
    val onSnapRight: () -> Unit = {},
    val onDragDelta: (Offset) -> Unit = {}
)

val LocalDesktopWindowControls = compositionLocalOf { DesktopWindowControls() }

@Composable
fun Modifier.fluentWindowSize(
    portraitMaxWidth: Dp,
    portraitMaxHeight: Dp,
    portraitMinHeight: Dp? = null
): Modifier {
    val controls = LocalDesktopWindowControls.current
    return if (controls.isDesktopMode) {
        this.fillMaxSize()
    } else {
        val base = this
            .widthIn(max = portraitMaxWidth)
            .fillMaxWidth()
        if (portraitMinHeight != null) {
            base.heightIn(min = portraitMinHeight, max = portraitMaxHeight)
        } else {
            base.heightIn(max = portraitMaxHeight)
        }
    }
}

@Composable
fun FluentGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    useTaskbarTone: Boolean = false,
    shadowElevation: Dp = 12.dp,
    isWindowSurface: Boolean = false,
    content: @Composable () -> Unit
) {
    val tokens = LocalFluentTokens.current
    val controls = LocalDesktopWindowControls.current
    val effectiveRadius = when {
        isWindowSurface && controls.isDesktopMode && controls.snapMode == WindowSnapMode.MAXIMIZED -> 0.dp
        isWindowSurface && controls.isDesktopMode -> 12.dp
        else -> cornerRadius
    }
    val effectiveShadow = when {
        isWindowSurface && controls.isDesktopMode && controls.snapMode == WindowSnapMode.MAXIMIZED -> 0.dp
        isWindowSurface && controls.isDesktopMode && !controls.isFocused -> 8.dp
        else -> shadowElevation
    }
    val borderColor = when {
        isWindowSurface && controls.isDesktopMode && controls.isFocused -> tokens.glassBorder.copy(alpha = 0.9f)
        isWindowSurface && controls.isDesktopMode && !controls.isFocused -> tokens.cardBorder.copy(alpha = 0.55f)
        else -> tokens.glassBorder
    }
    val shape = RoundedCornerShape(effectiveRadius)
    val bgColor = if (useTaskbarTone) tokens.taskbarBase else tokens.micaBase
    Surface(
        modifier = modifier
            .shadow(
                elevation = effectiveShadow,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.25f),
                spotColor = Color.Black.copy(alpha = 0.35f)
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (isWindowSurface && controls.isDesktopMode) controls.onFocus()
                }
            ),
        shape = shape,
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        content()
    }
}

@Composable
fun FluentStartLogo(
    modifier: Modifier = Modifier,
    isActive: Boolean = false
) {
    val topStartColor = if (isActive) Color(0xFF7AD8FF) else FluentWindowCyan
    val bottomEndColor = if (isActive) Color(0xFF0091FF) else FluentWindowBlue
    Canvas(modifier = modifier) {
        val gap = size.minDimension * 0.1f
        val tileW = (size.width - gap) / 2f
        val tileH = (size.height - gap) / 2f
        val radius = CornerRadius(size.minDimension * 0.12f, size.minDimension * 0.12f)
        val brush = Brush.linearGradient(
            colors = listOf(topStartColor, Color(0xFF289DF5), bottomEndColor),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        drawRoundRect(brush = brush, topLeft = Offset(0f, 0f), size = Size(tileW, tileH), cornerRadius = radius)
        drawRoundRect(brush = brush, topLeft = Offset(tileW + gap, 0f), size = Size(tileW, tileH), cornerRadius = radius)
        drawRoundRect(brush = brush, topLeft = Offset(0f, tileH + gap), size = Size(tileW, tileH), cornerRadius = radius)
        drawRoundRect(brush = brush, topLeft = Offset(tileW + gap, tileH + gap), size = Size(tileW, tileH), cornerRadius = radius)
        val gloss = Brush.verticalGradient(
            colors = listOf(Color(0x55FFFFFF), Color.Transparent),
            startY = 0f,
            endY = tileH
        )
        drawRoundRect(brush = gloss, topLeft = Offset(0f, 0f), size = Size(tileW, tileH), cornerRadius = radius)
        drawRoundRect(brush = gloss, topLeft = Offset(tileW + gap, 0f), size = Size(tileW, tileH), cornerRadius = radius)
    }
}

@Composable
fun AppIconImage(
    app: InstalledApp,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    if (app.icon != null) {
        Image(
            bitmap = app.icon,
            contentDescription = app.label,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(size * 0.24f)),
            contentScale = ContentScale.Fit
        )
    } else {
        val initials = app.label.take(1).uppercase().ifEmpty { "A" }
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(size * 0.24f))
                .background(
                    Brush.linearGradient(
                        listOf(tokens.accent, tokens.accent.copy(alpha = 0.65f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initials,
                color = tokens.onAccent,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.42f).sp
            )
        }
    }
}

@Composable
fun SystemDesktopGlyph(
    icon: ImageVector,
    tintStart: Color,
    tintEnd: Color,
    size: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(Brush.linearGradient(listOf(tintStart, tintEnd)))
            .padding(size * 0.18f),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(size * 0.56f)
        )
    }
}

@Composable
fun WallpaperLabel(
    text: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 2
) {
    val tokens = LocalFluentTokens.current
    Text(
        text = text,
        modifier = modifier,
        color = tokens.desktopText,
        style = MaterialTheme.typography.labelMedium.copy(
            shadow = Shadow(
                color = tokens.desktopShadow,
                offset = Offset(0f, 1.5f),
                blurRadius = 6f
            )
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center
    )
}

@Composable
fun AppContextMenu(
    expanded: Boolean,
    app: InstalledApp,
    isPinnedTaskbar: Boolean,
    isPinnedStart: Boolean,
    isPinnedDesktop: Boolean,
    onDismiss: () -> Unit,
    onLaunch: () -> Unit,
    onToggleTaskbar: () -> Unit,
    onToggleStart: () -> Unit,
    onToggleDesktop: () -> Unit,
    onAppInfo: () -> Unit,
    onHide: () -> Unit,
    onUninstall: () -> Unit
) {
    val tokens = LocalFluentTokens.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = tokens.micaElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, tokens.glassBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconImage(app = app, size = 28.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "v${app.versionName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.inkSecondary
                )
            }
        }
        HorizontalDivider(color = tokens.cardBorder)
        DropdownMenuItem(
            text = { Text("Buka aplikasi") },
            leadingIcon = { Icon(Icons.Outlined.OpenInNew, contentDescription = null) },
            onClick = {
                onDismiss()
                onLaunch()
            }
        )
        DropdownMenuItem(
            text = { Text(if (isPinnedStart) "Lepas dari Start" else "Sematkan ke Start") },
            leadingIcon = {
                Icon(
                    if (isPinnedStart) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                    contentDescription = null
                )
            },
            onClick = {
                onDismiss()
                onToggleStart()
            }
        )
        DropdownMenuItem(
            text = { Text(if (isPinnedTaskbar) "Lepas dari Taskbar" else "Sematkan ke Taskbar") },
            leadingIcon = { Icon(Icons.Rounded.Apps, contentDescription = null) },
            onClick = {
                onDismiss()
                onToggleTaskbar()
            }
        )
        DropdownMenuItem(
            text = { Text(if (isPinnedDesktop) "Hapus dari Desktop" else "Tampilkan di Desktop") },
            leadingIcon = { Icon(Icons.Rounded.DesktopWindows, contentDescription = null) },
            onClick = {
                onDismiss()
                onToggleDesktop()
            }
        )
        HorizontalDivider(color = tokens.cardBorder)
        DropdownMenuItem(
            text = { Text("Info aplikasi") },
            leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
            onClick = {
                onDismiss()
                onAppInfo()
            }
        )
        DropdownMenuItem(
            text = { Text("Sembunyikan") },
            leadingIcon = { Icon(Icons.Outlined.VisibilityOff, contentDescription = null) },
            onClick = {
                onDismiss()
                onHide()
            }
        )
        if (!app.isSystemApp) {
            DropdownMenuItem(
                text = { Text("Copot pemasangan", color = FluentDanger) },
                leadingIcon = {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = FluentDanger
                    )
                },
                onClick = {
                    onDismiss()
                    onUninstall()
                }
            )
        }
    }
}

@Composable
fun FluentWindowChrome(
    title: String,
    icon: ImageVector,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    accentStart: Color? = null,
    accentEnd: Color? = null
) {
    val tokens = LocalFluentTokens.current
    val controls = LocalDesktopWindowControls.current
    var snapMenuExpanded by remember { mutableStateOf(false) }

    val chromeModifier = if (controls.isDesktopMode) {
        modifier
            .fillMaxWidth()
            .background(
                if (controls.isFocused) {
                    tokens.subtleFill.copy(alpha = if (tokens.isDark) 0.35f else 0.5f)
                } else {
                    Color.Transparent
                }
            )
            .pointerInput(controls.isDesktopMode) {
                detectTapGestures(
                    onTap = { controls.onFocus() },
                    onDoubleTap = { controls.onToggleMaximize() }
                )
            }
            .pointerInput(controls.isDesktopMode) {
                detectDragGestures(
                    onDragStart = { controls.onFocus() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        controls.onDragDelta(dragAmount)
                    }
                )
            }
            .padding(start = 14.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
    } else {
        modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
    }

    Row(
        modifier = chromeModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .size(if (controls.isDesktopMode) 24.dp else 28.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                accentStart ?: tokens.accent,
                                accentEnd ?: tokens.accent.copy(alpha = 0.7f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(if (controls.isDesktopMode) 14.dp else 16.dp)
                )
            }
            Spacer(Modifier.width(9.dp))
            Text(
                text = title,
                style = if (controls.isDesktopMode) {
                    MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = if (!controls.isDesktopMode || controls.isFocused) tokens.inkPrimary else tokens.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (controls.isDesktopMode) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Snap Left / Right menu
                Box {
                    IconButton(
                        onClick = {
                            controls.onFocus()
                            snapMenuExpanded = true
                        },
                        modifier = Modifier.testTag("window_snap_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerticalSplit,
                            contentDescription = "Tata letak snap jendela",
                            tint = tokens.inkSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = snapMenuExpanded,
                        onDismissRequest = { snapMenuExpanded = false },
                        containerColor = tokens.micaElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, tokens.glassBorder)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Snap Kiri (50%)") },
                            onClick = {
                                snapMenuExpanded = false
                                controls.onSnapLeft()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Snap Kanan (50%)") },
                            onClick = {
                                snapMenuExpanded = false
                                controls.onSnapRight()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Layar Penuh Desktop") },
                            onClick = {
                                snapMenuExpanded = false
                                controls.onToggleMaximize()
                            }
                        )
                    }
                }

                // Minimize
                IconButton(
                    onClick = controls.onMinimize,
                    modifier = Modifier.testTag("minimize_window_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "Minimalkan jendela",
                        tint = tokens.inkPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Maximize / Restore
                IconButton(
                    onClick = controls.onToggleMaximize,
                    modifier = Modifier.testTag("maximize_window_button")
                ) {
                    Icon(
                        imageVector = if (controls.snapMode == WindowSnapMode.MAXIMIZED) {
                            Icons.Rounded.FilterNone
                        } else {
                            Icons.Rounded.CropSquare
                        },
                        contentDescription = if (controls.snapMode == WindowSnapMode.MAXIMIZED) {
                            "Pulihkan ukuran jendela"
                        } else {
                            "Maksimalkan jendela"
                        },
                        tint = tokens.inkPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Close
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("close_window_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0x28E81123)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_close_window),
                            tint = tokens.inkPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        } else {
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("close_window_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(tokens.subtleFill),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close_window),
                        tint = tokens.inkPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun DesktopWindowCaptionButtons(
    onClose: () -> Unit,
    tint: Color,
    closeTestTag: String = "close_terminal_button"
) {
    val controls = LocalDesktopWindowControls.current
    var snapMenuExpanded by remember { mutableStateOf(false) }

    if (controls.isDesktopMode) {
        Box {
            IconButton(onClick = {
                controls.onFocus()
                snapMenuExpanded = true
            }) {
                Icon(
                    imageVector = Icons.Rounded.VerticalSplit,
                    contentDescription = "Tata letak snap",
                    tint = tint.copy(alpha = 0.78f),
                    modifier = Modifier.size(17.dp)
                )
            }
            DropdownMenu(
                expanded = snapMenuExpanded,
                onDismissRequest = { snapMenuExpanded = false },
                containerColor = Color(0xFF1A2230),
                shape = RoundedCornerShape(10.dp)
            ) {
                DropdownMenuItem(
                    text = { Text("Snap Kiri (50%)", color = Color(0xFFE6EDF3)) },
                    onClick = { snapMenuExpanded = false; controls.onSnapLeft() }
                )
                DropdownMenuItem(
                    text = { Text("Snap Kanan (50%)", color = Color(0xFFE6EDF3)) },
                    onClick = { snapMenuExpanded = false; controls.onSnapRight() }
                )
                DropdownMenuItem(
                    text = { Text("Layar Penuh Desktop", color = Color(0xFFE6EDF3)) },
                    onClick = { snapMenuExpanded = false; controls.onToggleMaximize() }
                )
            }
        }
        IconButton(onClick = controls.onMinimize) {
            Icon(
                imageVector = Icons.Rounded.Remove,
                contentDescription = "Minimalkan jendela",
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(onClick = controls.onToggleMaximize) {
            Icon(
                imageVector = if (controls.snapMode == WindowSnapMode.MAXIMIZED) {
                    Icons.Rounded.FilterNone
                } else {
                    Icons.Rounded.CropSquare
                },
                contentDescription = "Maksimalkan jendela",
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
        }
    }
    IconButton(
        onClick = onClose,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(closeTestTag)
    ) {
        Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = stringResource(R.string.cd_close_window),
            tint = tint,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
fun FluentSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val tokens = LocalFluentTokens.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (tokens.isDark) Color(0x1CFFFFFF) else Color(0xBBFFFFFF),
        border = BorderStroke(1.dp, tokens.cardBorder)
    ) {
        content()
    }
}
