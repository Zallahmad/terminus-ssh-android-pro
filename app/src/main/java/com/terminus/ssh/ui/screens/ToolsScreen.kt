package com.terminus.ssh.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminus.ssh.data.ForwardType
import com.terminus.ssh.data.PortForwardRule
import com.terminus.ssh.data.TerminalThemePreset
import com.terminus.ssh.ui.TerminusViewModel
import com.terminus.ssh.ui.theme.TerminusColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen(viewModel: TerminusViewModel) {
    val hosts by viewModel.hosts.collectAsState()
    val keys by viewModel.keys.collectAsState()
    val tunnels by viewModel.tunnels.collectAsState()
    val activeTunnels by viewModel.activeTunnelIds.collectAsState()
    val knownHosts by viewModel.knownHosts.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val clipboard = LocalClipboardManager.current

    var showGenKeyDialog by remember { mutableStateOf(false) }
    var showAddTunnelDialog by remember { mutableStateOf(false) }
    var manualPassphrase by remember { mutableStateOf("") }
    var manualBlob by remember { mutableStateOf("") }

    Scaffold(
        containerColor = TerminusColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = TerminusColors.Background,
                    titleContentColor = TerminusColors.TextPrimary
                ),
                title = { Text("Keychain, Tunnels & Settings", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. SSH Keychain
            SectionCard(
                title = "SSH Keychain (${keys.size})",
                actionIcon = {
                    IconButton(onClick = { showGenKeyDialog = true }) {
                        Icon(Icons.Rounded.Add, "Generate Key", tint = TerminusColors.AccentCyan)
                    }
                }
            ) {
                if (keys.isEmpty()) {
                    Text("Belum ada SSH key. Ketuk + untuk generate ED25519 / RSA 4096.", fontSize = 12.sp, color = TerminusColors.TextMuted)
                } else {
                    keys.forEach { key ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(key.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(key.algorithm, fontSize = 11.sp, color = TerminusColors.AccentCyan)
                            }
                            IconButton(onClick = { clipboard.setText(AnnotatedString(key.publicKey)) }) {
                                Icon(Icons.Rounded.ContentCopy, "Copy Public Key", tint = TerminusColors.AccentBlue, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.deleteKey(key.id) }) {
                                Icon(Icons.Rounded.Delete, "Delete Key", tint = TerminusColors.TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // 2. Port Forwarding (-L, -R, -D SOCKS5)
            SectionCard(
                title = "Port Forwarding & SOCKS5 (${activeTunnels.size} aktif)",
                actionIcon = {
                    IconButton(onClick = { showAddTunnelDialog = true }) {
                        Icon(Icons.Rounded.Add, "Add Tunnel", tint = TerminusColors.AccentCyan)
                    }
                }
            ) {
                if (tunnels.isEmpty()) {
                    Text("Belum ada tunnel. Dukung Local (-L), Remote (-R), dan Dynamic SOCKS5 (-D).", fontSize = 12.sp, color = TerminusColors.TextMuted)
                } else {
                    tunnels.forEach { rule ->
                        val running = rule.id in activeTunnels
                        val hostName = hosts.firstOrNull { it.id == rule.hostId }?.label ?: "Host?"
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                val detail = if (rule.type == ForwardType.DYNAMIC_SOCKS5) {
                                    "SOCKS5 127.0.0.1:${rule.localPort} via $hostName"
                                } else {
                                    "${rule.type.label} :${rule.localPort} ↔ ${rule.remoteHost}:${rule.remotePort} ($hostName)"
                                }
                                Text(detail, fontSize = 11.sp, color = if (running) TerminusColors.OnlineGreen else TerminusColors.TextSecondary)
                            }
                            IconButton(onClick = { viewModel.toggleTunnel(rule) }) {
                                Icon(
                                    imageVector = if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = "Toggle Tunnel",
                                    tint = if (running) TerminusColors.ErrorRed else TerminusColors.OnlineGreen
                                )
                            }
                            IconButton(onClick = { viewModel.deleteTunnel(rule.id) }) {
                                Icon(Icons.Rounded.Delete, "Delete", tint = TerminusColors.TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // 3. Terminal Theme & Font
            SectionCard(title = "Tampilan Terminal") {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TerminalThemePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = settings.terminalTheme == preset,
                            onClick = { viewModel.updateSettings { it.copy(terminalTheme = preset) } },
                            label = { Text(preset.label, fontSize = 11.sp) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text("Ukuran Font: ${settings.terminalFontSizeSp.toInt()} sp", fontSize = 12.sp, color = TerminusColors.TextSecondary)
                Slider(
                    value = settings.terminalFontSizeSp,
                    onValueChange = { v -> viewModel.updateSettings { it.copy(terminalFontSizeSp = v) } },
                    valueRange = 10f..20f
                )
            }

            // 4. Security & Keep-Alive
            SectionCard(title = "Keamanan & Background") {
                SettingSwitchRow(
                    label = "Kunci Aplikasi (Sidik Jari / PIN)",
                    checked = settings.biometricLockEnabled,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(biometricLockEnabled = v) } }
                )
                SettingSwitchRow(
                    label = "Peringatan Known Hosts (Anti-MITM)",
                    checked = settings.strictHostKeyWarning,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(strictHostKeyWarning = v) } }
                )
                SettingSwitchRow(
                    label = "Foreground Keep-Alive Service",
                    checked = settings.keepAliveServiceEnabled,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(keepAliveServiceEnabled = v) } }
                )
                if (knownHosts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Known Hosts Terpercaya (${knownHosts.size}):", fontSize = 12.sp, color = TerminusColors.TextSecondary)
                    knownHosts.entries.take(5).forEach { (hostId, fp) ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(hostId, fontSize = 12.sp)
                                Text(fp.take(28) + "...", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = TerminusColors.TextMuted)
                            }
                            IconButton(onClick = { viewModel.removeKnownHost(hostId) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Delete, "Remove", tint = TerminusColors.TextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            // 5. Encrypted Cloud Sync (GitHub Private Gist — 100% Gratis)
            SectionCard(title = "Encrypted Cloud Sync (GitHub Gist)") {
                OutlinedTextField(
                    value = settings.githubGistToken,
                    onValueChange = { v -> viewModel.updateSettings { it.copy(githubGistToken = v) } },
                    label = { Text("GitHub Personal Access Token (scope: gist)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = settings.githubGistId,
                    onValueChange = { v -> viewModel.updateSettings { it.copy(githubGistId = v) } },
                    label = { Text("Gist ID (kosongkan saat Push pertama)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = settings.cloudSyncPassphrase,
                    onValueChange = { v -> viewModel.updateSettings { it.copy(cloudSyncPassphrase = v) } },
                    label = { Text("Passphrase Enkripsi AES-256") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { viewModel.pushCloudSync() }, modifier = Modifier.weight(1f)) { Text("Push Cloud") }
                    OutlinedButton(onClick = { viewModel.pullCloudSync() }, modifier = Modifier.weight(1f)) { Text("Pull Cloud") }
                }
            }

            // 6. Manual Vault Backup
            SectionCard(title = "Backup / Restore Vault Manual (.enc)") {
                OutlinedTextField(
                    value = manualPassphrase,
                    onValueChange = { manualPassphrase = it },
                    label = { Text("Passphrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = manualBlob,
                    onValueChange = { manualBlob = it },
                    label = { Text("Data Vault Terenkripsi") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        viewModel.exportVault(manualPassphrase).onSuccess {
                            manualBlob = it
                            clipboard.setText(AnnotatedString(it))
                        }
                    }, modifier = Modifier.weight(1f)) { Text("Ekspor & Salin") }
                    OutlinedButton(onClick = { viewModel.importVault(manualBlob, manualPassphrase) }, modifier = Modifier.weight(1f)) { Text("Impor") }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showGenKeyDialog) {
        var label by remember { mutableStateOf("my-vps-key") }
        var algo by remember { mutableStateOf("ED25519") }
        var pass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showGenKeyDialog = false },
            containerColor = TerminusColors.Surface,
            title = { Text("Generate SSH Keypair") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = algo == "ED25519", onClick = { algo = "ED25519" }, label = { Text("ED25519 (Cepat)") })
                        FilterChip(selected = algo == "RSA", onClick = { algo = "RSA" }, label = { Text("RSA 4096") })
                    }
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Passphrase (opsional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(enabled = label.isNotBlank(), onClick = {
                    viewModel.generateAndSaveKey(label, algo, pass)
                    showGenKeyDialog = false
                }) { Text("Generate") }
            },
            dismissButton = { TextButton(onClick = { showGenKeyDialog = false }) { Text("Batal") } }
        )
    }

    if (showAddTunnelDialog) {
        var label by remember { mutableStateOf("Web Tunnel") }
        var selectedHostId by remember { mutableStateOf(hosts.firstOrNull()?.id ?: "") }
        var type by remember { mutableStateOf(ForwardType.LOCAL) }
        var localPort by remember { mutableStateOf("8080") }
        var remoteHost by remember { mutableStateOf("127.0.0.1") }
        var remotePort by remember { mutableStateOf("80") }
        AlertDialog(
            onDismissRequest = { showAddTunnelDialog = false },
            containerColor = TerminusColors.Surface,
            title = { Text("Tambah Port Forwarding") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Nama Tunnel") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ForwardType.entries.forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label, fontSize = 11.sp) })
                        }
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        hosts.forEach { h ->
                            FilterChip(selected = selectedHostId == h.id, onClick = { selectedHostId = h.id }, label = { Text(h.label, fontSize = 11.sp) })
                        }
                    }
                    OutlinedTextField(
                        value = localPort,
                        onValueChange = { localPort = it.filter(Char::isDigit) },
                        label = { Text("Local Port (di HP)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (type != ForwardType.DYNAMIC_SOCKS5) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = remoteHost, onValueChange = { remoteHost = it }, label = { Text("Remote Host") }, singleLine = true, modifier = Modifier.weight(2f))
                            OutlinedTextField(
                                value = remotePort,
                                onValueChange = { remotePort = it.filter(Char::isDigit) },
                                label = { Text("Port") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(enabled = selectedHostId.isNotBlank(), onClick = {
                    viewModel.upsertTunnel(
                        PortForwardRule(
                            label = label.ifBlank { "Tunnel" }.trim(),
                            hostId = selectedHostId,
                            type = type,
                            localPort = localPort.toIntOrNull() ?: 8080,
                            remoteHost = remoteHost.ifBlank { "127.0.0.1" }.trim(),
                            remotePort = remotePort.toIntOrNull() ?: 80
                        )
                    )
                    showAddTunnelDialog = false
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showAddTunnelDialog = false }) { Text("Batal") } }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    actionIcon: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = TerminusColors.Card,
        border = BorderStroke(1.dp, TerminusColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                actionIcon?.invoke()
            }
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 13.sp, color = TerminusColors.TextPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
