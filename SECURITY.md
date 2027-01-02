<p align="center">
  <img src="docs/screenshots/boxvi-icon.png" alt="Boxvi App Icon" width="72" height="72" />
</p>

<h1 align="center">Security Policy</h1>

<p align="center">
  <strong>Responsible disclosure, supported releases, and download verification for Boxvi.</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Supported-1.0.x-0EA5E9?style=flat&labelColor=161B22" alt="Supported: 1.0.x" />
  <a href="https://github.com/nytharrea/Boxvi/security/advisories/new"><img src="https://img.shields.io/badge/Reporting-Private%20Advisories-262C36?style=flat&labelColor=161B22" alt="Private Vulnerability Reporting" /></a>
  <a href="PRIVACY.md"><img src="https://img.shields.io/badge/Telemetry-Zero-262C36?style=flat&labelColor=161B22" alt="Zero Telemetry" /></a>
  <img src="https://img.shields.io/badge/Signing-SHA--256%20Pinned-262C36?style=flat&labelColor=161B22" alt="SHA-256 Pinned Signing" />
</p>

---

<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/shield-dark.svg" />
    <img src="docs/assets/icons/shield-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;Supported Versions
</h2>

Security fixes are released for the latest stable version on the `main` branch. Please keep Boxvi updated to the newest release.

| Version | Supported | Notes |
|---|:---:|---|
| **`1.0.x`** *(latest stable)* | **Yes** | Actively receives security and bug fixes |
| `1.0.0-rc.*` | No | Release candidate — upgrade to `v1.0.0` or newer |
| `< 1.0.0` | No | Legacy pre-rewrite builds |

---

<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/lock-dark.svg" />
    <img src="docs/assets/icons/lock-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;Reporting a Vulnerability
</h2>

> [!IMPORTANT]
> **Please do not report security vulnerabilities through public GitHub Issues or Discussions.**

If you discover a security or privacy issue in Boxvi, report it privately using **[GitHub Private Vulnerability Reporting](https://github.com/nytharrea/Boxvi/security/advisories/new)**.

Please include:
- A clear description of the issue and its potential impact.
- Step-by-step instructions to reproduce it.
- The affected Boxvi version (e.g. `v1.0.0`) and Android version.

We aim to acknowledge private reports within **72 hours** and coordinate a fix before public disclosure.

### Scope
- **In scope:** The Boxvi Android app, its Rust core (`boxvi-core`), hardware-backed API key storage, API-key leak guards for third-party Watch addons, local background downloader, and official release build/signing pipeline.
- **Out of scope:** Issues in the TorBox backend service or third-party Stremio/Nuvio addons. Boxvi is an unofficial, independent client — please report TorBox backend vulnerabilities directly to [TorBox](https://torbox.app).

---

<h2>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icons/verify-dark.svg" />
    <img src="docs/assets/icons/verify-light.svg" width="22" height="22" align="absmiddle" alt="" />
  </picture>
  &nbsp;Verifying Official Releases
</h2>

Every official Boxvi release published on [GitHub Releases](https://github.com/nytharrea/Boxvi/releases) is signed with the same EC `secp521r1` release certificate and accompanied by `SHA256SUMS.txt`, a CycloneDX 1.5 SBOM (`boxvi-sbom.cdx.json`), and GitHub Build Provenance Attestations. For full encryption, permission, and data-handling details, see **[`PRIVACY.md`](PRIVACY.md)**.

**Official Signing Certificate SHA-256 Fingerprint:**
```text
AA:5D:44:11:07:D9:C3:22:21:F0:2F:C7:D4:37:F5:15:81:D6:77:D7:D3:68:7A:67:9A:79:FD:0A:0F:5F:6D:7D
```

```bash
# 1. Verify APK file checksum
sha256sum -c SHA256SUMS.txt --ignore-missing

# 2. Verify APK signing certificate matches the fingerprint above
apksigner verify -v --min-sdk-version 29 --print-certs app-arm64-v8a-release.apk

# 3. Verify GitHub Build Provenance (optional)
gh attestation verify app-arm64-v8a-release.apk --repo nytharrea/Boxvi
```
