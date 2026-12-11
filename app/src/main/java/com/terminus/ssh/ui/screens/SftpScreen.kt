package com.terminus.ssh.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminus.ssh.data.SftpEntry
import com.terminus.ssh.ui.TerminusViewModel
import com.terminus.ssh.ui.theme.TerminusColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SftpScreen(
    viewModel: TerminusViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hosts by viewModel.hosts.collectAsState()
    val selectedHostId by viewModel.selectedSftpHostId.collectAsState()
    val currentPath by viewModel.sftpPath.collectAsState()
    val entries by viewModel.sftpEntries.collectAsState()
    val localFiles by viewModel.localFiles.collectAsState()
    val isLoading by viewModel.sftpLoading.collectAsState()
    val errorMsg by viewModel.sftpError.collectAsState()
    val transferState by viewModel.transferState.collectAsState()
    val editingRemote by viewModel.editingRemoteFile.collectAsState()

    val selectedHost = hosts.firstOrNull { it.id == selectedHostId } ?: hosts.firstOrNull()
    var hostDropdownExpanded by remember { mutableStateOf(false) }
    var dualPaneLocalMode by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var pendingDownloadEntry by remember { mutableStateOf<SftpEntry?>(null) }

    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.uploadUriToSftp(context, uri)
    }

    val downloadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val entry = pendingDownloadEntry
        if (uri != null && entry != null) viewModel.downloadSftpEntryToUri(context, entry, uri)
        pendingDownloadEntry = null
    }

    LaunchedEffect(selectedHostId) {
        if (selectedHostId != null && entries.isEmpty()) viewModel.loadSftpDirectory(currentPath)
    }

    val directories = remember(entries) { entries.filter { it.isDirectory } }
    val files = remember(entries) { entries.filterNot { it.isDirectory } }

    Scaffold(
        containerColor = TerminusColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = TerminusColors.Background,
                    titleContentColor = TerminusColors.TextPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = TerminusColors.TextPrimary)
                    }
                },
                title = { Text("SFTP Transfer", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = {
                        dualPaneLocalMode = !dualPaneLocalMode
                        if (dualPaneLocalMode) viewModel.refreshLocalFiles()
                    }) {
                        Icon(
                            Icons.Rounded.ViewList,
                            "Toggle Dual-Pane Local",
                            tint = if (dualPaneLocalMode) TerminusColors.AccentCyan else TerminusColors.TextSecondary
                        )
                    }
                    IconButton(onClick = { viewModel.loadSftpDirectory(currentPath) }) {
                        Icon(Icons.Rounded.Refresh, "Refresh", tint = TerminusColors.TextSecondary)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = TerminusColors.Card,
                        modifier = Modifier
                            .border(1.dp, TerminusColors.Border, RoundedCornerShape(10.dp))
                            .clickable { hostDropdownExpanded = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(selectedHost?.label ?: "Pilih Host", color = TerminusColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(Icons.Rounded.ExpandMore, null, tint = TerminusColors.TextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                    DropdownMenu(expanded = hostDropdownExpanded, onDismissRequest = { hostDropdownExpanded = false }) {
                        hosts.forEach { host ->
                            DropdownMenuItem(
                                text = { Text("${host.label} (${host.hostname})") },
                                onClick = { hostDropdownExpanded = false; viewModel.selectSftpHost(host.id) }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(
                        onClick = { viewModel.navigateSftpUp() },
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(TerminusColors.Card)
                    ) { Icon(Icons.Rounded.KeyboardArrowUp, "Parent Dir", tint = TerminusColors.TextPrimary) }
                    IconButton(
                        onClick = { showNewFolderDialog = true },
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(TerminusColors.Card)
                    ) { Icon(Icons.Rounded.CreateNewFolder, "New Folder", tint = TerminusColors.AccentBlue) }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text("Remote: $currentPath", color = TerminusColors.AccentCyan, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(8.dp))

            if (isLoading) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = TerminusColors.AccentBlue)
                }
            } else if (errorMsg != null) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(errorMsg ?: "", color = TerminusColors.ErrorRed, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(onClick = { viewModel.loadSftpDirectory(currentPath) }) { Text("Coba Lagi") }
                    }
                }
            } else if (dualPaneLocalMode) {
                // Dual-Pane: Top = Remote, Bottom = Local App Workspace
                TableHeaderRow("Remote ($currentPath)", "Size", "Action")
                LazyColumn(modifier = Modifier.weight(0.55f).fillMaxWidth()) {
                    items(entries, key = { it.fullPath }) { item ->
                        SftpRowItem(
                            entry = item,
                            onClick = {
                                if (item.isDirectory) viewModel.loadSftpDirectory(item.fullPath)
                                else viewModel.openRemoteFileForEdit(item)
                            },
                            onEdit = if (!item.isDirectory) { { viewModel.openRemoteFileForEdit(item) } } else null,
                            onDownload = if (!item.isDirectory) { { viewModel.downloadRemoteToLocalFolder(item) } } else null,
                            onDelete = { viewModel.deleteRemoteEntry(item) }
                        )
                    }
                }
                HorizontalDivider(color = TerminusColors.Border, modifier = Modifier.padding(vertical = 6.dp))
                TableHeaderRow("Local Workspace (Tap to Upload)", "Size", "")
                LazyColumn(modifier = Modifier.weight(0.45f).fillMaxWidth()) {
                    items(localFiles, key = { it.absolutePath }) { lf ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { if (lf.isFile) viewModel.uploadLocalFileToSftp(lf) }
                                .padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.InsertDriveFile, null, tint = TerminusColors.OnlineGreen, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(lf.name, color = TerminusColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatSize(lf.length()), color = TerminusColors.TextSecondary, fontSize = 11.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(Icons.Rounded.Upload, "Upload", tint = TerminusColors.AccentCyan, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            } else {
                // Mockup Split View: Top = Folders, Bottom = Files
                TableHeaderRow("Folders", "", "Modified")
                LazyColumn(modifier = Modifier.weight(0.40f).fillMaxWidth()) {
                    items(directories, key = { it.fullPath }) { dir ->
                        SftpRowItem(
                            entry = dir,
                            onClick = { viewModel.loadSftpDirectory(dir.fullPath) },
                            onEdit = null,
                            onDownload = null,
                            onDelete = { viewModel.deleteRemoteEntry(dir) }
                        )
                    }
                }
                HorizontalDivider(color = TerminusColors.Border, modifier = Modifier.padding(vertical = 6.dp))
                TableHeaderRow("Name", "Size", "Modified")
                LazyColumn(modifier = Modifier.weight(0.60f).fillMaxWidth()) {
                    items(files, key = { it.fullPath }) { file ->
                        SftpRowItem(
                            entry = file,
                            onClick = { viewModel.openRemoteFileForEdit(file) },
                            onEdit = { viewModel.openRemoteFileForEdit(file) },
                            onDownload = {
                                pendingDownloadEntry = file
                                downloadLauncher.launch(file.name)
                            },
                            onDelete = { viewModel.deleteRemoteEntry(file) }
                        )
                    }
                }
            }

            // Bottom Transfer Bar
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = TerminusColors.Card,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .border(1.dp, TerminusColors.Border, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (transferState.active) "${transferState.label} - ${transferState.progressPercent}%"
                            else "Tap file untuk edit langsung • ${entries.size} item",
                            fontSize = 12.sp,
                            color = TerminusColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(TerminusColors.Background)
                        ) {
                            val fraction = if (transferState.active) (transferState.progressPercent / 100f) else 0f
                            Box(
                                modifier = Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(TerminusColors.ProgressGradient)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    IconButton(onClick = { uploadLauncher.launch(arrayOf("*/*")) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Upload, "Upload from Phone", tint = TerminusColors.AccentCyan)
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            containerColor = TerminusColors.Surface,
            title = { Text("Buat Folder Remote") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Nama folder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.createRemoteFolder(newFolderName)
                    newFolderName = ""
                    showNewFolderDialog = false
                }) { Text("Buat") }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Batal") } }
        )
    }

    // Inline Remote File Text Editor Dialog
    editingRemote?.let { (entry, initialText) ->
        var editedText by remember(entry.fullPath) { mutableStateOf(initialText) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissRemoteEditor() },
            containerColor = TerminusColors.Surface,
            title = { Text("Edit: ${entry.name}", fontSize = 16.sp) },
            text = {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = TerminusColors.TextPrimary),
                    minLines = 12,
                    maxLines = 16,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.saveRemoteEditedFile(entry, editedText) }) {
                    Text("Simpan ke Server")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissRemoteEditor() }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun TableHeaderRow(left: String, mid: String, right: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(left, fontSize = 11.sp, color = TerminusColors.TextMuted, modifier = Modifier.weight(1.5f))
        Text(mid, fontSize = 11.sp, color = TerminusColors.TextMuted, modifier = Modifier.weight(0.75f))
        Text(right, fontSize = 11.sp, color = TerminusColors.TextMuted, modifier = Modifier.weight(0.85f))
    }
}

@Composable
private fun SftpRowItem(
    entry: SftpEntry,
    onClick: () -> Unit,
    onEdit: (() -> Unit)?,
    onDownload: (() -> Unit)?,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
            contentDescription = null,
            tint = if (entry.isDirectory) TerminusColors.AccentBlue else TerminusColors.TextSecondary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = entry.name,
            color = TerminusColors.TextPrimary,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.3f)
        )
        Text(
            text = if (entry.isDirectory) "" else formatSize(entry.sizeBytes),
            color = TerminusColors.TextSecondary,
            fontSize = 11.sp,
            modifier = Modifier.weight(0.75f)
        )
        Text(
            text = formatDate(entry.modifiedEpochSec),
            color = TerminusColors.TextMuted,
            fontSize = 10.sp,
            modifier = Modifier.weight(0.75f)
        )
        if (onEdit != null) {
            IconButton(onClick = onEdit, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Rounded.Edit, "Edit", tint = TerminusColors.AccentPurple, modifier = Modifier.size(15.dp))
            }
        }
        if (onDownload != null) {
            IconButton(onClick = onDownload, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Rounded.Download, "Download", tint = TerminusColors.AccentCyan, modifier = Modifier.size(15.dp))
            }
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(26.dp)) {
            Icon(Icons.Rounded.Delete, "Delete", tint = TerminusColors.TextMuted, modifier = Modifier.size(15.dp))
        }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.2f MiB", kb / 1024.0)
}

private fun formatDate(epochSec: Long): String {
    if (epochSec <= 0) return "-"
    return SimpleDateFormat("MMM dd, yy", Locale.US).format(Date(epochSec * 1000L))
}
