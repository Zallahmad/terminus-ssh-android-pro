package com.terminus.ssh.data

import android.content.Context
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class VaultRepository(context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val prefs = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "terminus_pro_encrypted_vault",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun loadHosts(): List<HostConfig> {
        val raw = prefs.getString(KEY_HOSTS, null) ?: return defaultHosts()
        return runCatching { json.decodeFromString<List<HostConfig>>(raw) }.getOrDefault(defaultHosts())
    }

    fun saveHosts(hosts: List<HostConfig>) {
        prefs.edit().putString(KEY_HOSTS, json.encodeToString(hosts)).apply()
    }

    fun loadSnippets(): List<SnippetItem> {
        val raw = prefs.getString(KEY_SNIPPETS, null) ?: return defaultSnippets()
        return runCatching { json.decodeFromString<List<SnippetItem>>(raw) }.getOrDefault(defaultSnippets())
    }

    fun saveSnippets(snippets: List<SnippetItem>) {
        prefs.edit().putString(KEY_SNIPPETS, json.encodeToString(snippets)).apply()
    }

    fun loadKeys(): List<SshKeyItem> {
        val raw = prefs.getString(KEY_KEYS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<SshKeyItem>>(raw) }.getOrDefault(emptyList())
    }

    fun saveKeys(keys: List<SshKeyItem>) {
        prefs.edit().putString(KEY_KEYS, json.encodeToString(keys)).apply()
    }

    fun loadTunnels(): List<PortForwardRule> {
        val raw = prefs.getString(KEY_TUNNELS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<PortForwardRule>>(raw) }.getOrDefault(emptyList())
    }

    fun saveTunnels(tunnels: List<PortForwardRule>) {
        prefs.edit().putString(KEY_TUNNELS, json.encodeToString(tunnels)).apply()
    }

    fun loadKnownHosts(): Map<String, String> {
        val raw = prefs.getString(KEY_KNOWN_HOSTS, null) ?: return emptyMap()
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
    }

    fun saveKnownHosts(map: Map<String, String>) {
        prefs.edit().putString(KEY_KNOWN_HOSTS, json.encodeToString(map)).apply()
    }

    fun loadHistory(): List<String> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return defaultHistory()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(defaultHistory())
    }

    fun saveHistory(history: List<String>) {
        prefs.edit().putString(KEY_HISTORY, json.encodeToString(history.distinct().take(100))).apply()
    }

    fun loadSettings(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings()
        return runCatching { json.decodeFromString<AppSettings>(raw) }.getOrDefault(AppSettings())
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit().putString(KEY_SETTINGS, json.encodeToString(settings)).apply()
    }

    fun exportEncryptedVault(passphrase: String): String {
        val payload = json.encodeToString(
            VaultBackup(
                hosts = loadHosts(),
                snippets = loadSnippets(),
                keys = loadKeys(),
                tunnels = loadTunnels(),
                knownHosts = loadKnownHosts()
            )
        ).toByteArray(Charsets.UTF_8)

        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(payload)

        return Base64.encodeToString(salt + iv + encrypted, Base64.NO_WRAP)
    }

    fun importEncryptedVault(encoded: String, passphrase: String): VaultBackup {
        val combined = Base64.decode(encoded.trim(), Base64.NO_WRAP)
        require(combined.size > 28) { "Format vault tidak valid" }
        val salt = combined.copyOfRange(0, 16)
        val iv = combined.copyOfRange(16, 28)
        val ciphertext = combined.copyOfRange(28, combined.size)

        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
        val backup = json.decodeFromString<VaultBackup>(plain)

        saveHosts(backup.hosts)
        saveSnippets(backup.snippets)
        saveKeys(backup.keys)
        saveTunnels(backup.tunnels)
        saveKnownHosts(backup.knownHosts)
        return backup
    }

    suspend fun pushVaultToGitHubGist(token: String, gistId: String, passphrase: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(token.isNotBlank()) { "GitHub Token wajib diisi" }
                require(passphrase.length >= 4) { "Passphrase minimal 4 karakter" }
                val encrypted = exportEncryptedVault(passphrase)
                val endpoint = if (gistId.isBlank()) "https://api.github.com/gists" else "https://api.github.com/gists/$gistId"
                val method = if (gistId.isBlank()) "POST" else "PATCH"

                val bodyJson = buildString {
                    append("{\"description\":\"Terminus SSH Encrypted Vault\",")
                    append("\"public\":false,")
                    append("\"files\":{\"terminus_vault.enc\":{\"content\":\"")
                    append(encrypted)
                    append("\"}}}")
                }

                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    setRequestProperty("Authorization", "Bearer ${token.trim()}")
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                    connectTimeout = 15_000
                    readTimeout = 15_000
                }
                conn.outputStream.use { it.write(bodyJson.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val responseText = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.readText().orEmpty()
                if (code !in 200..299) error("GitHub API $code: $responseText")
                val parsed = json.parseToJsonElement(responseText).jsonObject
                parsed["id"]?.jsonPrimitive?.content ?: gistId
            }
        }

    suspend fun pullVaultFromGitHubGist(token: String, gistId: String, passphrase: String): Result<VaultBackup> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(token.isNotBlank() && gistId.isNotBlank()) { "Token & Gist ID wajib diisi" }
                val conn = (URL("https://api.github.com/gists/${gistId.trim()}").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Authorization", "Bearer ${token.trim()}")
                    setRequestProperty("Accept", "application/vnd.github+json")
                    connectTimeout = 15_000
                    readTimeout = 15_000
                }
                val code = conn.responseCode
                val responseText = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.readText().orEmpty()
                if (code !in 200..299) error("GitHub API $code: $responseText")
                val filesObj = json.parseToJsonElement(responseText).jsonObject["files"] as? JsonObject
                    ?: error("Gist tidak memiliki file")
                val vaultFile = filesObj["terminus_vault.enc"]?.jsonObject
                    ?: error("File terminus_vault.enc tidak ditemukan")
                val content = vaultFile["content"]?.jsonPrimitive?.content
                    ?: error("Konten vault kosong")
                importEncryptedVault(content, passphrase)
            }
        }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, 65536, 256)
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    private fun defaultHosts(): List<HostConfig> = listOf(
        HostConfig(
            label = "prod-aws-01",
            hostname = "192.168.1.10",
            port = 22,
            username = "root",
            group = "AWS",
            osType = OsType.UBUNTU,
            defaultProtocol = "SSH"
        ),
        HostConfig(
            label = "staging-db",
            hostname = "192.168.1.20",
            port = 22,
            username = "ubuntu",
            group = "Production",
            osType = OsType.DEBIAN,
            defaultProtocol = "SFTP"
        ),
        HostConfig(
            label = "homelab-pi",
            hostname = "192.168.1.50",
            port = 22,
            username = "pi",
            group = "Homelab",
            osType = OsType.RASPBERRY_PI,
            defaultProtocol = "SSH"
        )
    )

    private fun defaultSnippets(): List<SnippetItem> = listOf(
        SnippetItem(
            title = "Docker",
            tag = "Docker",
            command = "docker ps --format 'table {{.Names}}\t{{.Status}}\t{{.Ports}}'",
            runOnMultipleHosts = false
        ),
        SnippetItem(
            title = "Database",
            tag = "Database",
            command = "systemctl status postgresql --no-pager && df -h /var/lib/postgresql",
            runOnMultipleHosts = false
        ),
        SnippetItem(
            title = "System Check",
            tag = "System Check",
            command = "uptime && free -h && df -h /",
            runOnMultipleHosts = true
        ),
        SnippetItem(
            title = "Backup Config",
            tag = "Backup",
            command = "tar -czf ~/backup-$(date +%Y%m%d).tar.gz /etc/nginx /etc/caddy 2>/dev/null || ls -lh ~",
            runOnMultipleHosts = false
        )
    )

    private fun defaultHistory(): List<String> = listOf(
        "ls -la",
        "htop",
        "docker ps",
        "systemctl status nginx",
        "df -h",
        "free -h",
        "tail -n 50 /var/log/syslog",
        "tmux attach || tmux new"
    )

    companion object {
        private const val KEY_HOSTS = "hosts_json"
        private const val KEY_SNIPPETS = "snippets_json"
        private const val KEY_KEYS = "keys_json"
        private const val KEY_TUNNELS = "tunnels_json"
        private const val KEY_KNOWN_HOSTS = "known_hosts_json"
        private const val KEY_HISTORY = "history_json"
        private const val KEY_SETTINGS = "settings_json"
    }
}
