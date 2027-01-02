<p align="center">
  <img src="docs/screenshots/boxvi-icon.png" alt="Boxvi App Icon" width="76" height="76" />
</p>

<h1 align="center">Boxvi Privacy &amp; Architecture Policy</h1>

<p align="center">
  <strong>Zero telemetry. Minimal permissions. Hardware-backed credential storage. 100% open source.</strong><br />
  <sub>Clear, verifiable facts about how Boxvi handles your data, permissions, and security.</sub>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Telemetry-Zero-0EA5E9?style=flat&labelColor=161B22" alt="Zero Telemetry" />
  <img src="https://img.shields.io/badge/Keystore-AES--256--GCM-262C36?style=flat&labelColor=161B22" alt="Android Keystore AES-256-GCM" />
  <img src="https://img.shields.io/badge/Android%20Backup-Disabled-262C36?style=flat&labelColor=161B22" alt="allowBackup=false" />
  <img src="https://img.shields.io/badge/Cleartext%20HTTP-Blocked-262C36?style=flat&labelColor=161B22" alt="usesCleartextTraffic=false" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-262C36?style=flat&labelColor=161B22" alt="GPL-3.0" /></a>
</p>

<p align="center">
  <a href="#data-collection">Data Collection</a> &nbsp;·&nbsp;
  <a href="#android-permissions">Permissions</a> &nbsp;·&nbsp;
  <a href="#security-architecture">Architecture</a> &nbsp;·&nbsp;
  <a href="#local-storage--wipe">Local Storage &amp; Wipe</a> &nbsp;·&nbsp;
  <a href="#build-integrity">Build Integrity</a>
</p>

---

> [!NOTE]
> **Plain-Language Summary:** Boxvi does **not** operate any backend server, analytics service, crash collector, or ad network. Your device talks directly to the official **TorBox API** (`api.torbox.app`) — never to any Boxvi-controlled server.

---

<a id="data-collection"></a>
<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/eye-off-dark.svg" />
    <img src="docs/assets/icons/eye-off-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;What Data Is Collected?
</h2>

**Boxvi developers collect zero data.** No personal information, no email addresses, no API keys, no library filenames, no usage telemetry, no device identifiers, and no crash reports ever leave your phone to any Boxvi developer server.

| Destination | What Is Sent | When | Required? |
|---|---|---|---|
| **Boxvi Developers** | **Nothing (0 bytes)** | Never | No |
| **Analytics / Ads / Crash SDKs** | **None exist in the app** — zero Google Play Services, zero Firebase/FCM, zero WebViews | Never | No |
| **TorBox API** (`api.torbox.app`) & TorBox CDN edges | Standard TorBox API calls (your API key, torrents/web/usenet management, stats, AI assistant prompts, direct file downloads) | Only when you sign in and use TorBox features | Yes (core function) |
| **Watch Catalog / Addons** (`v3-cinemeta.strem.io` or Stremio/Nuvio addons **you manually add**) | Public catalog/IMDb IDs only — **never** your TorBox API key or email | Only when Watch tab is enabled and opened | Optional |
| **GitHub Releases** (`github.com/nytharrea/Boxvi`) | Anonymous read-only HTTPS `GET` for `update.json` — no account or device info sent, no in-app APK download | Only when you manually tap **Check for Updates** in the `github` flavor *(completely compiled out of the `fdroid` flavor)* | Optional |

---

<a id="android-permissions"></a>
<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/permissions-dark.svg" />
    <img src="docs/assets/icons/permissions-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;Android Permissions (Strictly Minimal)
</h2>

Boxvi declares **zero** camera, contacts, microphone, location, phone state, or legacy broad storage permissions. Downloads are written safely to your standard `Download/Boxvi` directory via Android Scoped Storage (`MediaStore`). Every CI build and release enforces an automated `aapt2` manifest allowlist that **fails the build** if any unapproved permission enters the APK.

| Permission | Type | Why Boxvi Requests It |
|---|---|---|
| `android.permission.INTERNET` | Required | Connects directly over HTTPS to `api.torbox.app`, TorBox download CDNs, and optional user-configured Watch addons. |
| `android.permission.ACCESS_NETWORK_STATE` | Required | Checks connectivity and enforces your optional **Wi-Fi only** download rule. |
| `android.permission.FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_DATA_SYNC` | Required | Keeps active background device downloads running reliably while the screen is off. |
| `android.permission.POST_NOTIFICATIONS` | **Optional (Opt-In)** | Displays live device download progress and completion notifications (zero FCM push). |
| `android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | **Optional (Opt-In)** | Optional prompt in Settings to prevent Android Doze from interrupting large transfers. |
| `android.permission.USE_BIOMETRIC` *(via AndroidX Biometric)* | **Optional (Opt-In)** | Used only if you enable **Biometric / Device Credential App Lock** in Settings. |

*(AndroidX also automatically adds the standard internal app-scoped `dev.boxvi.android.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, which is not user-facing and cannot access external data.)*

---

<a id="security-architecture"></a>
<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/cpu-dark.svg" />
    <img src="docs/assets/icons/cpu-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;Security &amp; Privacy Architecture
</h2>

<h3>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/shield-dark.svg" />
    <img src="docs/assets/icons/shield-light.svg" width="19" height="19" align="absmiddle" alt="" />
  </picture>
  &nbsp;Native Rust Core + Zero-Leak Addon Guard
</h3>

- **Memory-safe Rust networking & downloader (`boxvi-core`):** All TorBox API communication, magnet/link parsing, background multi-task downloading, MD5 integrity verification, and optional GitHub release checks run in native Rust (`libboxvi_core.so`) exposed via UniFFI with a strict linker version script (`boxvi_core.lds`).
- **Structurally isolated HTTP clients:** Authenticated requests to `api.torbox.app` use a dedicated Rust HTTP client with automatic redirects **disabled** so your `Authorization: Bearer` header can never be forwarded to a third-party host.
- **Zero-Leak Watch Addon Guard:** Boxvi ships with **zero pre-installed third-party streaming addons**. Optional user-added Stremio/Nuvio addons run on a separate unauthenticated HTTP client, and Boxvi blocks saving any addon URL that embeds your TorBox API key.

<h3>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/network-dark.svg" />
    <img src="docs/assets/icons/network-light.svg" width="19" height="19" align="absmiddle" alt="" />
  </picture>
  &nbsp;Network Transport Hardening
</h3>

- **Strict HTTPS only:** Cleartext HTTP is blocked at the Android manifest level (`android:usesCleartextTraffic="false"`), via `network_security_config.xml`, and inside Rust.
- **Modern TLS stack:** Uses `rustls` with modern TLS and public WebPKI roots — no bundled legacy OpenSSL and no embedded WebViews.

---

<a id="local-storage--wipe"></a>
<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/database-dark.svg" />
    <img src="docs/assets/icons/database-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;On-Device Storage &amp; Clean Wipe
</h2>

<h3>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/lock-dark.svg" />
    <img src="docs/assets/icons/lock-light.svg" width="19" height="19" align="absmiddle" alt="" />
  </picture>
  &nbsp;Android Keystore Encryption &amp; Backup Protection
</h3>

- **Hardware-backed API key vault:** Your TorBox API key is encrypted locally with **Android Keystore `AES-256-GCM`** (TEE/StrongBox when available) and never written in plaintext to disk or logs.
- **Minimal UI exposure:** Your TorBox email address is never shown on the Home screen — it is visible only inside **Settings → Account**.
- **No cloud backups:** Both `android:allowBackup="false"` and `android:fullBackupContent="false"` prevent Android Auto Backup or `adb backup` from extracting Boxvi's local credentials or preferences.
- **Optional App Switcher Privacy (`FLAG_SECURE`):** Enabling **Hide in App Switcher** in Settings masks Boxvi's preview in Android Recents and blocks screenshots while enabled (off by default).

<h3>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/trash-dark.svg" />
    <img src="docs/assets/icons/trash-light.svg" width="19" height="19" align="absmiddle" alt="" />
  </picture>
  &nbsp;Instant Local Wipe on Sign-Out
</h3>

- Signing out immediately erases your encrypted API key from the Keystore vault, clears the cached Home snapshot, and resets the active Rust engine session. Files you already downloaded to `Download/Boxvi` remain under your control on device storage.

---

<a id="build-integrity"></a>
<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/verify-dark.svg" />
    <img src="docs/assets/icons/verify-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;F-Droid Cleanliness &amp; Supply-Chain Integrity
</h2>

- **Compile-time F-Droid isolation:** The `fdroid` product flavor compiles Rust with `--no-default-features` and `UPDATE_CHECK_ENABLED = false`. CI scans every F-Droid `.so` and `.dex` binary to prove **0 GitHub release-check strings** exist.
- **Hardened, auditable releases:** Every official release is built in zero-secret CI jobs with a pinned Rust toolchain (`rust-toolchain.toml`), deterministic timestamps (`SOURCE_DATE_EPOCH`), 16 KB ELF alignment, a **CycloneDX 1.5 SBOM** (`boxvi-sbom.cdx.json`), and **GitHub Build Provenance Attestations**.
- **Pinned Signing Certificate (`EC secp521r1`, APK v2 + v3, `v1` disabled):**
  ```text
  AA:5D:44:11:07:D9:C3:22:21:F0:2F:C7:D4:37:F5:15:81:D6:77:D7:D3:68:7A:67:9A:79:FD:0A:0F:5F:6D:7D
  ```

---

## Questions or Security Reports

- **Security vulnerabilities:** Report confidentially via **[GitHub Private Vulnerability Reporting](https://github.com/nytharrea/Boxvi/security/advisories/new)** (see [`SECURITY.md`](SECURITY.md)).
- **TorBox service privacy:** Boxvi is an independent unofficial client; for how `torbox.app` handles your cloud account and transfers, refer to **[TorBox Privacy Policy & Terms](https://torbox.app/privacy)**.
