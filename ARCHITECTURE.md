# Boxvi runtime

The Cargo workspace lives under `core/`. Android starts the process and provides the platform APIs. The `BoxviApp` Rust object owns the signed-in application session. Both Android targets share this runtime through UniFFI.

```mermaid
flowchart TD
    T[Mobile and TV Compose screens] --> V[Android lifecycle adapter]
    V -->|Commands| F[Generated UniFFI bindings]
    F --> R[BoxviApp in Rust]
    R -->|Screen snapshots and typed results| F
    R --> D[boxvi-domain]
    R --> S[TorBox and TMDB services]
    R --> P[Settings schema and validation]
    R -->|SecureStorage| A[Android Keystore]
    R -->|FileDestination| B[Android document provider]
    F --> U[Rust updater]
    U -->|Verified file and certificate checks| F
    V --> I[Android package installer and player]
```

## Responsibility map

| Location | Responsibility |
| --- | --- |
| `core/domain/src/lib.rs` | Pure classification, episode metadata, supported extensions and allowed transfer actions |
| `core/src/runtime.rs` | Session, library, filters, aggregate progress, commands, cache, basket, playback history, download cancellation, byte limits and refresh eligibility |
| `core/src/lib.rs` and `services.rs` | UniFFI scaffolding, HTTPS, TorBox API routes, library parsing, file stream, poster lookup and GitHub release discovery |
| `core/src/settings.json` and `settings.rs` | 62 field definitions, display models, secret masking, input validation and coupled settings |
| `core/src/updater.rs` | Release selection, size and SHA-256 checks, package, version and signer policy |
| `common/kotlin/State.kt` | Lifecycle, dispatching blocking calls off the UI thread, presenting Rust snapshots and screen navigation |
| `Vault.kt`, `AndroidDestination.kt` | Keystore encryption, key storage and Android document writes requested by Rust |
| `Updates.kt` | Android cache path, OS package and signing information, permission prompt and installer intent |
| Other Compose files | Screen layouts, UI preferences, visual formatting, form drafts, media playback surface, file picker and app icon selection |

## How a download works

1. Compose obtains a destination URI from the Android document picker.
2. Rust accepts one active transfer, gets a fresh TorBox link and reads bounded buffers.
3. The Android adapter writes each buffer to the provider for the chosen URI. Rust counts delivered bytes, checks cancellation and verifies the expected length when supplied.
4. After a successful close, Rust removes that item from the basket. The UI displays progress and the outcome.

The transfer is foreground-only. There is no resumable chunk store, UIDT job or HTTP/3 path yet. A blocking read can delay a stop request. An incomplete file may remain after cancellation. Session history and basket data live in memory. Only optional account keys and display preferences persist. The platform player uses Android VideoView. No claim of full TorBox endpoint coverage is made.

## Adding features

Keep new API payloads, application decisions and side effects in Rust. Give Compose typed results rather than arbitrary JSON. Add a callback trait when a feature needs Android-only functionality. The generated binding directory is recreated by the native build. There is no hand-written JNI. Android UniFFI bindings use JNA.

Run `cargo test --manifest-path core/Cargo.toml --workspace --locked` and `python3 scripts/release-guard.py` before the full build. The guard detects common networking and JSON imports in app Kotlin. APK checks validate three native entry points per ABI along with alignment, the package identity, and the included GPL text. These tests complement device testing. See [BUILD.md](BUILD.md).


## UI and device boundary

Rust chooses the refresh operation for the current view, groups and searches settings, formats transfer sizes, prepares save names and computes playback progress. The Rust client also owns paging, request encoding, account state, the basket, transfer cancellation and release verification. See [TorBox API coverage](docs/TORBOX-API.md).

The shared Material 3 Expressive UI renders Rust snapshots. Kotlin connects Compose gestures, D-pad and Menu events, window and lifecycle callbacks, Android Keystore, the document picker, the platform player, package installation and launcher aliases. Android stores display choices locally. The application never needs a TorBox credential during a build.
