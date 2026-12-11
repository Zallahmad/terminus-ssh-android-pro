package com.terminus.ssh.ssh

import android.util.Base64
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpProgressMonitor
import com.terminus.ssh.data.AuthType
import com.terminus.ssh.data.ForwardType
import com.terminus.ssh.data.HostConfig
import com.terminus.ssh.data.HostPingStatus
import com.terminus.ssh.data.PortForwardRule
import com.terminus.ssh.data.SftpEntry
import com.terminus.ssh.data.SshKeyItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.Properties
import java.util.Vector
import java.util.concurrent.ConcurrentHashMap

class HostKeyMismatchException(
    val hostKeyId: String,
    val expected: String,
    val actual: String
) : Exception("WARNING: Host key berubah untuk $hostKeyId! Kemungkinan MITM.")

class SessionBundle(
    val primary: Session,
    val jump: Session? = null
) {
    fun disconnect() {
        runCatching { primary.disconnect() }
        runCatching { jump?.disconnect() }
    }
}

class ActiveShellConnection(
    val bundle: SessionBundle,
    val channel: ChannelShell,
    val outputStream: OutputStream,
    val readerJob: Job
) {
    fun close() {
        readerJob.cancel()
        runCatching { outputStream.close() }
        runCatching { channel.disconnect() }
        bundle.disconnect()
    }
}

class ActiveTunnel(
    val rule: PortForwardRule,
    val bundle: SessionBundle,
    val socks5Proxy: Socks5Proxy? = null
) {
    fun stop() {
        socks5Proxy?.stop()
        bundle.disconnect()
    }
}

class SshEngine(
    private val scope: CoroutineScope,
    private val resolveKeyById: (String) -> SshKeyItem?,
    private val resolveHostById: (String) -> HostConfig?,
    private val getKnownHosts: () -> Map<String, String>,
    private val saveKnownHost: (String, String) -> Unit,
    private val isStrictKnownHostsEnabled: () -> Boolean
) {
    private val shellConnections = ConcurrentHashMap<String, ActiveShellConnection>()
    private val activeTunnels = ConcurrentHashMap<String, ActiveTunnel>()

    fun activeShellCount(): Int = shellConnections.size
    fun activeTunnelIds(): Set<String> = activeTunnels.keys.toSet()

    private fun configureAndConnectSession(
        host: HostConfig,
        connectHostname: String = host.hostname,
        connectPort: Int = host.port,
        timeoutMs: Int = 12_000
    ): Session {
        val jsch = JSch()
        if (host.authType == AuthType.PRIVATE_KEY) {
            val keyFromVault = host.keyId?.let { resolveKeyById(it) }
            val keyText = keyFromVault?.privateKey?.takeIf { it.isNotBlank() } ?: host.privateKey
            val passText = keyFromVault?.passphrase?.takeIf { it.isNotEmpty() } ?: host.passphrase
            if (keyText.isNotBlank()) {
                val keyBytes = keyText.trim().toByteArray(Charsets.UTF_8)
                val passBytes = passText.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8)
                jsch.addIdentity("key_${host.id}", keyBytes, null, passBytes)
            }
        }
        val session = jsch.getSession(host.username, connectHostname, connectPort)
        if (host.authType == AuthType.PASSWORD && host.password.isNotEmpty()) {
            session.setPassword(host.password)
        }
        val config = Properties().apply {
            put("StrictHostKeyChecking", "no")
            put("PreferredAuthentications", "publickey,keyboard-interactive,password")
        }
        session.setConfig(config)
        session.serverAliveInterval = 25_000
        session.serverAliveCountMax = 4
        session.connect(timeoutMs)

        // TOFU Known Hosts SHA-256 fingerprint check
        val hostKey = session.hostKey
        if (hostKey != null) {
            val digest = MessageDigest.getInstance("SHA-256").digest(Base64.decode(hostKey.key, Base64.NO_WRAP))
            val fp = "SHA256:" + Base64.encodeToString(digest, Base64.NO_WRAP)
            val id = "${host.hostname}:${host.port}"
            val known = getKnownHosts()[id]
            if (known == null) {
                saveKnownHost(id, fp)
            } else if (known != fp && isStrictKnownHostsEnabled()) {
                session.disconnect()
                throw HostKeyMismatchException(id, known, fp)
            }
        }
        return session
    }

    private fun openSessionBundle(host: HostConfig): SessionBundle {
        val jumpHost = host.jumpHostId?.takeIf { it != host.id }?.let { resolveHostById(it) }
        return if (jumpHost != null) {
            val jumpSession = configureAndConnectSession(jumpHost)
            val assignedLocalPort = jumpSession.setPortForwardingL(0, host.hostname, host.port)
            val targetSession = configureAndConnectSession(
                host = host,
                connectHostname = "127.0.0.1",
                connectPort = assignedLocalPort
            )
            SessionBundle(primary = targetSession, jump = jumpSession)
        } else {
            SessionBundle(primary = configureAndConnectSession(host))
        }
    }

    suspend fun generateKeyPair(label: String, algorithm: String, passphrase: String): Result<SshKeyItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val jsch = JSch()
                val type = if (algorithm.equals("RSA", ignoreCase = true)) KeyPair.RSA else KeyPair.ED25519
                val size = if (type == KeyPair.RSA) 4096 else 256
                val kpair = KeyPair.genKeyPair(jsch, type, size)
                val privOut = ByteArrayOutputStream()
                val pubOut = ByteArrayOutputStream()
                if (passphrase.isNotEmpty()) {
                    kpair.writePrivateKey(privOut, passphrase.toByteArray(Charsets.UTF_8))
                } else {
                    kpair.writePrivateKey(privOut)
                }
                kpair.writePublicKey(pubOut, "$label@terminus-android")
                kpair.dispose()
                SshKeyItem(
                    label = label.trim(),
                    algorithm = if (type == KeyPair.RSA) "RSA-4096" else "ED25519",
                    publicKey = pubOut.toString("UTF-8").trim(),
                    privateKey = privOut.toString("UTF-8").trim(),
                    passphrase = passphrase
                )
            }
        }

    suspend fun pingHost(host: HostConfig, timeoutMs: Int = 2000): HostPingStatus =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host.hostname, host.port), timeoutMs)
                }
                HostPingStatus(isOnline = true, latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1))
            } catch (_: Exception) {
                HostPingStatus(isOnline = false, latencyMs = null)
            }
        }

    fun connectShell(
        tabId: String,
        host: HostConfig,
        cols: Int,
        rows: Int,
        onConnected: () -> Unit,
        onOutput: (String) -> Unit,
        onHostKeyMismatch: (HostKeyMismatchException) -> Unit,
        onError: (String) -> Unit,
        onDisconnected: () -> Unit
    ) {
        scope.launch(Dispatchers.IO) {
            try {
                val bundle = openSessionBundle(host)
                val channel = bundle.primary.openChannel("shell") as ChannelShell
                channel.setPtyType("xterm-256color", cols, rows, cols * 8, rows * 16)
                val inputStream = channel.inputStream
                val outputStream = channel.outputStream
                channel.connect(10_000)

                val readerJob = scope.launch(Dispatchers.IO) {
                    val buffer = ByteArray(4096)
                    try {
                        while (isActive && !channel.isClosed) {
                            val read = inputStream.read(buffer)
                            if (read <= 0) break
                            onOutput(String(buffer, 0, read, Charsets.UTF_8))
                        }
                    } catch (e: Exception) {
                        if (isActive) onError(e.message ?: "Koneksi terputus")
                    } finally {
                        onDisconnected()
                    }
                }

                shellConnections[tabId] = ActiveShellConnection(bundle, channel, outputStream, readerJob)
                onConnected()
            } catch (mismatch: HostKeyMismatchException) {
                onHostKeyMismatch(mismatch)
            } catch (e: Exception) {
                onError(e.message ?: "Gagal terhubung ke ${host.hostname}:${host.port}")
            }
        }
    }

    fun resizeShell(tabId: String, cols: Int, rows: Int) {
        val conn = shellConnections[tabId] ?: return
        scope.launch(Dispatchers.IO) {
            runCatching { conn.channel.setPtySize(cols, rows, cols * 8, rows * 16) }
        }
    }

    fun sendToShell(tabId: String, text: String) {
        val conn = shellConnections[tabId] ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                conn.outputStream.write(text.toByteArray(Charsets.UTF_8))
                conn.outputStream.flush()
            }
        }
    }

    fun sendBytesToShell(tabId: String, bytes: ByteArray) {
        val conn = shellConnections[tabId] ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                conn.outputStream.write(bytes)
                conn.outputStream.flush()
            }
        }
    }

    fun disconnectShell(tabId: String) {
        shellConnections.remove(tabId)?.close()
    }

    // --- Port Forwarding (-L, -R, -D SOCKS5) ---
    suspend fun startTunnel(rule: PortForwardRule, host: HostConfig): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                stopTunnel(rule.id)
                val bundle = openSessionBundle(host)
                val socks = when (rule.type) {
                    ForwardType.LOCAL -> {
                        bundle.primary.setPortForwardingL("127.0.0.1", rule.localPort, rule.remoteHost, rule.remotePort)
                        null
                    }
                    ForwardType.REMOTE -> {
                        bundle.primary.setPortForwardingR(rule.remotePort, rule.remoteHost, rule.localPort)
                        null
                    }
                    ForwardType.DYNAMIC_SOCKS5 -> {
                        Socks5Proxy(bundle.primary, rule.localPort, scope).also { it.start() }
                    }
                }
                activeTunnels[rule.id] = ActiveTunnel(rule, bundle, socks)
            }
        }

    fun stopTunnel(ruleId: String) {
        activeTunnels.remove(ruleId)?.stop()
    }

    fun disconnectAll() {
        shellConnections.values.forEach { it.close() }
        shellConnections.clear()
        activeTunnels.values.forEach { it.stop() }
        activeTunnels.clear()
    }

    suspend fun executeOneShot(host: HostConfig, command: String): Result<String> =
        withContext(Dispatchers.IO) {
            var bundle: SessionBundle? = null
            var channel: ChannelExec? = null
            try {
                bundle = openSessionBundle(host)
                channel = bundle.primary.openChannel("exec") as ChannelExec
                channel.setCommand(command)
                val out = ByteArrayOutputStream()
                val err = ByteArrayOutputStream()
                channel.outputStream = out
                channel.setErrStream(err)
                channel.connect(10_000)
                while (!channel.isClosed) Thread.sleep(50)
                val stdOut = out.toString("UTF-8")
                val stdErr = err.toString("UTF-8")
                val combined = buildString {
                    if (stdOut.isNotBlank()) append(stdOut.trimEnd())
                    if (stdErr.isNotBlank()) {
                        if (isNotEmpty()) append("\n")
                        append("[stderr] ").append(stdErr.trimEnd())
                    }
                }.ifBlank { "(exit ${channel.exitStatus})" }
                Result.success(combined)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { channel?.disconnect() }
                bundle?.disconnect()
            }
        }

    // --- SFTP ---
    suspend fun listSftpDirectory(host: HostConfig, path: String): Result<List<SftpEntry>> =
        withContext(Dispatchers.IO) {
            var bundle: SessionBundle? = null
            var sftp: ChannelSftp? = null
            try {
                bundle = openSessionBundle(host)
                sftp = bundle.primary.openChannel("sftp") as ChannelSftp
                sftp.connect(10_000)
                val normalized = if (path.isBlank()) "/" else path
                @Suppress("UNCHECKED_CAST")
                val rawList = sftp.ls(normalized) as Vector<ChannelSftp.LsEntry>
                val entries = rawList
                    .filter { it.filename != "." && it.filename != ".." }
                    .map { item ->
                        val full = if (normalized.endsWith("/")) normalized + item.filename else "$normalized/${item.filename}"
                        SftpEntry(
                            name = item.filename,
                            fullPath = full,
                            isDirectory = item.attrs.isDir,
                            sizeBytes = item.attrs.size,
                            modifiedEpochSec = item.attrs.mTime.toLong()
                        )
                    }
                    .sortedWith(compareByDescending<SftpEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
                Result.success(entries)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { sftp?.disconnect() }
                bundle?.disconnect()
            }
        }

    suspend fun readSftpTextFile(host: HostConfig, remotePath: String, maxBytes: Int = 256 * 1024): Result<String> =
        withContext(Dispatchers.IO) {
            var bundle: SessionBundle? = null
            var sftp: ChannelSftp? = null
            try {
                bundle = openSessionBundle(host)
                sftp = bundle.primary.openChannel("sftp") as ChannelSftp
                sftp.connect(10_000)
                val out = ByteArrayOutputStream()
                sftp.get(remotePath, out)
                val bytes = out.toByteArray()
                require(bytes.size <= maxBytes) { "File terlalu besar untuk editor teks (>256 KB)" }
                Result.success(String(bytes, Charsets.UTF_8))
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { sftp?.disconnect() }
                bundle?.disconnect()
            }
        }

    suspend fun writeSftpTextFile(host: HostConfig, remotePath: String, content: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            var bundle: SessionBundle? = null
            var sftp: ChannelSftp? = null
            try {
                bundle = openSessionBundle(host)
                sftp = bundle.primary.openChannel("sftp") as ChannelSftp
                sftp.connect(10_000)
                ByteArrayInputStream(content.toByteArray(Charsets.UTF_8)).use { input ->
                    sftp.put(input, remotePath, ChannelSftp.OVERWRITE)
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { sftp?.disconnect() }
                bundle?.disconnect()
            }
        }

    suspend fun uploadSftpFile(
        host: HostConfig,
        remoteDir: String,
        fileName: String,
        inputStream: InputStream,
        totalBytes: Long,
        onProgress: (Int) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        var bundle: SessionBundle? = null
        var sftp: ChannelSftp? = null
        try {
            bundle = openSessionBundle(host)
            sftp = bundle.primary.openChannel("sftp") as ChannelSftp
            sftp.connect(10_000)
            val remotePath = if (remoteDir.endsWith("/")) "$remoteDir$fileName" else "$remoteDir/$fileName"
            val monitor = progressMonitor(totalBytes, onProgress)
            inputStream.use { sftp.put(it, remotePath, monitor) }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { sftp?.disconnect() }
            bundle?.disconnect()
        }
    }

    suspend fun downloadSftpFile(
        host: HostConfig,
        remotePath: String,
        outputStream: OutputStream,
        totalBytes: Long,
        onProgress: (Int) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        var bundle: SessionBundle? = null
        var sftp: ChannelSftp? = null
        try {
            bundle = openSessionBundle(host)
            sftp = bundle.primary.openChannel("sftp") as ChannelSftp
            sftp.connect(10_000)
            val monitor = progressMonitor(totalBytes, onProgress)
            outputStream.use { sftp.get(remotePath, it, monitor) }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { sftp?.disconnect() }
            bundle?.disconnect()
        }
    }

    suspend fun deleteSftpEntry(host: HostConfig, entry: SftpEntry): Result<Unit> =
        withContext(Dispatchers.IO) {
            var bundle: SessionBundle? = null
            var sftp: ChannelSftp? = null
            try {
                bundle = openSessionBundle(host)
                sftp = bundle.primary.openChannel("sftp") as ChannelSftp
                sftp.connect(10_000)
                if (entry.isDirectory) sftp.rmdir(entry.fullPath) else sftp.rm(entry.fullPath)
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { sftp?.disconnect() }
                bundle?.disconnect()
            }
        }

    suspend fun createSftpFolder(host: HostConfig, remoteDir: String, folderName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            var bundle: SessionBundle? = null
            var sftp: ChannelSftp? = null
            try {
                bundle = openSessionBundle(host)
                sftp = bundle.primary.openChannel("sftp") as ChannelSftp
                sftp.connect(10_000)
                val target = if (remoteDir.endsWith("/")) "$remoteDir$folderName" else "$remoteDir/$folderName"
                sftp.mkdir(target)
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { sftp?.disconnect() }
                bundle?.disconnect()
            }
        }

    private fun progressMonitor(totalBytes: Long, onProgress: (Int) -> Unit) = object : SftpProgressMonitor {
        private var transferred = 0L
        override fun init(op: Int, src: String?, dest: String?, max: Long) { onProgress(0) }
        override fun count(count: Long): Boolean {
            transferred += count
            if (totalBytes > 0) onProgress(((transferred * 100) / totalBytes).toInt().coerceIn(0, 100))
            return true
        }
        override fun end() { onProgress(100) }
    }
}
