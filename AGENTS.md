# Project guidance

**OwnMusic**: Android music player in Kotlin + Jetpack Compose (Media3, Room, DataStore, Coil). One module, `app/`.
Behaviour reference: `docs/REA-SPEC.md`. Build and release steps: `docs/development.md`.

## Workflow

- Default branch `main`. CI (`.github/workflows/ci.yml`, Ubuntu): changelog check for the current version, unit
  tests, lint, debug + release builds.
- Release = tag `vX.Y.Z` matching `appVersionName` in `gradle.properties`: in `CHANGELOG.md` rename `## Unreleased`
  to `## [X.Y.Z] - YYYY-MM-DD` (new empty `Unreleased` above, link at the bottom), set `appVersionName=X.Y.Z`, commit
  both as `Version X.Y.Z`, push, `git tag -a vX.Y.Z -m "Version X.Y.Z"`, push the tag. The release workflow checks the
  tag is on `main` and CI passed for it, takes the release notes from that version's `CHANGELOG.md` section (fails
  without a valid one), builds and signs the APK and publishes a GitHub release with `SHA256SUMS.txt`, which the
  in-app updater installs from. A tag containing `-` is a pre-release. Steps in `docs/development.md`.
  **Do these steps only on explicit instruction.**
- Commit messages: imperative summary line, optional body. Keep unrelated changes in separate commits.
- **Changelog:** a commit with a user-visible change adds its entry under `## Unreleased` in `CHANGELOG.md` in the
  same commit. The file is the public release notes (release page, the app's changelog and its update pop-up), so:
  - Only what a user of the app notices. No CI, workflow, docs-only, refactor, test or dependency entries unless
    users see the effect. "Nothing visible" releases say `No user-facing changes.`
  - Categories are `### Added`, `### Changed`, `### Deprecated`, `### Removed`, `### Fixed`, `### Security`, each
    with at least one `- ` entry (wrapped lines indented two spaces); `scripts/release_notes.py` enforces this.
  - Describe the difference from the last release, not the commit history: a feature added and then fixed or
    reworked before the release is one *Added* entry describing what ships; a bug introduced and fixed between
    releases has no entry; *Fixed* / *Changed* / *Removed* only for behaviour the last release really had. Edit
    existing Unreleased entries instead of stacking a new one for the same feature.
  - Name where it is in the app in bold (**Settings › Audio**, **Now playing › Queue**) and say what the user gets,
    in plain words; no file names, function names or internal terms. Keep each entry to one to three sentences.
    A bold name that is exactly a screen in `PLACES` (`update/ChangelogUi.kt`, e.g. **Settings › Audio**) becomes a link
    in the app.
  - Released sections are history: do not rewrite them except to fix a factual error.
- When behaviour changes, update `docs/REA-SPEC.md` / `docs/development.md` in the same commit. Keep `README.md` a
  short front page.

## Gotchas

- The app is named OwnMusic (`app_name`, `appDisplayName`; repository `own-music`), but the application ID and package stay
  `app.musicplayer`: changing the ID would make it a different app that installed copies cannot update to.
- Release builds must be signed with the same key every time, or installed apps refuse the update.
- Home-screen widgets are RemoteViews: only framework attributes (`android:tint`, not `app:tint`).
