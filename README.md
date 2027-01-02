<p align="center">
  <img src="docs/screenshots/boxvi-icon.png" alt="Boxvi App Icon" width="104" height="104" />
</p>

<h1 align="center">Boxvi</h1>

<p align="center">
  <strong>An unofficial, open-source Android client for <a href="https://torbox.app">TorBox</a>.</strong><br />
  <sub>Manage cloud torrents, web downloads, Usenet, and local transfers — Rust core, Material 3 Expressive, zero tracking.</sub>
</p>

<p align="center">
  <a href="https://github.com/nytharrea/Boxvi/releases/latest"><img src="https://img.shields.io/github/v/release/nytharrea/Boxvi?style=flat&label=Release&color=0EA5E9&labelColor=161B22" alt="Latest Release" /></a>
  <a href="https://github.com/nytharrea/Boxvi/releases"><img src="https://img.shields.io/github/downloads/nytharrea/Boxvi/total?style=flat&label=Downloads&color=262C36&labelColor=161B22" alt="Total Downloads" /></a>
  <img src="https://img.shields.io/badge/Android-10%2B-262C36?style=flat&labelColor=161B22" alt="Android 10+" />
  <a href="PRIVACY.md"><img src="https://img.shields.io/badge/Privacy-Zero%20Telemetry-262C36?style=flat&labelColor=161B22" alt="Zero Telemetry" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-262C36?style=flat&labelColor=161B22" alt="License: GPL-3.0-or-later" /></a>
</p>

<p align="center">
  <a href="#screenshots">Screenshots</a> &nbsp;·&nbsp;
  <a href="#features">Features</a> &nbsp;·&nbsp;
  <a href="#download--install">Download</a> &nbsp;·&nbsp;
  <a href="PRIVACY.md">Privacy Policy</a> &nbsp;·&nbsp;
  <a href="SECURITY.md">Security</a> &nbsp;·&nbsp;
  <a href="#verify-official-downloads-sha-256">Verify SHA-256</a>
</p>

---

> [!NOTE]
> Boxvi is an independent project and is not affiliated with, endorsed by, or sponsored by TorBox (`torbox.app`). Signing in requires an existing [TorBox](https://torbox.app) account. See [NOTICE](NOTICE).

---

<a id="screenshots"></a>
<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/gallery-dark.svg" />
    <img src="docs/assets/icons/gallery-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;Screenshots
</h2>

<p align="center">
  <img src="docs/screenshots/01-home-amoled.png" alt="Home &amp; Cloud Library (AMOLED)" title="Home &amp; Cloud Library (AMOLED)" width="150" />
  <img src="docs/screenshots/02-item-details.png" alt="Item Details &amp; File Actions" title="Item Details &amp; File Actions" width="150" />
  <img src="docs/screenshots/03-device-downloads.png" alt="Rust Background Device Downloads" title="Rust Background Device Downloads" width="150" />
  <img src="docs/screenshots/04-watch-catalog.png" alt="Watch &amp; Open Cinema Addons" title="Watch &amp; Open Cinema Addons" width="150" />
</p>
<p align="center">
  <img src="docs/screenshots/05-ai-assistant.png" alt="TorBox AI Assistant" title="TorBox AI Assistant" width="150" />
  <img src="docs/screenshots/06-stats-telemetry.png" alt="Statistics &amp; CDN Telemetry" title="Statistics &amp; CDN Telemetry" width="150" />
  <img src="docs/screenshots/07-settings-themes.png" alt="Settings &amp; Themes" title="Settings &amp; Themes" width="150" />
  <img src="docs/screenshots/08-account-updates.png" alt="Account, API Key &amp; Invoices" title="Account, API Key &amp; Invoices" width="150" />
</p>

---

<a id="features"></a>
<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/sparkles-dark.svg" />
    <img src="docs/assets/icons/sparkles-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;Features
</h2>

<h3>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/cpu-dark.svg" />
    <img src="docs/assets/icons/cpu-light.svg" width="19" height="19" align="absmiddle" alt="" />
  </picture>
  &nbsp;Native Rust Core &amp; Cloud Library
</h3>

- **5-crate pure-Rust engine &amp; skeleton** — Domain logic, atomic storage, networking, state orchestration, and UniFFI bindings run in native Rust (`boxvi-domain`, `boxvi-storage`, `boxvi-net`, `boxvi-engine`, `boxvi-core`) with `#![forbid(unsafe_code)]`; Kotlin handles strictly Jetpack Compose UI and Android OS glue.
- **Unified Torrents, Web Downloads &amp; Usenet** — Add magnets, `.torrent` files, `.nzb` files, or direct web links, preview torrent file lists before adding, export `.torrent` files, and manage RSS feeds, tags, and cloud jobs.
- **Instant cold start &amp; local phone alerts** — Atomic Rust snapshot caching opens Home immediately, while active transfers use fast lightweight polling and native local Android notifications (zero Google FCM) when cloud or device downloads finish.

<h3>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/download-dark.svg" />
    <img src="docs/assets/icons/download-light.svg" width="19" height="19" align="absmiddle" alt="" />
  </picture>
  &nbsp;Reliable Background Device Downloader
</h3>

- **4-chunk parallel Range downloader** — Multi-connection Rust HTTP `Range` streaming with checkpointed pause/resume, configurable speed limits, and an Android Foreground Service saving straight to `Download/Boxvi`.
- **MD5 integrity verification** — Verify downloaded files locally against TorBox checksums with one tap and play or share directly from the Downloads tab.

<h3>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/network-dark.svg" />
    <img src="docs/assets/icons/network-light.svg" width="19" height="19" align="absmiddle" alt="" />
  </picture>
  &nbsp;20-Node CDN Selector, Watch Addons &amp; AI Assistant
</h3>

- **All 20 TorBox Hyperdrive CDN servers** — Switch download regions directly in Settings with per-node latency (`ms`) and download speed (`MB/s`) benchmarks synced to your TorBox account.
- **Optional Stremio &amp; Nuvio addon support** — Add your own independent catalog/stream addons with zero pre-installed third-party addons and strict **API-key leak protection**.
- **TorBox AI Assistant** — Streaming replies with Rust-parsed Markdown, conversation history, usage indicators, file attachments, and live tool status chips.

<h3>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/palette-dark.svg" />
    <img src="docs/assets/icons/palette-light.svg" width="19" height="19" align="absmiddle" alt="" />
  </picture>
  &nbsp;Material 3 Expressive Craft
</h3>

- **Curated themes** — True `#000000` **Pure AMOLED**, **Midnight Dark**, **Pure Mono Dark**, **Pure Mono Light**, and expressive accent palettes.
- **Signature Ticket Mark identity** — Custom adaptive icon, 120 Hz Android 12–16 **Ticket Flight** launch animation, **Pure Ticket** pull-to-refresh across all screens, and Android Predictive Back gestures.

---

<a id="download--install"></a>
<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/download-dark.svg" />
    <img src="docs/assets/icons/download-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;Download &amp; Install
</h2>

<p align="center">
  <a href="https://github.com/nytharrea/Boxvi/releases/latest">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="docs/assets/badges/download-github-dark.svg" />
      <img src="docs/assets/badges/download-github-light.svg" alt="Download APK on GitHub Releases" height="48" />
    </picture>
  </a>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22dev.boxvi.android%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fnytharrea%2FBoxvi%22%2C%22author%22%3A%22nytharrea%22%2C%22name%22%3A%22Boxvi%22%7D">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="docs/assets/badges/download-obtainium-dark.svg" />
      <img src="docs/assets/badges/download-obtainium-light.svg" alt="Add Boxvi to Obtainium for Automatic Updates" height="48" />
    </picture>
  </a>
</p>

Official signed APKs are published directly on **[GitHub Releases](https://github.com/nytharrea/Boxvi/releases)** *(Fastlane metadata and `--no-default-features` `fdroid` flavor are ready in-repo for F-Droid compatibility)*.

| APK File | Recommended For |
|---|---|
| **`app-arm64-v8a-release.apk`** | Modern 64-bit Android phones *(smaller &amp; recommended for almost everyone)* |
| **`app-universal-release.apk`** | All Android devices *(includes `arm64-v8a`, `armeabi-v7a`, and `x86_64`)* |

1. Tap **GitHub Releases** above (or **Add to Obtainium** to track new releases automatically).
2. Download **`app-arm64-v8a-release.apk`** (or `app-universal-release.apk`).
3. Tap the downloaded `.apk` file on your Android device to install.

<p align="center">
  <a href="https://torbox.app/subscription?referral=0382c6ee-3a55-4932-9911-ce72b9520ef1">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="docs/assets/badges/support-torbox-dark.svg" />
      <img src="docs/assets/badges/support-torbox-light.svg" alt="Join TorBox with Referral for Bonus Days" height="48" />
    </picture>
  </a>
</p>
<p align="center">
  <sub>Need a TorBox subscription? Signing up via the button above or applying referral code <code>0382c6ee-3a55-4932-9911-ce72b9520ef1</code> awards bonus days to both of us and helps support Boxvi development.</sub>
</p>

---

<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/shield-dark.svg" />
    <img src="docs/assets/icons/shield-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;Privacy &amp; Security at a Glance
</h2>

| Pillar | What It Means for You |
|---|---|
| **Zero Ads &amp; Zero Tracking** | No analytics, no crash reporters, no ads, and no Google Play Services or Firebase. |
| **Strict API-Key Isolation** | Authenticated requests are pinned to `api.torbox.app` with redirects disabled; Watch addons run on a separate anonymous client and URLs containing your API key are blocked. |
| **Hardware-Backed Local Vault** | Your TorBox API key is encrypted on-device via Android Keystore (`allowBackup=false`, `fullBackupContent=false`, `usesCleartextTraffic=false`). |
| **Biometric Lock &amp; Clean Wipe** | Optional fingerprint/PIN lock, opt-in Hide in App Switcher (`FLAG_SECURE`), and full local credential wipe on Sign Out. |

Want the full breakdown of permissions, data flow, and security architecture? Read **[`PRIVACY.md`](PRIVACY.md)** and **[`SECURITY.md`](SECURITY.md)**.

---

<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/heart-dark.svg" />
    <img src="docs/assets/icons/heart-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;Contributing &amp; License
</h2>

Interested in contributing or building Boxvi from source? Read **[`CONTRIBUTING.md`](CONTRIBUTING.md)**, **[`CHANGELOG.md`](CHANGELOG.md)**, and **[`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md)**.

Boxvi is free and open-source software licensed under the **GNU General Public License v3.0 or later** ([`LICENSE`](LICENSE)).

---

<a id="verify-official-downloads-sha-256"></a>
<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/verify-dark.svg" />
    <img src="docs/assets/icons/verify-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;Verify Official Downloads (SHA-256)
</h2>

Every official Boxvi release is signed with the same EC `secp521r1` release certificate and published alongside `SHA256SUMS.txt`, a CycloneDX 1.5 SBOM (`boxvi-sbom.cdx.json`), and GitHub Build Provenance Attestations.

**Official Signing Certificate SHA-256 Fingerprint:**
```text
AA:5D:44:11:07:D9:C3:22:21:F0:2F:C7:D4:37:F5:15:81:D6:77:D7:D3:68:7A:67:9A:79:FD:0A:0F:5F:6D:7D
```

### How to Verify Your Downloaded APK

1. **Check the file checksum** *(download both the `.apk` and `SHA256SUMS.txt` from the release)*:
   ```bash
   sha256sum -c SHA256SUMS.txt --ignore-missing
   ```
   Confirm the output prints **`OK`** next to your APK filename.

2. **Verify the signing certificate matches the fingerprint above** *(using Android `apksigner`)*:
   ```bash
   apksigner verify -v --min-sdk-version 29 --print-certs app-arm64-v8a-release.apk
   ```
   Confirm `Verified using v2 scheme: true`, `Verified using v3 scheme: true`, and that `certificate SHA-256 digest` equals:
   `aa5d441107d9c32221f02fc7d437f51581d677d7d3687a679a79fd0a0f5f6d7d`

3. **Verify GitHub Build Provenance** *(optional — proves the APK was built directly by this repository's CI)*:
   ```bash
   gh attestation verify app-arm64-v8a-release.apk --repo nytharrea/Boxvi
   ```
