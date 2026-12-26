# Build Boxvi

Extract the source archive at the root of a new GitHub repository on `main`. Include hidden files, especially `.github/workflows`, and the Gradle wrapper JAR. No personal keys belong in Git. No scheduled jobs, debug APKs or automatic push builds.

## Check a build

Run **Actions → Build → Run workflow → main**. This compiles both targets without signing or publishing. The temporary `unsigned` artifact cannot be installed as is. No signing secrets are required. A check on main uses the initial development version. Choose **Re-run failed jobs** after resolving transient failures.

## Publish from the main branch

1. Review the exact source revision and workflows. Restrict writes to main and tag creation to the release process. Do not run workflows from untrusted revisions.
2. Create a GitHub Environment called `release`. Under **Deployment branches and tags** allow only tags matching `v*`. Require owner review, allow the owner to approve their own run if working alone and disable protection bypass. Do not add a release branch. If these controls are unavailable or GitHub must not receive your key, do not upload it. Sign the unsigned APKs offline instead.
3. On your own machine inspect the public certificate using `keytool -list -v -keystore YOUR_FILE -alias YOUR_ALIAS`. Set **Settings → Secrets and variables → Actions → Variables** → `BOXVI_CERT_SHA256` to the public certificate SHA-256 fingerprint. Colons are accepted. This is separate from the hash of the keystore file.
4. Only under **Settings → Environments → release → Environment secrets**, add `ANDROID_KEYSTORE_BASE64` (single line base64 of a dedicated single-key keystore), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. Base64 is not encryption. Keep an encrypted offline backup. Never use a web converter or paste secrets into source, logs or chat. First rehearse with a disposable key in a separate test repository.
5. Enable Actions and permit the built-in token to create tags, dispatch workflows and publish releases. Keep the four environment secrets unavailable to planning, building and publishing. The signing job uses a fresh hosted runner, no repository checkout, a network-isolated signing subprocess and a temporary file in memory. GitHub and the runner remain trusted parties. Review both APK checksums, workflow revision and tag before approving.
6. Update `RELEASE.md` in English for each release. Run **Release**, select **main**, check **Publish release**, and leave **Start v1.0.0** off for patch releases. The release workflow runs against the new tag. Approve only the expected signing job. If it fails, re-run the failed jobs of that tag. Never move a tag. Pending tags block new releases. The only exception is the original failed v0.1.0 commit when GitHub has no draft or release for it. A fix on main can then produce v0.1.1.
7. Subsequent commits under common, core, mobile or tv use `feat:`, `fix:`, `perf:`, `ui:` or `style:`. The highest change wins. Breaking changes bump minor before 1.0 and major after. Documentation alone produces no new version. Version names are derived from tags. Notes are curated in RELEASE.md, not copied from the commit log.

## Rust workspace

Read [the runtime overview](ARCHITECTURE.md) before modifying the app. Commit the complete core/domain directory and core/src/settings.json. Generated bindings and Android native libraries are local build outputs. Keep LICENSE and common/res/raw/gpl.txt identical. For published APKs, retain the complete corresponding source for that release tag and the relevant build scripts.

## Local release build

Use Linux x86-64 with JDK 25 (JVM bytecode 17), Android platform 37.2, build tools 37.0.0, Android NDK r30 (30.0.16248370), CMake, Ninja, Clang, Rust stable via rustup, Python 3.11 or newer, binutils and Bash. Set ANDROID_HOME and JAVA_HOME. Set ANDROID_NDK_HOME to the NDK installation. Run `bash scripts/build.sh v0.1.0`. Generated UniFFI bindings and native libraries are created before Gradle runs. Open the project in Android Studio after that step.

The publishing preflight uses Node.js 26.15.1 from `.node-version`. Run `node scripts/check-release.mjs` in a Git checkout. Hosted actions use their own Node runtime. The Android app ships no Node runtime. Keep the full history when cloning. For a SHA-256 repository use a Git version with SHA-256 support and check `git rev-parse --show-object-format` before fetching into an existing directory.

## Before shipping

- Inspect both signed APKs on 4 KB and 16 KB devices. Check `adb shell getconf PAGE_SIZE` for 4096 and 16384. Launch, connect, page the list, rotate, switch the icon, sign out and restart. Include D-pad and TV launcher tests. Static alignment does not replace these tests.
- Retry a slow connection, invalid key and empty library. Never include a real key in a test fixture. Verify that private details do not appear in logs or backups.
- Verify certificate continuity for upgrades. Never distribute an APK signed by a temporary test certificate.

## GitHub artifact attestations

Signed releases require GitHub artifact attestations. Public repositories are supported on free plans. Private or internal repositories require GitHub Enterprise Cloud. Allow GitHub-created actions. No additional secrets are needed.

Expand **SHA-256** in each job summary to copy the full digest for a file. For a download, use the Publish summary or the published SHA256SUMS. Signing changes the APK digests.

The CycloneDX inventory uses a deterministic UUID derived from its contents. The build checks the inventory before signing. After certificate and alignment checks the publish job creates one GitHub build provenance attestation covering both signed APKs, the CycloneDX file and SHA256SUMS. Only this job requests OIDC and attestation write permissions. A failure stops publication. The unsigned main check skips this step.

[View Boxvi attestations](https://github.com/nytharrea/Boxvi/attestations). To verify downloaded files with an authenticated current GitHub CLI, set the tag to the release you downloaded and run the following in the download folder.

```bash
tag=v0.1.1
for file in "Boxvi-$tag-Mobile.apk" "Boxvi-$tag-TV.apk" "Boxvi-$tag-SBOM.json" SHA256SUMS; do
  gh attestation verify "$file" --repo nytharrea/Boxvi \
    --signer-workflow nytharrea/Boxvi/.github/workflows/release.yml \
    --source-ref "refs/tags/$tag" || exit 1
done
sha256sum -c SHA256SUMS
```

Provenance identifies the workflow that produced the release files. Keep Android signing certificate checks enabled.

## Dependency inventory and review

The second attestation binds the CycloneDX inventory to the APKs. Check it for each APK using GitHub CLI.

```bash
gh attestation verify "Boxvi-$tag-Mobile.apk" --repo nytharrea/Boxvi --predicate-type https://cyclonedx.org/bom --source-ref "refs/tags/$tag"
```

The inventory lists resolved release runtime artifacts from both Android modules and Cargo packages resolved for the three Android targets, including build dependencies. It records declared license names when available. This is a flat component inventory, not an audit of embedded code or legal compliance.

Review Dependabot changes manually. Cargo uses the committed lockfile. To refresh Gradle checksums and release compile/runtime locks after an intentional upgrade, first generate bindings and then run the following on Linux with the same trusted repositories.

```bash
bash scripts/native.sh
bash gradlew --write-locks --write-verification-metadata sha256 :mobile:releaseInventory :tv:releaseInventory :mobile:assembleRelease :tv:assembleRelease
git diff -- settings-gradle.lockfile gradle/verification-metadata.xml mobile/gradle.lockfile tv/gradle.lockfile
```

Validate new hashes against the upstream publisher before accepting them. Bootstrap hashes establish a local baseline. Never auto-accept verification changes in CI. To compare two unsigned builds of the same committed revision locally, use `bash scripts/repeat-build.sh v0.1.0`. Keep the same Rust, JDK, SDK, NDK and Linux versions. A repeatability test on one machine does not establish reproducibility on other hosts. ECDSA signatures are excluded.

## API contract review

See the [TorBox operation inventory](docs/TORBOX-API.md). The audit runs offline against a saved OpenAPI document. Tests using live accounts are separate.

## Safety checks

Check the pin in core/src/updater.rs before the first release. The updater uses the GitHub release asset SHA-256 digest and the pinned Android certificate. It does not perform SLSA verification on the phone. Updates are user-initiated and require Android installer confirmation. This APK installation permission targets direct GitHub distribution. Review store policy before publishing through an app store.

Baseline profile rules are hand-written launch hints. Measure startup on a real device. No SQL database is used. For upgrades use the device checks above. Rust zeroizes selected owned input buffers. Kotlin strings and platform networking internals can retain copies. The release guard rejects common direct logging calls in project sources. Do not collect raw logs with account data. The network policy applies to Android traffic. Rust uses its own TLS stack.
