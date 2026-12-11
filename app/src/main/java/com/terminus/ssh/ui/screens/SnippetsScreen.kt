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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminus.ssh.data.SnippetItem
import com.terminus.ssh.ui.TerminusViewModel
import com.terminus.ssh.ui.theme.TerminusColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnippetsScreen(
    viewModel: TerminusViewModel,
    onBack: () -> Unit,
    onExecutedInTerminal: () -> Unit
) {
    val snippets by viewModel.snippets.collectAsState()
    val hosts by viewModel.hosts.collectAsState()
    val batchResult by viewModel.batchResult.collectAsState()

    var selectedTag by remember { mutableStateOf("All") }
    var showAddDialog by remember { mutableStateOf(false) }
    var multiHostTargetSnippet by remember { mutableStateOf<SnippetItem?>(null) }

    val tags = remember(snippets) { listOf("All") + snippets.map { it.tag }.distinct() }
    val filtered = remember(snippets, selectedTag) {
        if (selectedTag == "All") snippets else snippets.filter { it.tag.equals(selectedTag, ignoreCase = true) }
    }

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
                title = { Text("Snippets & Scripts", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Rounded.Add, "Add Snippet", tint = TerminusColors.AccentCyan)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tags.forEach { tag ->
                    val selected = selectedTag == tag
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) TerminusColors.AccentBlue.copy(alpha = 0.25f) else TerminusColors.Surface)
                            .border(1.dp, if (selected) TerminusColors.AccentBlue else TerminusColors.Border, RoundedCornerShape(16.dp))
                            .clickable { selectedTag = tag }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (tag == "All") "All" else "#$tag",
                            color = if (selected) TerminusColors.AccentCyan else TerminusColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(filtered, key = { it.id }) { snippet ->
                    SnippetCard(
                        snippet = snippet,
                        onExecute = {
                            if (snippet.runOnMultipleHosts) {
                                multiHostTargetSnippet = snippet
                            } else {
                                if (viewModel.executeSnippetOnActiveTab(snippet)) onExecutedInTerminal()
                                else multiHostTargetSnippet = snippet
                            }
                        },
                        onToggleMultiHost = { viewModel.toggleSnippetMultiHost(snippet.id, it) },
                        onDelete = { viewModel.deleteSnippet(snippet.id) }
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddSnippetDialog(
            onDismiss = { showAddDialog = false },
            onSave = { viewModel.upsertSnippet(it); showAddDialog = false }
        )
    }

    multiHostTargetSnippet?.let { target ->
        val selectedIds = remember(hosts) { mutableStateListOf<String>().apply { addAll(hosts.map { it.id }) } }
        AlertDialog(
            onDismissRequest = { multiHostTargetSnippet = null },
            containerColor = TerminusColors.Surface,
            title = { Text("Jalankan: ${target.title}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    hosts.forEach { host ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (host.id in selectedIds) selectedIds.remove(host.id) else selectedIds.add(host.id)
                            }
                        ) {
                            Checkbox(
                                checked = host.id in selectedIds,
                                onCheckedChange = { if (it) selectedIds.add(host.id) else selectedIds.remove(host.id) }
                            )
                            Text("${host.label} (${host.hostname})", fontSize = 13.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.executeSnippetOnMultipleHosts(target, hosts.filter { it.id in selectedIds })
                    multiHostTargetSnippet = null
                }) { Text("Jalankan") }
            },
            dismissButton = { TextButton(onClick = { multiHostTargetSnippet = null }) { Text("Batal") } }
        )
    }

    batchResult?.let { output ->
        AlertDialog(
            onDismissRequest = { viewModel.clearBatchResult() },
            containerColor = TerminusColors.Surface,
            title = { Text("Hasil Eksekusi") },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TerminusColors.TerminalBg)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(output, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = TerminusColors.TextPrimary)
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.clearBatchResult() }) { Text("Tutup") } }
        )
    }
}

@Composable
private fun SnippetCard(
    snippet: SnippetItem,
    onExecute: () -> Unit,
    onToggleMultiHost: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(true) }
    val icon = when (snippet.tag.lowercase()) {
        "database" -> Icons.Rounded.Storage
        "system check" -> Icons.Rounded.Terminal
        else -> Icons.Rounded.Code
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = TerminusColors.Card,
        border = BorderStroke(1.dp, TerminusColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = TerminusColors.AccentCyan, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(snippet.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Delete, "Delete", tint = TerminusColors.TextMuted, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(28.dp)) {
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, "Toggle", tint = TerminusColors.TextSecondary)
                }
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(TerminusColors.TerminalBg)
                        .border(1.dp, TerminusColors.Border, RoundedCornerShape(10.dp))
                        .padding(10.dp)
                ) {
                    Text(snippet.command, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = TerminusColors.TextSecondary)
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (snippet.runOnMultipleHosts) "Run on multiple hosts" else "Execute instantly",
                            fontSize = 12.sp,
                            color = TerminusColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(checked = snippet.runOnMultipleHosts, onCheckedChange = onToggleMultiHost)
                    }
                    Box(
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(TerminusColors.AccentBlue).clickable(onClick = onExecute),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.PlayArrow, "Execute", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AddSnippetDialog(
    onDismiss: () -> Unit,
    onSave: (SnippetItem) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("Docker") }
    var command by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TerminusColors.Surface,
        title = { Text("Tambah Snippet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Judul") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = tag, onValueChange = { tag = it }, label = { Text("Tag") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = command, onValueChange = { command = it }, label = { Text("Perintah Shell") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(enabled = title.isNotBlank() && command.isNotBlank(), onClick = {
                onSave(SnippetItem(title = title.trim(), tag = tag.ifBlank { "General" }.trim(), command = command.trim()))
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
