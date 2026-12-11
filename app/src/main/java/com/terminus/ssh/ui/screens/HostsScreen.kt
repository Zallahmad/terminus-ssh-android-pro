package com.terminus.ssh.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminus.ssh.data.AuthType
import com.terminus.ssh.data.HostConfig
import com.terminus.ssh.data.HostPingStatus
import com.terminus.ssh.data.OsType
import com.terminus.ssh.data.SshKeyItem
import com.terminus.ssh.ui.TerminusViewModel
import com.terminus.ssh.ui.theme.TerminusColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostsScreen(
    viewModel: TerminusViewModel,
    onConnectHost: (HostConfig) -> Unit,
    onOpenSftp: (HostConfig) -> Unit,
    onOpenTools: () -> Unit
) {
    val hosts by viewModel.hosts.collectAsState()
    val keys by viewModel.keys.collectAsState()
    val pingMap by viewModel.pingMap.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf("All") }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingHost by remember { mutableStateOf<HostConfig?>(null) }

    val groups = remember(hosts) {
        listOf("All", "AWS", "Production", "Homelab", "Local") +
            hosts.map { it.group }.distinct().filterNot { it in listOf("All", "AWS", "Production", "Homelab", "Local") }
    }

    val filteredHosts = remember(hosts, searchQuery, selectedGroup) {
        hosts.filter { host ->
            val matchGroup = selectedGroup == "All" || host.group.equals(selectedGroup, ignoreCase = true)
            val matchQuery = searchQuery.isBlank() ||
                host.label.contains(searchQuery, ignoreCase = true) ||
                host.hostname.contains(searchQuery, ignoreCase = true) ||
                host.osType.displayName.contains(searchQuery, ignoreCase = true)
            matchGroup && matchQuery
        }
    }

    Scaffold(
        containerColor = TerminusColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = TerminusColors.Background,
                    titleContentColor = TerminusColors.TextPrimary
                ),
                title = { Text("Hosts & Connections", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = { viewModel.refreshAllPings() }) {
                        Icon(Icons.Rounded.Refresh, "Refresh Ping", tint = TerminusColors.TextSecondary)
                    }
                    IconButton(onClick = onOpenTools) {
                        Icon(Icons.Rounded.Dns, "Keychain & Tunnels", tint = TerminusColors.TextSecondary)
                    }
                }
            )
        },
        floatingActionButton = {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(TerminusColors.PrimaryGradient)
                    .clickable {
                        editingHost = null
                        showAddDialog = true
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, "Add Host", tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search", color = TerminusColors.TextMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = TerminusColors.TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = TerminusColors.Surface,
                    unfocusedContainerColor = TerminusColors.Surface,
                    focusedBorderColor = TerminusColors.AccentBlue,
                    unfocusedBorderColor = TerminusColors.Border,
                    focusedTextColor = TerminusColors.TextPrimary,
                    unfocusedTextColor = TerminusColors.TextPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                groups.forEach { group ->
                    val selected = selectedGroup == group
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .then(
                                if (selected) Modifier.background(TerminusColors.PrimaryGradient)
                                else Modifier
                                    .background(TerminusColors.Surface)
                                    .border(1.dp, TerminusColors.Border, RoundedCornerShape(20.dp))
                            )
                            .clickable { selectedGroup = group }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = group,
                            color = if (selected) Color.White else TerminusColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 84.dp)
            ) {
                items(filteredHosts, key = { it.id }) { host ->
                    val jumpLabel = host.jumpHostId?.let { jId -> hosts.firstOrNull { it.id == jId }?.label }
                    HostCard(
                        host = host,
                        jumpLabel = jumpLabel,
                        ping = pingMap[host.id],
                        onClick = { onConnectHost(host) },
                        onOpenSftp = { onOpenSftp(host) },
                        onEdit = {
                            editingHost = host
                            showAddDialog = true
                        },
                        onDelete = { viewModel.deleteHost(host.id) }
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        HostEditorDialog(
            initial = editingHost,
            availableKeys = keys,
            availableJumpHosts = hosts.filter { it.id != editingHost?.id },
            onDismiss = { showAddDialog = false },
            onSave = { saved ->
                viewModel.upsertHost(saved)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun HostCard(
    host: HostConfig,
    jumpLabel: String?,
    ping: HostPingStatus?,
    onClick: () -> Unit,
    onOpenSftp: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = TerminusColors.Card,
        border = BorderStroke(1.dp, TerminusColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(host.osType.colorHex).copy(alpha = 0.18f))
                    .border(1.dp, Color(host.osType.colorHex).copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = host.osType.badgeText,
                    color = Color(host.osType.colorHex),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(host.label, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(2.dp))
                val portSuffix = if (host.port != 22) ":${host.port}" else ""
                val viaSuffix = if (jumpLabel != null) " • via $jumpLabel" else ""
                Text(
                    text = "${host.hostname}$portSuffix • ${host.defaultProtocol}$viaSuffix",
                    style = MaterialTheme.typography.bodySmall,
                    color = TerminusColors.TextSecondary
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                val dotColor = when {
                    ping == null -> TerminusColors.TextMuted
                    ping.isOnline -> TerminusColors.OnlineGreen
                    else -> TerminusColors.ErrorRed
                }
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                Spacer(modifier = Modifier.height(6.dp))
                val latencyText = when {
                    ping == null -> "..."
                    ping.isOnline && ping.latencyMs != null -> "${ping.latencyMs}ms"
                    else -> "offline"
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (ping?.isOnline == true) TerminusColors.OnlineGreenBg else TerminusColors.Surface)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = latencyText,
                        color = if (ping?.isOnline == true) TerminusColors.OnlineGreen else TerminusColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.MoreVert, "Host Actions", tint = TerminusColors.TextMuted, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Open SSH Terminal") },
                        leadingIcon = { Icon(Icons.Rounded.Terminal, null) },
                        onClick = { menuExpanded = false; onClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Open SFTP Transfer") },
                        leadingIcon = { Icon(Icons.Rounded.Folder, null) },
                        onClick = { menuExpanded = false; onOpenSftp() }
                    )
                    DropdownMenuItem(
                        text = { Text("Edit Host") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = { menuExpanded = false; onEdit() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = TerminusColors.ErrorRed) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = TerminusColors.ErrorRed) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HostEditorDialog(
    initial: HostConfig?,
    availableKeys: List<SshKeyItem>,
    availableJumpHosts: List<HostConfig>,
    onDismiss: () -> Unit,
    onSave: (HostConfig) -> Unit
) {
    var label by remember { mutableStateOf(initial?.label ?: "") }
    var hostname by remember { mutableStateOf(initial?.hostname ?: "") }
    var port by remember { mutableStateOf((initial?.port ?: 22).toString()) }
    var username by remember { mutableStateOf(initial?.username ?: "root") }
    var authType by remember { mutableStateOf(initial?.authType ?: AuthType.PASSWORD) }
    var password by remember { mutableStateOf(initial?.password ?: "") }
    var privateKey by remember { mutableStateOf(initial?.privateKey ?: "") }
    var passphrase by remember { mutableStateOf(initial?.passphrase ?: "") }
    var selectedKeyId by remember { mutableStateOf(initial?.keyId) }
    var jumpHostId by remember { mutableStateOf(initial?.jumpHostId) }
    var autoReconnect by remember { mutableStateOf(initial?.autoReconnect ?: true) }
    var group by remember { mutableStateOf(initial?.group ?: "Production") }
    var osType by remember { mutableStateOf(initial?.osType ?: OsType.UBUNTU) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TerminusColors.Surface,
        title = { Text(if (initial == null) "Tambah Host SSH" else "Edit Host SSH") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = hostname, onValueChange = { hostname = it }, label = { Text("IP / Hostname") }, singleLine = true, modifier = Modifier.weight(2f))
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit) },
                        label = { Text("Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = group, onValueChange = { group = it }, label = { Text("Group") }, singleLine = true, modifier = Modifier.weight(1f))
                }

                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OsType.entries.forEach { item ->
                        FilterChip(selected = osType == item, onClick = { osType = item }, label = { Text(item.displayName, fontSize = 11.sp) })
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = authType == AuthType.PASSWORD, onClick = { authType = AuthType.PASSWORD }, label = { Text("Password") })
                    FilterChip(selected = authType == AuthType.PRIVATE_KEY, onClick = { authType = AuthType.PRIVATE_KEY }, label = { Text("SSH Key") })
                }

                if (authType == AuthType.PASSWORD) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    if (availableKeys.isNotEmpty()) {
                        Text("Pilih dari Keychain:", fontSize = 12.sp, color = TerminusColors.TextSecondary)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = selectedKeyId == null,
                                onClick = { selectedKeyId = null },
                                label = { Text("Manual", fontSize = 11.sp) }
                            )
                            availableKeys.forEach { key ->
                                FilterChip(
                                    selected = selectedKeyId == key.id,
                                    onClick = { selectedKeyId = key.id },
                                    label = { Text(key.label, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                    if (selectedKeyId == null) {
                        OutlinedTextField(
                            value = privateKey,
                            onValueChange = { privateKey = it },
                            label = { Text("Private Key (PEM / OpenSSH)") },
                            minLines = 3,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = { Text("Passphrase (opsional)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (availableJumpHosts.isNotEmpty()) {
                    Text("Jump Host / Bastion (ProxyJump):", fontSize = 12.sp, color = TerminusColors.TextSecondary)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = jumpHostId == null,
                            onClick = { jumpHostId = null },
                            label = { Text("Direct", fontSize = 11.sp) }
                        )
                        availableJumpHosts.forEach { jh ->
                            FilterChip(
                                selected = jumpHostId == jh.id,
                                onClick = { jumpHostId = jh.id },
                                label = { Text(jh.label, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = autoReconnect, onCheckedChange = { autoReconnect = it })
                    Text("Auto-reconnect saat pindah Wi-Fi / 4G", fontSize = 12.sp, color = TerminusColors.TextSecondary)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = hostname.isNotBlank() && username.isNotBlank(),
                onClick = {
                    onSave(
                        HostConfig(
                            id = initial?.id ?: java.util.UUID.randomUUID().toString(),
                            label = label.ifBlank { hostname }.trim(),
                            hostname = hostname.trim(),
                            port = port.toIntOrNull() ?: 22,
                            username = username.trim(),
                            authType = authType,
                            password = password,
                            privateKey = privateKey,
                            passphrase = passphrase,
                            keyId = selectedKeyId,
                            jumpHostId = jumpHostId,
                            autoReconnect = autoReconnect,
                            group = group.ifBlank { "Local" }.trim(),
                            osType = osType,
                            defaultProtocol = initial?.defaultProtocol ?: "SSH"
                        )
                    )
                }
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
