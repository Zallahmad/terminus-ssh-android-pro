package com.terminus.ssh.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.terminus.ssh.data.AppSettings
import com.terminus.ssh.data.HostConfig
import com.terminus.ssh.data.HostKeyMismatchPrompt
import com.terminus.ssh.data.HostPingStatus
import com.terminus.ssh.data.PortForwardRule
import com.terminus.ssh.data.SftpEntry
import com.terminus.ssh.data.SnippetItem
import com.terminus.ssh.data.SshKeyItem
import com.terminus.ssh.data.TerminalTab
import com.terminus.ssh.data.TransferState
import com.terminus.ssh.data.VaultRepository
import com.terminus.ssh.ssh.SshEngine
import com.terminus.ssh.ssh.SshForegroundService
import com.terminus.ssh.ssh.Vt100ScreenBuffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class TerminusViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val vault = VaultRepository(appContext)

    private val _hosts = MutableStateFlow(vault.loadHosts())
    val hosts: StateFlow<List<HostConfig>> = _hosts.asStateFlow()

    private val _keys = MutableStateFlow(vault.loadKeys())
    val keys: StateFlow<List<SshKeyItem>> = _keys.asStateFlow()

    private val _tunnels = MutableStateFlow(vault.loadTunnels())
    val tunnels: StateFlow<List<PortForwardRule>> = _tunnels.asStateFlow()

    private val _activeTunnelIds = MutableStateFlow<Set<String>>(emptySet())
    val activeTunnelIds: StateFlow<Set<String>> = _activeTunnelIds.asStateFlow()

    private val _knownHosts = MutableStateFlow(vault.loadKnownHosts())
    val knownHosts: StateFlow<Map<String, String>> = _knownHosts.asStateFlow()

    private val _settings = MutableStateFlow(vault.loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _history = MutableStateFlow(vault.loadHistory())
    val history: StateFlow<List<String>> = _history.asStateFlow()

    private val _pingMap = MutableStateFlow<Map<String, HostPingStatus>>(emptyMap())
    val pingMap: StateFlow<Map<String, HostPingStatus>> = _pingMap.asStateFlow()

    private val _tabs = MutableStateFlow<List<TerminalTab>>(emptyList())
    val tabs: StateFlow<List<TerminalTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

    private val _snippets = MutableStateFlow(vault.loadSnippets())
    val snippets: StateFlow<List<SnippetItem>> = _snippets.asStateFlow()

    private val _selectedSftpHostId = MutableStateFlow<String?>(null)
    val selectedSftpHostId: StateFlow<String?> = _selectedSftpHostId.asStateFlow()

    private val _sftpPath = MutableStateFlow("/")
    val sftpPath: StateFlow<String> = _sftpPath.asStateFlow()

    private val _sftpEntries = MutableStateFlow<List<SftpEntry>>(emptyList())
    val sftpEntries: StateFlow<List<SftpEntry>> = _sftpEntries.asStateFlow()

    private val _sftpLoading = MutableStateFlow(false)
    val sftpLoading: StateFlow<Boolean> = _sftpLoading.asStateFlow()

    private val _sftpError = MutableStateFlow<String?>(null)
    val sftpError: StateFlow<String?> = _sftpError.asStateFlow()

    private val _editingRemoteFile = MutableStateFlow<Pair<SftpEntry, String>?>(null)
    val editingRemoteFile: StateFlow<Pair<SftpEntry, String>?> = _editingRemoteFile.asStateFlow()

    private val _localFiles = MutableStateFlow<List<File>>(emptyList())
    val localFiles: StateFlow<List<File>> = _localFiles.asStateFlow()

    private val _transferState = MutableStateFlow(TransferState())
    val transferState: StateFlow<TransferState> = _transferState.asStateFlow()

    private val _batchResult = MutableStateFlow<String?>(null)
    val batchResult: StateFlow<String?> = _batchResult.asStateFlow()

    private val _mismatchPrompt = MutableStateFlow<HostKeyMismatchPrompt?>(null)
    val mismatchPrompt: StateFlow<HostKeyMismatchPrompt?> = _mismatchPrompt.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val screenBuffers = ConcurrentHashMap<String, Vt100ScreenBuffer>()

    private val sshEngine = SshEngine(
        scope = viewModelScope,
        resolveKeyById = { id -> _keys.value.firstOrNull { it.id == id } },
        resolveHostById = { id -> _hosts.value.firstOrNull { it.id == id } },
        getKnownHosts = { _knownHosts.value },
        saveKnownHost = { id, fp ->
            val updated = _knownHosts.value + (id to fp)
            _knownHosts.value = updated
            vault.saveKnownHosts(updated)
        },
        isStrictKnownHostsEnabled = { _settings.value.strictHostKeyWarning }
    )

    private val connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // Auto-reconnect disconnected tabs that have autoReconnect enabled
            _tabs.value.filter { !it.isConnected && !it.isConnecting && it.host.autoReconnect }.forEach { tab ->
                reconnectTab(tab.id)
            }
        }
    }

    init {
        _selectedSftpHostId.value = _hosts.value.firstOrNull()?.id
        refreshAllPings()
        refreshLocalFiles()
        runCatching { connectivityManager.registerDefaultNetworkCallback(networkCallback) }
    }

    fun getScreenBuffer(tabId: String): Vt100ScreenBuffer =
        screenBuffers.getOrPut(tabId) { Vt100ScreenBuffer() }

    fun clearToast() { _toastMessage.value = null }
    fun clearBatchResult() { _batchResult.value = null }
    fun dismissMismatchPrompt() { _mismatchPrompt.value = null }

    fun trustMismatchedHostKey(prompt: HostKeyMismatchPrompt) {
        val updated = _knownHosts.value + (prompt.hostKeyId to prompt.actualFingerprint)
        _knownHosts.value = updated
        vault.saveKnownHosts(updated)
        _mismatchPrompt.value = null
        _toastMessage.value = "Fingerprint baru dipercaya. Silakan sambungkan ulang."
    }

    fun removeKnownHost(hostKeyId: String) {
        val updated = _knownHosts.value - hostKeyId
        _knownHosts.value = updated
        vault.saveKnownHosts(updated)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        vault.saveSettings(next)
        syncForegroundService()
    }

    private fun syncForegroundService() {
        if (!_settings.value.keepAliveServiceEnabled) {
            SshForegroundService.updateStatus(appContext, 0, 0)
            return
        }
        val activeSessions = _tabs.value.count { it.isConnected || it.isConnecting }
        val activeTunnelsCount = _activeTunnelIds.value.size
        SshForegroundService.updateStatus(appContext, activeSessions, activeTunnelsCount)
    }

    // --- Hosts ---
    fun refreshAllPings() {
        _hosts.value.forEach { host ->
            viewModelScope.launch {
                val status = sshEngine.pingHost(host)
                _pingMap.update { it + (host.id to status) }
            }
        }
    }

    fun upsertHost(host: HostConfig) {
        val updated = _hosts.value.toMutableList()
        val idx = updated.indexOfFirst { it.id == host.id }
        if (idx >= 0) updated[idx] = host else updated.add(0, host)
        _hosts.value = updated
        vault.saveHosts(updated)
        if (_selectedSftpHostId.value == null) _selectedSftpHostId.value = host.id
        viewModelScope.launch {
            val status = sshEngine.pingHost(host)
            _pingMap.update { it + (host.id to status) }
        }
    }

    fun deleteHost(hostId: String) {
        val updated = _hosts.value.filterNot { it.id == hostId }
        _hosts.value = updated
        vault.saveHosts(updated)
        if (_selectedSftpHostId.value == hostId) _selectedSftpHostId.value = updated.firstOrNull()?.id
    }

    // --- Terminal Tabs ---
    fun openTerminalTab(host: HostConfig): String {
        val existing = _tabs.value.firstOrNull { it.host.id == host.id && (it.isConnected || it.isConnecting) }
        if (existing != null) {
            _activeTabId.value = existing.id
            return existing.id
        }
        val tab = TerminalTab(host = host, isConnected = false, isConnecting = true)
        val buffer = Vt100ScreenBuffer()
        buffer.feed("\u001B[36mConnecting to ${host.username}@${host.hostname}:${host.port}...\u001B[0m\r\n")
        screenBuffers[tab.id] = buffer
        _tabs.update { it + tab }
        _activeTabId.value = tab.id
        connectTabInternal(tab.id, host, buffer)
        return tab.id
    }

    fun reconnectTab(tabId: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val buffer = getScreenBuffer(tabId)
        buffer.feed("\r\n\u001B[33mReconnecting to ${tab.host.hostname}...\u001B[0m\r\n")
        updateTab(tabId) { it.copy(isConnecting = true, isConnected = false, renderedVersion = it.renderedVersion + 1) }
        connectTabInternal(tabId, tab.host, buffer)
    }

    private fun connectTabInternal(tabId: String, host: HostConfig, buffer: Vt100ScreenBuffer) {
        syncForegroundService()
        sshEngine.connectShell(
            tabId = tabId,
            host = host,
            cols = buffer.cols,
            rows = buffer.rows,
            onConnected = {
                buffer.feed("\u001B[32mConnected.\u001B[0m\r\n")
                updateTab(tabId) { it.copy(isConnected = true, isConnecting = false, renderedVersion = it.renderedVersion + 1) }
                syncForegroundService()
            },
            onOutput = { chunk ->
                buffer.feed(chunk)
                updateTab(tabId) { it.copy(renderedVersion = it.renderedVersion + 1) }
            },
            onHostKeyMismatch = { mismatch ->
                buffer.feed("\r\n\u001B[31m[MITM Warning] Host key changed!\u001B[0m\r\n")
                _mismatchPrompt.value = HostKeyMismatchPrompt(mismatch.hostKeyId, mismatch.expected, mismatch.actual)
                updateTab(tabId) { it.copy(isConnected = false, isConnecting = false, renderedVersion = it.renderedVersion + 1) }
                syncForegroundService()
            },
            onError = { err ->
                buffer.feed("\r\n\u001B[31m[Error] $err\u001B[0m\r\n")
                updateTab(tabId) { it.copy(isConnected = false, isConnecting = false, errorMessage = err, renderedVersion = it.renderedVersion + 1) }
                syncForegroundService()
            },
            onDisconnected = {
                buffer.feed("\r\n\u001B[33m[Session closed]\u001B[0m\r\n")
                updateTab(tabId) { it.copy(isConnected = false, isConnecting = false, renderedVersion = it.renderedVersion + 1) }
                syncForegroundService()
            }
        )
    }

    fun selectTab(tabId: String) { _activeTabId.value = tabId }

    fun closeTab(tabId: String) {
        sshEngine.disconnectShell(tabId)
        screenBuffers.remove(tabId)
        val remaining = _tabs.value.filterNot { it.id == tabId }
        _tabs.value = remaining
        if (_activeTabId.value == tabId) _activeTabId.value = remaining.lastOrNull()?.id
        syncForegroundService()
    }

    fun resizeActiveTerminal(cols: Int, rows: Int) {
        val tabId = _activeTabId.value ?: return
        val buf = getScreenBuffer(tabId)
        if (buf.cols != cols || buf.rows != rows) {
            buf.resize(cols, rows)
            sshEngine.resizeShell(tabId, cols, rows)
            updateTab(tabId) { it.copy(renderedVersion = it.renderedVersion + 1) }
        }
    }

    fun sendCommand(text: String, recordHistory: Boolean = false) {
        val tabId = _activeTabId.value ?: return
        sshEngine.sendToShell(tabId, text)
        if (recordHistory) {
            val trimmed = text.trim()
            if (trimmed.isNotEmpty()) {
                val updated = listOf(trimmed) + _history.value.filterNot { it == trimmed }
                _history.value = updated.take(100)
                vault.saveHistory(_history.value)
            }
        }
    }

    fun sendBytes(bytes: ByteArray) {
        val tabId = _activeTabId.value ?: return
        sshEngine.sendBytesToShell(tabId, bytes)
    }

    fun clearActiveTerminal() {
        val tabId = _activeTabId.value ?: return
        getScreenBuffer(tabId).clearAll()
        updateTab(tabId) { it.copy(renderedVersion = it.renderedVersion + 1) }
    }

    private fun updateTab(tabId: String, transform: (TerminalTab) -> TerminalTab) {
        _tabs.update { list -> list.map { if (it.id == tabId) transform(it) else it } }
    }

    // --- Keychain ---
    fun generateAndSaveKey(label: String, algorithm: String, passphrase: String) {
        viewModelScope.launch {
            sshEngine.generateKeyPair(label, algorithm, passphrase)
                .onSuccess { key ->
                    val updated = listOf(key) + _keys.value
                    _keys.value = updated
                    vault.saveKeys(updated)
                    _toastMessage.value = "Key ${key.algorithm} '${key.label}' dibuat"
                }
                .onFailure { _toastMessage.value = "Gagal buat key: ${it.message}" }
        }
    }

    fun deleteKey(keyId: String) {
        val updated = _keys.value.filterNot { it.id == keyId }
        _keys.value = updated
        vault.saveKeys(updated)
    }

    // --- Port Forwarding ---
    fun upsertTunnel(rule: PortForwardRule) {
        val updated = _tunnels.value.toMutableList()
        val idx = updated.indexOfFirst { it.id == rule.id }
        if (idx >= 0) updated[idx] = rule else updated.add(0, rule)
        _tunnels.value = updated
        vault.saveTunnels(updated)
    }

    fun deleteTunnel(ruleId: String) {
        sshEngine.stopTunnel(ruleId)
        _activeTunnelIds.value = sshEngine.activeTunnelIds()
        val updated = _tunnels.value.filterNot { it.id == ruleId }
        _tunnels.value = updated
        vault.saveTunnels(updated)
        syncForegroundService()
    }

    fun toggleTunnel(rule: PortForwardRule) {
        if (rule.id in _activeTunnelIds.value) {
            sshEngine.stopTunnel(rule.id)
            _activeTunnelIds.value = sshEngine.activeTunnelIds()
            syncForegroundService()
            _toastMessage.value = "Tunnel '${rule.label}' dihentikan"
        } else {
            val host = _hosts.value.firstOrNull { it.id == rule.hostId } ?: run {
                _toastMessage.value = "Host tunnel tidak ditemukan"
                return
            }
            viewModelScope.launch {
                sshEngine.startTunnel(rule, host)
                    .onSuccess {
                        _activeTunnelIds.value = sshEngine.activeTunnelIds()
                        syncForegroundService()
                        _toastMessage.value = "Tunnel '${rule.label}' aktif di port ${rule.localPort}"
                    }
                    .onFailure { _toastMessage.value = "Gagal mulai tunnel: ${it.message}" }
            }
        }
    }

    // --- SFTP + Inline Text Editor + Local Dual-Pane ---
    fun refreshLocalFiles() {
        val dir = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        _localFiles.value = dir.listFiles()?.sortedBy { it.name.lowercase() } ?: emptyList()
    }

    fun selectSftpHost(hostId: String) {
        _selectedSftpHostId.value = hostId
        _sftpPath.value = "/"
        loadSftpDirectory("/")
    }

    fun loadSftpDirectory(path: String = _sftpPath.value) {
        val host = _hosts.value.firstOrNull { it.id == _selectedSftpHostId.value } ?: return
        _sftpLoading.value = true
        _sftpError.value = null
        viewModelScope.launch {
            sshEngine.listSftpDirectory(host, path)
                .onSuccess { entries ->
                    _sftpPath.value = path
                    _sftpEntries.value = entries
                }
                .onFailure { _sftpError.value = it.message ?: "Gagal membuka SFTP" }
            _sftpLoading.value = false
        }
    }

    fun navigateSftpUp() {
        val current = _sftpPath.value.trimEnd('/')
        if (current.isEmpty()) return
        loadSftpDirectory(current.substringBeforeLast('/', "").ifEmpty { "/" })
    }

    fun openRemoteFileForEdit(entry: SftpEntry) {
        val host = _hosts.value.firstOrNull { it.id == _selectedSftpHostId.value } ?: return
        viewModelScope.launch {
            _toastMessage.value = "Membuka ${entry.name}..."
            sshEngine.readSftpTextFile(host, entry.fullPath)
                .onSuccess { text -> _editingRemoteFile.value = entry to text }
                .onFailure { _toastMessage.value = "Gagal buka file: ${it.message}" }
        }
    }

    fun dismissRemoteEditor() { _editingRemoteFile.value = null }

    fun saveRemoteEditedFile(entry: SftpEntry, newContent: String) {
        val host = _hosts.value.firstOrNull { it.id == _selectedSftpHostId.value } ?: return
        viewModelScope.launch {
            sshEngine.writeSftpTextFile(host, entry.fullPath, newContent)
                .onSuccess {
                    _editingRemoteFile.value = null
                    _toastMessage.value = "Tersimpan ke server: ${entry.name}"
                    loadSftpDirectory(_sftpPath.value)
                }
                .onFailure { _toastMessage.value = "Gagal simpan: ${it.message}" }
        }
    }

    fun uploadLocalFileToSftp(file: File) {
        val host = _hosts.value.firstOrNull { it.id == _selectedSftpHostId.value } ?: return
        viewModelScope.launch {
            _transferState.value = TransferState(true, "Uploading ${file.name}", 0)
            sshEngine.uploadSftpFile(
                host = host,
                remoteDir = _sftpPath.value,
                fileName = file.name,
                inputStream = file.inputStream(),
                totalBytes = file.length(),
                onProgress = { pct -> _transferState.update { it.copy(progressPercent = pct) } }
            ).onSuccess {
                _toastMessage.value = "Upload selesai: ${file.name}"
                loadSftpDirectory(_sftpPath.value)
            }.onFailure { _toastMessage.value = "Upload gagal: ${it.message}" }
            _transferState.value = TransferState(false)
        }
    }

    fun downloadRemoteToLocalFolder(entry: SftpEntry) {
        val host = _hosts.value.firstOrNull { it.id == _selectedSftpHostId.value } ?: return
        val dir = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        val outFile = File(dir, entry.name)
        viewModelScope.launch {
            _transferState.value = TransferState(true, "Downloading ${entry.name}", 0)
            sshEngine.downloadSftpFile(
                host = host,
                remotePath = entry.fullPath,
                outputStream = outFile.outputStream(),
                totalBytes = entry.sizeBytes,
                onProgress = { pct -> _transferState.update { it.copy(progressPercent = pct) } }
            ).onSuccess {
                _toastMessage.value = "Disimpan ke lokal: ${entry.name}"
                refreshLocalFiles()
            }.onFailure { _toastMessage.value = "Download gagal: ${it.message}" }
            _transferState.value = TransferState(false)
        }
    }

    fun uploadUriToSftp(context: Context, uri: Uri) {
        val host = _hosts.value.firstOrNull { it.id == _selectedSftpHostId.value } ?: return
        val resolver = context.contentResolver
        var fileName = "upload.bin"
        var size = -1L
        resolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) fileName = cursor.getString(nameIdx) ?: fileName
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        val inputStream = resolver.openInputStream(uri) ?: return
        viewModelScope.launch {
            _transferState.value = TransferState(true, "Uploading $fileName", 0)
            sshEngine.uploadSftpFile(
                host = host,
                remoteDir = _sftpPath.value,
                fileName = fileName,
                inputStream = inputStream,
                totalBytes = size,
                onProgress = { pct -> _transferState.update { it.copy(progressPercent = pct) } }
            ).onSuccess {
                _toastMessage.value = "Upload selesai: $fileName"
                loadSftpDirectory(_sftpPath.value)
            }.onFailure { _toastMessage.value = "Upload gagal: ${it.message}" }
            _transferState.value = TransferState(false)
        }
    }

    fun downloadSftpEntryToUri(context: Context, entry: SftpEntry, targetUri: Uri) {
        val host = _hosts.value.firstOrNull { it.id == _selectedSftpHostId.value } ?: return
        val outputStream = context.contentResolver.openOutputStream(targetUri) ?: return
        viewModelScope.launch {
            _transferState.value = TransferState(true, "Downloading ${entry.name}", 0)
            sshEngine.downloadSftpFile(
                host = host,
                remotePath = entry.fullPath,
                outputStream = outputStream,
                totalBytes = entry.sizeBytes,
                onProgress = { pct -> _transferState.update { it.copy(progressPercent = pct) } }
            ).onSuccess { _toastMessage.value = "Download selesai: ${entry.name}" }
                .onFailure { _toastMessage.value = "Download gagal: ${it.message}" }
            _transferState.value = TransferState(false)
        }
    }

    fun createRemoteFolder(folderName: String) {
        val host = _hosts.value.firstOrNull { it.id == _selectedSftpHostId.value } ?: return
        if (folderName.isBlank()) return
        viewModelScope.launch {
            sshEngine.createSftpFolder(host, _sftpPath.value, folderName.trim())
                .onSuccess {
                    _toastMessage.value = "Folder '$folderName' dibuat"
                    loadSftpDirectory(_sftpPath.value)
                }
                .onFailure { _toastMessage.value = "Gagal buat folder: ${it.message}" }
        }
    }

    fun deleteRemoteEntry(entry: SftpEntry) {
        val host = _hosts.value.firstOrNull { it.id == _selectedSftpHostId.value } ?: return
        viewModelScope.launch {
            sshEngine.deleteSftpEntry(host, entry)
                .onSuccess {
                    _toastMessage.value = "Terhapus: ${entry.name}"
                    loadSftpDirectory(_sftpPath.value)
                }
                .onFailure { _toastMessage.value = "Gagal hapus: ${it.message}" }
        }
    }

    // --- Snippets ---
    fun upsertSnippet(snippet: SnippetItem) {
        val updated = _snippets.value.toMutableList()
        val idx = updated.indexOfFirst { it.id == snippet.id }
        if (idx >= 0) updated[idx] = snippet else updated.add(0, snippet)
        _snippets.value = updated
        vault.saveSnippets(updated)
    }

    fun toggleSnippetMultiHost(snippetId: String, enabled: Boolean) {
        val updated = _snippets.value.map {
            if (it.id == snippetId) it.copy(runOnMultipleHosts = enabled) else it
        }
        _snippets.value = updated
        vault.saveSnippets(updated)
    }

    fun deleteSnippet(snippetId: String) {
        val updated = _snippets.value.filterNot { it.id == snippetId }
        _snippets.value = updated
        vault.saveSnippets(updated)
    }

    fun executeSnippetOnActiveTab(snippet: SnippetItem): Boolean {
        val tabId = _activeTabId.value ?: return false
        sshEngine.sendToShell(tabId, snippet.command + "\r")
        return true
    }

    fun executeSnippetOnMultipleHosts(snippet: SnippetItem, targetHosts: List<HostConfig>) {
        if (targetHosts.isEmpty()) return
        viewModelScope.launch {
            _batchResult.value = "Menjalankan '${snippet.title}' di ${targetHosts.size} host..."
            val builder = StringBuilder()
            for (host in targetHosts) {
                builder.append("=== ${host.label} (${host.hostname}) ===\n")
                sshEngine.executeOneShot(host, snippet.command)
                    .onSuccess { builder.append(it).append("\n\n") }
                    .onFailure { builder.append("[Error] ${it.message}\n\n") }
            }
            _batchResult.value = builder.toString().trimEnd()
        }
    }

    // --- Encrypted Backup & GitHub Private Gist Cloud Sync ---
    fun exportVault(passphrase: String): Result<String> = runCatching {
        require(passphrase.length >= 4) { "Passphrase minimal 4 karakter" }
        vault.exportEncryptedVault(passphrase)
    }

    fun importVault(encoded: String, passphrase: String): Result<Unit> = runCatching {
        val backup = vault.importEncryptedVault(encoded, passphrase)
        applyBackup(backup)
    }

    fun pushCloudSync() {
        val s = _settings.value
        viewModelScope.launch {
            vault.pushVaultToGitHubGist(s.githubGistToken, s.githubGistId, s.cloudSyncPassphrase)
                .onSuccess { newGistId ->
                    updateSettings { it.copy(githubGistId = newGistId) }
                    _toastMessage.value = "Cloud Sync berhasil (Gist ID: $newGistId)"
                }
                .onFailure { _toastMessage.value = "Cloud Push gagal: ${it.message}" }
        }
    }

    fun pullCloudSync() {
        val s = _settings.value
        viewModelScope.launch {
            vault.pullVaultFromGitHubGist(s.githubGistToken, s.githubGistId, s.cloudSyncPassphrase)
                .onSuccess { backup ->
                    applyBackup(backup)
                    _toastMessage.value = "Cloud Pull berhasil dipulihkan!"
                }
                .onFailure { _toastMessage.value = "Cloud Pull gagal: ${it.message}" }
        }
    }

    private fun applyBackup(backup: com.terminus.ssh.data.VaultBackup) {
        _hosts.value = backup.hosts
        _snippets.value = backup.snippets
        _keys.value = backup.keys
        _tunnels.value = backup.tunnels
        _knownHosts.value = backup.knownHosts
        refreshAllPings()
    }

    override fun onCleared() {
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        sshEngine.disconnectAll()
        SshForegroundService.updateStatus(appContext, 0, 0)
        super.onCleared()
    }
}
