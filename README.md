# Edosko WP — WhatsApp Backup Recovery

Android app to download your WhatsApp Google Drive backup, decrypt crypt14/crypt15 databases, and export chats as HTML — all on your device.

[![Sponsor](https://img.shields.io/badge/Sponsor-GitHub-ea4aaa?logo=github)](https://github.com/sponsors/enesozveren)

## Support

This project is free and open source. If you find it useful:

- [GitHub Sponsors](https://github.com/sponsors/enesozveren) — one-time or monthly
- **Sponsor this project** on the repo sidebar

Donations are voluntary; no premium features are promised.

## Features

- Google account picker + EmbeddedSetup WebView OAuth / master token
- Download Drive backup (~3–4 GB, Wi‑Fi only, background via WorkManager)
- Pick among multiple Drive backups
- Import an existing backup folder (SAF) — no re-download
- Scan local Databases (`.crypt14` / `.crypt15`) and zip
- Root key extraction or external key import (SAF)
- crypt14 + crypt15 decrypt, incremental merge
- HTML chat viewer + full media zip export
- 10 UI languages (Settings → Language)

## Requirements

- Android 7.0+ (API 24)
- At least 10 GB free storage
- Wi‑Fi for download
- Google account linked to the WhatsApp backup

## Install

1. Download `Edosko-WP.apk` from [Releases](https://github.com/enesozveren/Edosko-WP-Recovery/releases)
2. Allow installation from unknown sources
3. Open the app and follow the wizard

## Build (PC)

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
.\build-apk.ps1
```

Output: `Edosko-WP.apk` (release signed if `keystore.properties` exists; see `keystore.properties.example`).

## Flow

1. **Welcome** — storage check
2. **Account** — Google account + Android ID
3. **Google sign-in** — WebView (desktop mode + manual token fallback)
4. **Backup select** — choose Drive backup (if multiple)
5. **Prepare** — key import / root key / SAF / permissions
6. **Recovery** — download, decrypt, export (notification progress). **Stay on this screen for best stability**; minimizing is OK, force-stop is not.
7. **Results** — share zip / open HTML

## Languages

English (default), Turkish, Spanish, Portuguese (Brazil), Indonesian, Hindi, German, French, Russian, Arabic — plus system locale.

To add a translation: copy `app/src/main/res/values/strings.xml` to `values-xx/strings.xml` and translate all keys.

## Limitations

- Without root, the WhatsApp `key` file cannot be read from `/data/data/com.whatsapp/files/key`
- Without a key, decrypt is skipped; download and raw export still work
- E2E hex key UI is not included yet
- Sideload distribution only (not Play Store)

## Security

- Master token stored encrypted (`EncryptedSharedPreferences`)
- OAuth cookies are not written to disk
- Tokens/keys are not logged
- Export zip does not include the key file

## Project layout

```
app/src/main/java/com/edosko/wp/
├── ui/         Welcome, Account, GoogleAuth, Recovery, Results
├── auth/       OAuth, CookieExtractor
├── backup/     WaBackupClient, DownloadService, DownloadRepository
├── local/      DatabaseScanner, RootKeyExtractor, SafBackupFolderImporter
├── crypto/     Key14/15 parsers, Crypt14/15 decryptors
├── merge/      IncrementalDbMerger
├── media/      MediaLinkResolver
├── export/     HtmlChatExporter, RecoveryPackageExporter
└── recovery/   RecoveryOrchestrator, RecoveryWorker
```

## Version

**2.6.1** — Recovery screen stability tip (stay on screen during download).

**2.6.0** — 10 languages, crypt15, WorkManager background recovery, backup folder import, Drive backup picker, progress persistence fixes.

## License

[MIT](LICENSE) — Copyright (c) 2026 Enes Ozveren
