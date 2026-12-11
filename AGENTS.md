# AGENTS.md — Terminus SSH Pro (Android)

Proyek ini adalah aplikasi klien SSH/SFTP/DevOps Android native (**Kotlin + Jetpack Compose + Material 3**) yang dibangun via **GitHub Actions** (`.github/workflows/build-apk.yml`) menggunakan Gradle 8.7 + AGP 8.5.2 + Kotlin 2.0.21 + JDK 17 tanpa Android Studio lokal.

## Aturan Desain UI/UX
- Tema gelap navy/slate: Background `#0B1120`, Surface `#111A2E`, Card `#172236`, Border `#26344F`, Terminal `#080D18`.
- Aksen utama: gradient ungu-biru (`#7C6CF6` -> `#4F9CF9`) untuk chip aktif, FAB `+`, dan progress bar; hijau `#22C55E` untuk status online & latency pill.
- Tema warna terminal yang didukung: `TERMINUS_DARK`, `DRACULA`, `MONOKAI`, `SOLARIZED_DARK`.

## Arsitektur Fitur
- `ssh/Vt100ScreenBuffer.kt`: Emulator VT100/xterm-256color dengan alternate screen buffer (`htop`/`vim`/`nano`/`tmux`), cursor addressing, warna 16/256, dan scrollback.
- `ssh/SshEngine.kt`: Koneksi SSH (`mwiede/jsch`), Jump Host (`ProxyJump`), Known Hosts SHA-256 TOFU anti-MITM, SFTP (list, upload, download, edit teks langsung), Local/Remote Port Forwarding, dan Dynamic SOCKS5 proxy (`Socks5Proxy.kt`).
- `ssh/SshForegroundService.kt`: Foreground service keep-alive agar sesi & tunnel tidak terputus di background.
- `data/VaultRepository.kt`: Penyimpanan terenkripsi lokal (Android Keystore AES-256-GCM) untuk Hosts, Keychain (`ed25519`/RSA), Snippets, Tunnels, Known Hosts, Command History, Settings + Cloud Sync terenkripsi via GitHub Private Gist.
- `MainActivity.kt`: `FragmentActivity` dengan dukungan Biometric/PIN App Lock (`BiometricPrompt`) dan 5 modul utama (Hosts, Terminal, SFTP, Snippets, Tools/Settings).

## Aturan Build
- Gunakan hanya dependensi dari `google()` dan `mavenCentral()`.
- Pertahankan `compileSdk = 35`, `minSdk = 26`, `targetSdk = 35`, dan Compose BOM `2024.10.01`.
