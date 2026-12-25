# Development

## Build

Requirements: JDK 21 and the Android SDK with `platforms;android-37.2`, `ndk;29.0.14206865` and `cmake;4.1.2`
(the native decoders).

```
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/<appDisplayName>-<version>-debug.apk
./gradlew :app:testDebugUnitTest :app:lintDebug
```

## Native decoders (`app/src/main/cpp`)

`libaudiodecoders.so` decodes Monkey's Audio, WavPack and DSD to float PCM for `NativeAudioExtractor`, which Media3
tries before its own extractors. It is built from vendored sources under `third_party/`: WavPack 5.9.0
(github.com/dbry/WavPack) and the Monkey's Audio SDK 13.70 (monkeysaudio.com), both BSD-3-Clause. DSD is decimated
to 88.2/96 kHz by `dsd.cpp` (DSF, DFF without DST compression, and WavPack DSD).

Android's media scanner doesn't index these formats (they are stored as `application/octet-stream`), so the app finds
them in folders the user picks through the Storage Access Framework (`ExtraFormats`).

To check decoding on a device without the app, build the command-line test with
`-DBUILD_DECODER_TEST=ON` (CMake, the NDK toolchain file and an ABI), push `decoder_test` and run
`decoder_test <file> <out.f32> [seekSeconds]`: it prints format and tags and writes interleaved float32 samples.

The version (`appVersionName`), the display name used in file names and release titles (`appDisplayName`) and the
repository the updater reads (`updateRepo`) live in `gradle.properties`. The version code is derived from the version,
so pre-releases sort below their release (`1.0.0-beta.2` < `1.0.0`).

## Name and icon

The name is `app_name` in `strings.xml` and `appDisplayName` in `gradle.properties`; keep them the same and
without spaces, since the name is also the APK's (`OwnMusic-<version>-release.apk`) and GitHub renames files that have
spaces.

The app was called Music (up to 0.1.10), DLMusic (0.1.11 and 0.1.12) and, unreleased, DB Music. What an installed copy
depends on never had the name in it, so leave these as they are when renaming:

- the application ID `app.musicplayer` and the signing key, or Android refuses the update;
- the class names of the activity, service and widget receivers, or placed widgets and shortcuts disappear;
- the storage names: `music.db`, the `settings` DataStore and the shared preferences.

Restoring a backup goes by the file's content, not its name, so backups made under any of these names still work.

The master icon is `docs/branding/icon.svg`. The launcher layers (`ic_launcher_bg`, `ic_launcher_fg`, and
`ic_launcher_mono` for themed icons) and `ic_notification` are hand-written vector drawables of the same shapes, so
change them together. `docs/branding/` also has `icon.png` (README) and `social-preview.png` (uploaded by hand under the
repository's *Settings › General › Social preview*).

## Release signing

Every release must be signed with the same key. Create it once and keep it (and its passwords) safe:

```
keytool -genkeypair -v -keystore release.jks -alias release -keyalg RSA -keysize 4096 -validity 10000
```

- **CI:** add repository secrets `ANDROID_KEYSTORE_BASE64` (`base64 -w0 release.jks`), `ANDROID_KEYSTORE_PASSWORD`,
  `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. A tag build fails without them; a manual *Run workflow* dry run falls
  back to the debug key.
- **Local:** a `keystore.properties` in the repository root (ignored by git) with `storeFile`, `storePassword`,
  `keyAlias`, `keyPassword`. Without it, `assembleRelease` is signed with the debug key.

## Releasing (`.github/workflows/release.yml`)

1. In `CHANGELOG.md`, rename `## Unreleased` to `## [0.2.0] - YYYY-MM-DD` (today's date), add a fresh empty
   `## Unreleased` above it and a `[0.2.0]: https://github.com/<owner>/<repo>/releases/tag/v0.2.0` link at the bottom.
   Read the entries once more as a user would (rules in `AGENTS.md`, *Changelog*). A release with nothing visible
   says `No user-facing changes.` Check it with `python3 scripts/release_notes.py CHANGELOG.md v0.2.0`.
2. Set `appVersionName=0.2.0` in `gradle.properties`, commit both as `Version 0.2.0` and push to `main`. CI runs
   `release_notes.py --check-current`, so it fails while the version has no valid section.
3. `git tag -a v0.2.0 -m "Version 0.2.0" && git push origin v0.2.0`.
4. The **verify** job checks the tag is `vX.Y.Z` (or `vX.Y.Z-pre`) on a commit of `main`, builds the release notes
   from that version's changelog section and waits for CI of that commit to pass. Meanwhile **build** checks the tag
   equals `appVersionName`, decodes the keystore, runs the unit tests, builds the signed APK, prints its certificate
   and uploads it to a **draft** release. Only when both pass does **publish** add `SHA256SUMS.txt` and the notes and
   publish the release (a tag with `-` becomes a pre-release). If verify fails, fix the cause on `main`, then delete
   and re-create the tag on the new commit. Re-running a tag's workflow updates the existing release's files.
5. *Run workflow* on the Actions tab (no tag) builds the APK and keeps it as a workflow artifact without releasing:
   a dry run.

**Private source, public releases.** The updater downloads without a token, so it needs public releases. If this
repository is private, create a public releases-only repository, set the repository variable `RELEASES_REPO` to it
(`owner/name`) and add a `RELEASES_TOKEN` secret (fine-grained token, that repository only, *Contents: read and
write*). The release is then also published there, and builds made by the workflow check that repository. Without the
variable, the updater reads this repository's releases. Set `updateRepo` in `gradle.properties` to match, for local
builds.

## In-app updates

**Settings › About › Check for updates** (and an automatic check on start, at most once an hour) reads
`GET /repos/<updateRepo>/releases` from the GitHub API, picks the newest non-draft release above the running version
(pre-releases only when *Include pre-releases* is on), downloads its `.apk`, checks it against `SHA256SUMS.txt`
(without that file it refuses to install) and installs it with `PackageInstaller`. Android asks once for permission to install apps from this source, and confirms
the first update; on Android 12+ later updates install without a prompt because the app is then its own installer.
The update pop-up shows the release body up to the `---` rule (the footer is for the release page only) and the notes
of every version in between. After the update, a notification opens the new version, which shows the changelog once.

The changelog (**Settings › About › Changelog**) is `CHANGELOG.md` itself: the build copies it into the app's assets
(`bundle<Variant>Changelog`) and `update/Changelog.kt` reads its released sections.

**Testing the updater locally:** build the newer version with
`./gradlew :app:assembleDebug -PappVersionName=0.1.1 -PupdateApi=http://127.0.0.1:8765 -PupdateRepo=test/music`,
serve a folder containing `repos/test/music/releases` (a JSON array shaped like the GitHub API response, with the APK
and `SHA256SUMS.txt` as assets) on port 8765, run `adb reverse tcp:8765 tcp:8765`, and install an older build made
with the same `-PupdateApi`/`-PupdateRepo`. Debug builds allow plain HTTP to 127.0.0.1 only.
