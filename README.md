# Terminus SSH Pro (Android)

Aplikasi klien SSH, SFTP, Port Forwarding, Keychain, dan Snippets Android gratis & open-source (Kotlin + Jetpack Compose) yang siap dikembangkan di **OpenCode** dan dikompilasi menjadi APK lewat **GitHub Actions** tanpa Android Studio.

## Fitur Lengkap
- **Hosts & Connections**: Search, filter grup, badge OS, ping latency real-time, Jump Host / Bastion (`ProxyJump`), dan auto-reconnect saat pindah Wi-Fi ↔ 4G/5G.
- **VT100 / xterm-256color Multi-Tab Terminal**: Alternate screen buffer untuk `htop`, `vim`, `nano`, `tmux`; dynamic PTY resize; pinch-to-zoom; mode RAW & CMD; command history autocomplete; 4 tema terminal (`Terminus Dark`, `Dracula`, `Monokai`, `Solarized Dark`).
- **SFTP Transfer**: Split tree/list & Dual-Pane lokal ↔ remote, editor teks langsung untuk edit file `.conf`/`.env` ke server, upload/download dengan progress bar.
- **Snippets & Scripts**: Tag filter, preview monospace, eksekusi instan dan multi-host.
- **SSH Keychain**: Generate keypair `ED25519` & `RSA 4096` di HP, salin public key 1 ketukan.
- **Port Forwarding**: Local (`-L`), Remote (`-R`), dan Dynamic SOCKS5 (`-D`) + **Foreground Keep-Alive Service**.
- **Keamanan & Cloud Sync**: Biometric/PIN App Lock, Known Hosts SHA-256 anti-MITM, Android Keystore AES-256-GCM, serta Encrypted Cloud Sync gratis via **GitHub Private Gist**.

## Cara Pakai di OpenCode + Build APK di GitHub Actions
1. Ekstrak `terminus-ssh-android-pro.zip`, buka PowerShell di folder proyek, lalu jalankan `opencode` (`AGENTS.md` sudah tersedia otomatis di root).
2. Push ke repositori GitHub kamu (bisa **Private**).
3. Buka tab **Actions → Build Terminus SSH Pro APK → Artifacts** untuk mengunduh `app-debug.apk`.
