package com.terminus.ssh.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminus.ssh.ui.TerminusViewModel
import com.terminus.ssh.ui.theme.TerminusColors
import com.terminus.ssh.ui.theme.toPalette

@Composable
fun TerminalScreen(
    viewModel: TerminusViewModel
) {
    val tabs by viewModel.tabs.collectAsState()
    val activeTabId by viewModel.activeTabId.collectAsState()
    val hosts by viewModel.hosts.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val history by viewModel.history.collectAsState()
    val mismatchPrompt by viewModel.mismatchPrompt.collectAsState()

    val palette = settings.terminalTheme.toPalette()
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()

    var inputCommand by remember { mutableStateOf("") }
    var rawMode by remember { mutableStateOf(false) }
    var ctrlActive by remember { mutableStateOf(false) }
    var altActive by remember { mutableStateOf(false) }
    var showHostPicker by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    val suggestions = remember(inputCommand, history) {
        if (inputCommand.length < 2) emptyList()
        else history.filter { it.contains(inputCommand, ignoreCase = true) && it != inputCommand }.take(4)
    }

    LaunchedEffect(activeTab?.renderedVersion) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        // Multi-Tab Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TerminusColors.Surface)
                .border(0.5.dp, TerminusColors.Border)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEach { tab ->
                val isSelected = tab.id == activeTab?.id
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) TerminusColors.CardElevated else TerminusColors.Background,
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) TerminusColors.AccentBlue.copy(alpha = 0.6f) else TerminusColors.Border
                    ),
                    modifier = Modifier.clickable { viewModel.selectTab(tab.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = if (tab.isConnected) TerminusColors.OnlineGreen else TerminusColors.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab.host.label,
                            color = if (isSelected) TerminusColors.TextPrimary else TerminusColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        )
                        if (!tab.isConnected && !tab.isConnecting) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reconnect",
                                tint = TerminusColors.WarningAmber,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { viewModel.reconnectTab(tab.id) }
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Tab",
                            tint = TerminusColors.TextMuted,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { viewModel.closeTab(tab.id) }
                        )
                    }
                }
            }

            IconButton(onClick = { showHostPicker = true }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Rounded.Add, "New Tab", tint = TerminusColors.TextSecondary)
            }
        }

        // VT100 Terminal Viewport with dynamic PTY sizing & pinch-to-zoom
        if (activeTab == null) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Terminal, null, tint = TerminusColors.TextMuted, modifier = Modifier.size(44.dp))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Belum ada sesi SSH aktif", color = TerminusColors.TextSecondary)
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = { showHostPicker = true }) {
                        Text("+ Buka Sesi Host", color = TerminusColors.AccentCyan)
                    }
                }
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(settings.terminalFontSizeSp) {
                        detectTransformGestures { _, _, zoom, _ ->
                            if (zoom != 1f) {
                                val nextSize = (settings.terminalFontSizeSp * zoom).coerceIn(10f, 20f)
                                viewModel.updateSettings { it.copy(terminalFontSizeSp = nextSize) }
                            }
                        }
                    }
            ) {
                val measurer = rememberTextMeasurer()
                val density = LocalDensity.current
                val measuredCharWidthDp = remember(settings.terminalFontSizeSp, density) {
                    val probe = measurer.measure(
                        text = "M",
                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = settings.terminalFontSizeSp.sp)
                    )
                    with(density) { probe.size.width.toDp().value }
                }
                val charWidthDp = if (measuredCharWidthDp > 0.5f) measuredCharWidthDp else settings.terminalFontSizeSp * 0.62f
                val lineHeightDp = settings.terminalFontSizeSp * 1.38f
                val calcCols = ((maxWidth.value - 24f) / charWidthDp).toInt().coerceIn(24, 200)
                val calcRows = ((maxHeight.value - 20f) / lineHeightDp).toInt().coerceIn(10, 80)

                LaunchedEffect(activeTab.id, calcCols, calcRows) {
                    viewModel.resizeActiveTerminal(calcCols, calcRows)
                }

                val rendered = remember(activeTab.id, activeTab.renderedVersion, palette) {
                    viewModel.getScreenBuffer(activeTab.id).renderAnnotated(palette)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        text = rendered,
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = settings.terminalFontSizeSp.sp,
                            lineHeight = (settings.terminalFontSizeSp * 1.35f).sp
                        )
                    )
                }
            }
        }

        // Autocomplete Suggestions Bar
        if (suggestions.isNotEmpty() && !rawMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerminusColors.Background)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                suggestions.forEach { cmd ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = TerminusColors.Card,
                        border = BorderStroke(1.dp, TerminusColors.Border),
                        modifier = Modifier.clickable { inputCommand = cmd }
                    ) {
                        Text(
                            text = cmd,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = TerminusColors.AccentCyan,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Command Input Strip (Raw mode for vim/htop or Line mode for normal commands)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TerminusColors.Surface)
                .border(0.5.dp, TerminusColors.Border)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (rawMode) TerminusColors.AccentPurple else TerminusColors.Card)
                    .clickable { rawMode = !rawMode }
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (rawMode) "RAW" else "CMD",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (ctrlActive) "CTRL>" else if (altActive) "ALT>" else "$",
                color = if (ctrlActive || altActive) TerminusColors.WarningAmber else TerminusColors.OnlineGreen,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.width(6.dp))
            BasicTextField(
                value = inputCommand,
                onValueChange = { newText ->
                    if (ctrlActive && newText.length == 1) {
                        val ch = newText[0].uppercaseChar()
                        if (ch in 'A'..'Z') viewModel.sendBytes(byteArrayOf((ch.code - 64).toByte()))
                        ctrlActive = false
                        inputCommand = ""
                    } else if (altActive && newText.length == 1) {
                        viewModel.sendBytes(byteArrayOf(0x1B, newText[0].code.toByte()))
                        altActive = false
                        inputCommand = ""
                    } else if (rawMode) {
                        if (newText.isNotEmpty()) viewModel.sendCommand(newText)
                        inputCommand = ""
                    } else {
                        inputCommand = newText
                    }
                },
                singleLine = true,
                textStyle = TextStyle(
                    color = TerminusColors.TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                ),
                cursorBrush = SolidColor(TerminusColors.AccentCyan),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        // Raw mode app/CLI mengharapkan CR (0x0D) seperti tombol Enter fisik.
                        // Shell biasa tetap menerima CR karena line discipline (ICRNL) mengubahnya jadi LF.
                        viewModel.sendCommand(inputCommand + "\r", recordHistory = !rawMode)
                        inputCommand = ""
                    }
                ),
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    viewModel.sendCommand(inputCommand + "\r", recordHistory = !rawMode)
                    inputCommand = ""
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = TerminusColors.AccentBlue, modifier = Modifier.size(18.dp))
            }
        }

        // Sticky Accessory Key Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TerminusColors.Card)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AccessoryKey("Esc") { viewModel.sendBytes(byteArrayOf(0x1B)) }
            AccessoryKey("Tab") { viewModel.sendBytes(byteArrayOf(0x09)) }
            AccessoryKey("Ctrl", active = ctrlActive) { ctrlActive = !ctrlActive; altActive = false }
            AccessoryKey("Alt", active = altActive) { altActive = !altActive; ctrlActive = false }
            AccessoryKey("Ctrl+C") { viewModel.sendBytes(byteArrayOf(0x03)) }
            AccessoryKey("←") { viewModel.sendCommand("\u001B[D") }
            AccessoryKey("↑") { viewModel.sendCommand("\u001B[A") }
            AccessoryKey("↓") { viewModel.sendCommand("\u001B[B") }
            AccessoryKey("→") { viewModel.sendCommand("\u001B[C") }
            AccessoryKey("Home") { viewModel.sendCommand("\u001B[H") }
            AccessoryKey("End") { viewModel.sendCommand("\u001B[F") }
            AccessoryKey("PgUp") { viewModel.sendCommand("\u001B[5~") }
            AccessoryKey("PgDn") { viewModel.sendCommand("\u001B[6~") }
            AccessoryKey("/") { if (rawMode) viewModel.sendCommand("/") else inputCommand += "/" }
            AccessoryKey("|") { if (rawMode) viewModel.sendCommand("|") else inputCommand += "|" }
            AccessoryKey("~") { if (rawMode) viewModel.sendCommand("~") else inputCommand += "~" }
            AccessoryKey("Clear") { viewModel.clearActiveTerminal() }
        }
    }

    if (showHostPicker) {
        AlertDialog(
            onDismissRequest = { showHostPicker = false },
            containerColor = TerminusColors.Surface,
            title = { Text("Pilih Host untuk Tab Baru") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    hosts.forEach { host ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = TerminusColors.Card,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.openTerminalTab(host)
                                    showHostPicker = false
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(host.label, fontWeight = FontWeight.SemiBold, color = TerminusColors.TextPrimary)
                                Text("${host.username}@${host.hostname}:${host.port}", fontSize = 12.sp, color = TerminusColors.TextSecondary)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHostPicker = false }) { Text("Tutup") } }
        )
    }

    mismatchPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissMismatchPrompt() },
            containerColor = TerminusColors.Surface,
            title = { Text("Peringatan Host Key Berubah!", color = TerminusColors.ErrorRed) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Fingerprint SSH untuk ${prompt.hostKeyId} berbeda dari sebelumnya:", fontSize = 12.sp)
                    Text("Lama: ${prompt.expectedFingerprint}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TerminusColors.TextSecondary)
                    Text("Baru: ${prompt.actualFingerprint}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TerminusColors.WarningAmber)
                    Text("Lanjutkan hanya jika kamu baru saja reinstall OS VPS.", fontSize = 12.sp)
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.trustMismatchedHostKey(prompt) }) {
                    Text("Percayai Key Baru")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissMismatchPrompt() }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun AccessoryKey(
    label: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) TerminusColors.AccentBlue else TerminusColors.Surface)
            .border(1.dp, if (active) TerminusColors.AccentCyan else TerminusColors.Border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) Color.White else TerminusColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace
        )
    }
}
