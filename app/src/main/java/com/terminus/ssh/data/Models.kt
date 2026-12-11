package com.terminus.ssh.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class OsType(val displayName: String, val badgeText: String, val colorHex: Long) {
    UBUNTU("Ubuntu", "UB", 0xFFE95420),
    DEBIAN("Debian", "DB", 0xFFD70A53),
    CENTOS("CentOS", "CO", 0xFF932279),
    RASPBERRY_PI("Raspberry Pi", "RP", 0xFFC51A4A),
    LINUX("Linux", "LX", 0xFF38BDF8)
}

@Serializable
enum class AuthType {
    PASSWORD,
    PRIVATE_KEY
}

@Serializable
enum class TerminalThemePreset(val label: String) {
    TERMINUS_DARK("Terminus Dark"),
    DRACULA("Dracula"),
    MONOKAI("Monokai"),
    SOLARIZED_DARK("Solarized Dark")
}

@Serializable
enum class ForwardType(val label: String) {
    LOCAL("Local (-L)"),
    REMOTE("Remote (-R)"),
    DYNAMIC_SOCKS5("Dynamic SOCKS5 (-D)")
}

@Serializable
data class SshKeyItem(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val algorithm: String = "ED25519",
    val publicKey: String,
    val privateKey: String,
    val passphrase: String = ""
)

@Serializable
data class HostConfig(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val hostname: String,
    val port: Int = 22,
    val username: String = "root",
    val authType: AuthType = AuthType.PASSWORD,
    val password: String = "",
    val privateKey: String = "",
    val passphrase: String = "",
    val keyId: String? = null,
    val jumpHostId: String? = null,
    val autoReconnect: Boolean = true,
    val group: String = "Production",
    val osType: OsType = OsType.UBUNTU,
    val defaultProtocol: String = "SSH"
)

@Serializable
data class SnippetItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val tag: String,
    val command: String,
    val runOnMultipleHosts: Boolean = false
)

@Serializable
data class PortForwardRule(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val hostId: String,
    val type: ForwardType = ForwardType.LOCAL,
    val localPort: Int = 8080,
    val remoteHost: String = "127.0.0.1",
    val remotePort: Int = 80
)

@Serializable
data class AppSettings(
    val biometricLockEnabled: Boolean = false,
    val strictHostKeyWarning: Boolean = true,
    val terminalTheme: TerminalThemePreset = TerminalThemePreset.TERMINUS_DARK,
    val terminalFontSizeSp: Float = 13f,
    val keepAliveServiceEnabled: Boolean = true,
    val githubGistToken: String = "",
    val githubGistId: String = "",
    val cloudSyncPassphrase: String = ""
)

@Serializable
data class VaultBackup(
    val version: Int = 2,
    val hosts: List<HostConfig>,
    val snippets: List<SnippetItem>,
    val keys: List<SshKeyItem> = emptyList(),
    val tunnels: List<PortForwardRule> = emptyList(),
    val knownHosts: Map<String, String> = emptyMap()
)

data class HostPingStatus(
    val isOnline: Boolean,
    val latencyMs: Long?
)

data class TerminalTab(
    val id: String = UUID.randomUUID().toString(),
    val host: HostConfig,
    val isConnected: Boolean = false,
    val isConnecting: Boolean = true,
    val renderedVersion: Long = 0L,
    val errorMessage: String? = null
)

data class SftpEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedEpochSec: Long
)

data class TransferState(
    val active: Boolean = false,
    val label: String = "",
    val progressPercent: Int = 0
)

data class HostKeyMismatchPrompt(
    val hostKeyId: String,
    val expectedFingerprint: String,
    val actualFingerprint: String
)
