# Third-Party Licenses

Boxvi is licensed under the **GNU General Public License v3.0 or later** ([`LICENSE`](LICENSE)) and builds upon open-source Rust and Android libraries with GPL-3.0-compatible licenses (enforced automatically by [`rust/deny.toml`](rust/deny.toml) on every CI build).

A complete, machine-readable **CycloneDX 1.5 SBOM** (`boxvi-sbom.cdx.json`) enumerating every Rust crate and Maven artifact version is attached to every official [GitHub Release](https://github.com/nytharrea/Boxvi/releases).

## Core Rust Dependencies (`rust/Cargo.lock`)
- **UniFFI** (`uniffi`) — MPL-2.0
- **Tokio** (`tokio`) — MIT
- **Reqwest & Rustls** (`reqwest`, `rustls`, `webpki-roots`) — MIT / Apache-2.0 / ISC
- **Serde & serde_json** — MIT / Apache-2.0
- **RustCrypto hashes** (`sha1`, `sha2`, `md-5`), `hex`, `base64`, `url`, `regex`, `thiserror` — MIT / Apache-2.0

## Core Android / Kotlin Dependencies (`android/gradle/libs.versions.toml`)
- **Jetpack Compose & Material 3 Expressive** (`androidx.compose.*`, `androidx.activity`, `androidx.lifecycle`, `androidx.datastore`, `androidx.biometric`, `androidx.browser`) — Apache-2.0
- **Kotlin Coroutines & Serialization** (`org.jetbrains.kotlinx.*`) — Apache-2.0
- **Coil 3** (`io.coil-kt.coil3.*`) — Apache-2.0
- **Java Native Access (JNA)** (`net.java.dev.jna:jna`) — Apache-2.0 / LGPL-2.1
- **ZXing Core** (`com.google.zxing:core`) — Apache-2.0
