# Contributing to Boxvi

Thank you for your interest in contributing to **Boxvi**!

Boxvi is an independent, zero-telemetry, GNU **GPL-3.0-or-later** Android client for [TorBox](https://torbox.app), built on a **Rust-first 5-crate workspace** (`boxvi-domain`, `boxvi-storage`, `boxvi-net`, `boxvi-engine`, `boxvi-core` + UniFFI) with a thin **Kotlin + Jetpack Compose Material 3 Expressive** presentation layer.

---

## Core Principles

All contributions must respect Boxvi's engineering and privacy standards:

1. **Rust-First Core & Application Skeleton (Permanent Rule):** All business logic, TorBox API integration, HTTP/multipart downloading, local state/preferences/snapshots, telemetry, alert tracking, filtering/sorting/summaries, formatting, Markdown/M3U generation, and new features MUST be implemented in the `#![forbid(unsafe_code)]` Rust workspace crates (`boxvi-domain`, `boxvi-storage`, `boxvi-net`, `boxvi-engine`) and exposed cleanly through `boxvi-core`. Kotlin is strictly reserved for Jetpack Compose UI rendering and thin Android OS glue (`Activity`, `ForegroundService`, `JobScheduler`, Android Keystore, BiometricPrompt, Intents, Custom Tabs). Never commit generated UniFFI Kotlin bindings (`android/app/src/main/java/dev/boxvi/android/core/boxvi_core.kt`) — they are generated deterministically at build/CI time via `scripts/generate_bindings.py`.
2. **Zero Telemetry & Zero Proprietary SDKs:** No analytics, crash reporters, ad SDKs, Google Play Services, or Firebase.
3. **Strict API-Key Isolation:** Authenticated TorBox requests must stay on the pinned, no-redirect TorBox client in `rust/boxvi-net`. Public catalog/addon requests and release checks must never receive TorBox credentials.
4. **Minimal Permissions & Hardened Manifest:** `allowBackup="false"`, `fullBackupContent="false"`, `usesCleartextTraffic="false"`, and zero unapproved permissions. CI enforces an explicit manifest & permission allowlist on every build.
5. **F-Droid Cleanliness:** GitHub release-check code must stay behind Cargo's `update-check` feature flag and Android's `BuildConfig.UPDATE_CHECK_ENABLED` so the `fdroid` flavor compiles with zero GitHub/update references.
6. **100% English Codebase & Clean Conventional Commits:** All UI copy, comments, docs, and commit messages must use English and [Conventional Commits](https://www.conventionalcommits.org/). `scripts/release_version.py` automatically groups user-facing commits under dedicated icon-backed Release Notes headings:
   - `feat(scope):` → **✨ New Features** *(minor bump)*
   - `theme(scope):` / `feat(theme):` / `ui(scope):` / `design(scope):` → **🎨 Themes & Design**
   - `perf(scope):` / `opt(scope):` → **⚡ Performance & Optimization**
   - `fix(scope):` → **🐛 Bug Fixes**
   - `sec(scope):` / `fix(security):` / `feat(privacy):` → **🛡️ Security & Privacy**
   - `improve(scope):` / `polish(scope):` → **🔧 Improvements**
   - `i18n(scope):` / `a11y(scope):` → **🌍 Localization & Accessibility**
   - `feat!:` / `BREAKING CHANGE:` → **💥 Breaking Changes** *(major bump)*
   - Internal commits (`chore`, `ci`, `docs`, `test`, `build`, `refactor`, or `[skip-notes]`) are **strictly excluded** from Release Notes.

---

## Local Development Setup

### Prerequisites
- **Rust** pinned via [`rust-toolchain.toml`](rust-toolchain.toml) (`rustup` installs `1.100.0`, `clippy`, `rustfmt`, and Android targets automatically)
- **`cargo-ndk`** (`cargo install cargo-ndk --locked --version 4.1.2`)
- **JDK 21+** (CI uses Temurin 25) and **Android SDK** (`platforms;android-37.2`, `build-tools;37.0.0`, Android NDK)
- **Python 3.11+** (for UniFFI bindings and release tooling)

### Run Checks Locally

```bash
# 1. Format, lint, and test Rust core (including F-Droid --no-default-features)
cd rust
cargo fmt --all -- --check
cargo clippy --locked --workspace --all-targets -- -D warnings
cargo test --locked --workspace
cargo test --locked -p boxvi-core --no-default-features

# 2. Regenerate UniFFI Kotlin bindings
cd ..
python3 scripts/generate_bindings.py

# 3. Compile native library (arm64-v8a)
cd rust
cargo ndk --platform 29 -t arm64-v8a -o ../android/app/src/main/jniLibs build -p boxvi-core --release --locked

# 4. Run Android unit tests & build Debug APK
cd ../android
./gradlew testGithubDebugUnitTest assembleGithubDebug
```

---

## Submitting a Pull Request

1. Fork the repository and create a focused branch from `main`.
2. Ensure all Rust, F-Droid, and Android checks above pass locally.
3. Never commit keystores (`.jks`, `.p12`), `.so` binaries, personal TorBox API keys, or personal email addresses.

---

## License

By contributing to Boxvi, you agree that your contributions will be licensed under the **GNU General Public License v3.0 or later** ([LICENSE](LICENSE)).
