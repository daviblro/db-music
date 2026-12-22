# Security Policy

## Supported versions

Only the [latest release](https://github.com/daviblro/own-music/releases/latest) gets security fixes. Installed copies
offer updates from this repository when **Settings › About › Check automatically** is on.

## Reporting a vulnerability

Please report it privately, **not** in a public issue: open the
[Security tab › Report a vulnerability](https://github.com/daviblro/own-music/security/advisories/new) form.

Include the OwnMusic version, what an attacker could do, and the steps or a file that shows it. Once a fix is released,
the report can be published as an advisory, crediting you if you like.

## Scope

In scope: the OwnMusic app, its update mechanism, its built-in decoders (Monkey's Audio, WavPack, DSD), and how it
handles audio files, tags, lyrics, playlists and backups.

## Good to know

- Updates are checked against the release's `SHA256SUMS.txt`, and Android only installs an update signed with the same
  key as the installed app.
