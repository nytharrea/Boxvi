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
| `core/src/presentation.rs` | Menu choices, settings sections, file selection, playback resume policy, entry labels, display persistence fields and normalized poster geometry |
| `core/src/flow.rs` | Typed UI events, navigation, search and filter state, display preference defaults, one-shot file selection, playback events, refresh scheduling and command completion |
| `core/src/runtime.rs` | Session, library, filters, aggregate progress, commands, cache, basket, playback history, download cancellation, byte limits and refresh eligibility |
| `core/src/lib.rs` and `services.rs` | UniFFI scaffolding, HTTPS, TorBox API routes, library parsing, file stream, poster lookup and GitHub release discovery |
| `core/src/settings.json` and `settings.rs` | 62 field definitions, display models, secret masking, input validation and coupled settings |
| `core/src/updater.rs` | Update state machine, APK staging and cleanup, permission decisions, release selection, size and SHA-256 checks, package, version and signer policy |
| `common/kotlin/State.kt` | Lifecycle, dispatching blocking calls off the UI thread, displaying Rust snapshots and adapting Android SharedPreferences |
| `Vault.kt`, `AndroidDestination.kt` | Keystore encryption, key storage and Android document writes requested by Rust |
| `Updates.kt` | Android cache path, OS package and signing information, permission prompt and installer intent |
| Other Compose files | Screen layouts, visual formatting, form drafts, media playback surface, file picker and Android launcher aliases |

## Events and lifecycle

Compose sends a typed `UiEvent` to `BoxviApp.dispatch`. Local interactions update the Rust view immediately. A true return schedules one call to `execute` on the Android I/O dispatcher. Rust admits only one foreground request at a time, takes the job before doing I/O and applies the outcome to the view when it finishes. No flow lock is held during network or Android callbacks. A file transfer can run independently. Session reset preserves display preferences and discards account-specific view state.

Rust supplies a refresh interval only for the visible first page of transfers when auto refresh is enabled. Android supplies the resumed lifecycle and timer. Rust rechecks eligibility on every tick. VideoView reports pause, completion, errors and exit. The native session decides what to retain and ignores stale callbacks for a closed player.

The Rust `UpdateFlow` keeps a candidate in memory. It requests a permission prompt when needed and accepts package information only after a successful size and hash check. Android supplies package metadata, certificates and the installer intent. Rust checks the application ID, increasing version code, tag, matching signer and pinned certificate. The app does not contact GitHub on the sign-in screen.

## How a download works

1. Rust reserves a pending file and suggests a name. Compose passes the result of the Android document picker back once, including cancellation.
2. Rust accepts one active transfer, gets a fresh TorBox link and reads bounded buffers.
3. The Android adapter writes each buffer to the provider for the chosen URI. Rust counts delivered bytes, checks cancellation and verifies the expected length when supplied.
4. After a successful close, Rust removes that item from the basket. Rust reports progress through FileDestination after writes, at most every 250 ms plus a final successful close notification. Android displays the byte count without polling.

The transfer is foreground-only. There is no resumable chunk store, UIDT job or HTTP/3 path yet. A blocking read can delay a stop request. An incomplete file may remain after cancellation. Session history and basket data live in memory. Only optional account keys and display preferences persist. The platform player uses Android VideoView. No claim of full TorBox endpoint coverage is made.

## Adding features

Keep new API payloads, application decisions and side effects in Rust. Give Compose typed results rather than arbitrary JSON. Add a callback trait when a feature needs Android-only functionality. The generated binding directory is recreated by the native build. There is no hand-written JNI. Android UniFFI bindings use JNA.

Run `cargo test --manifest-path core/Cargo.toml --workspace --locked` and `python3 scripts/release-guard.py` before the full build. The guard detects common networking and JSON imports in app Kotlin. APK checks validate five native entry points per ABI along with alignment, the package identity, and the included GPL text. These tests complement device testing. See [BUILD.md](BUILD.md).


## UI and device boundary

Rust chooses the refresh operation for the current view, groups and searches settings, formats transfer sizes, prepares save names and computes playback progress. The Rust client also owns paging, request encoding, account state, the basket, transfer cancellation and release verification. See [TorBox API coverage](docs/TORBOX-API.md).

The shared Material 3 Expressive UI renders Rust snapshots. Kotlin connects Compose gestures, D-pad and Menu events, window and lifecycle callbacks, Android Keystore, the document picker, the platform player, package installation and launcher aliases. Rust chooses which display fields to persist and reads existing preferences. Android stores the resulting values locally and reports the launcher icon from PackageManager. Compose draws the gradients, stars, ridges and trees from the Rust poster layout. The cover geometry can change when upgrading. No image file or poster cache migration is required. The application never needs a TorBox credential during a build.
