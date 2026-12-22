#!/usr/bin/env python3
"""Release notes from CHANGELOG.md (Keep a Changelog), checked against the rules in AGENTS.md (Changelog).

usage:
  release_notes.py CHANGELOG.md <version> [<out.md>]   print / write the public notes of <version>
  release_notes.py CHANGELOG.md --check-current        check the section of appVersionName in gradle.properties

Errors are printed as GitHub Actions annotations and exit with status 1.
"""
import re
import sys
from pathlib import Path

CATEGORIES = ["Added", "Changed", "Deprecated", "Removed", "Fixed", "Security"]
NO_USER_FACING_CHANGES = "No user-facing changes."
VERSION = re.compile(r"^\d+\.\d+\.\d+(-[0-9A-Za-z.-]+)?$")


class ChangelogError(Exception):
    pass


def release_section(changelog: str, version: str) -> dict:
    """The section of `version`; raises ChangelogError with a readable message when it breaks a rule."""
    if not VERSION.match(version):
        raise ChangelogError(f'"{version}" is not a version like 1.2.3 or 1.2.3-beta.1')
    text = changelog.replace("\r\n", "\n").replace("\r", "\n")
    head = re.compile(rf"^## \[{re.escape(version)}\][ \t]*(?:-[ \t]*(\S+))?[ \t]*$", re.M)
    m = head.search(text)
    if not m:
        raise ChangelogError(f'CHANGELOG.md has no "## [{version}] - YYYY-MM-DD" section')
    date = m.group(1) or ""
    if not re.fullmatch(r"\d{4}-\d{2}-\d{2}", date):
        raise ChangelogError(f'The {version} heading needs a date: "## [{version}] - YYYY-MM-DD"')
    rest = text[m.end():]
    nxt = re.search(r"^## |^\[[^\]]+\]:", rest, re.M)
    body = (rest[: nxt.start()] if nxt else rest).strip()
    if not body:
        raise ChangelogError(f'The {version} section is empty (write "{NO_USER_FACING_CHANGES}" if nothing visible changed)')
    if body == NO_USER_FACING_CHANGES:
        return {"version": version, "date": date, "body": body}

    category, bullets, counts = "", 0, {}
    for line in body.split("\n"):
        if not line.strip():
            continue
        h = re.match(r"^###\s+(.+?)\s*$", line)
        if h:
            category = h.group(1)
            if category not in CATEGORIES:
                raise ChangelogError(f'{version}: "{category}" is not one of {", ".join(CATEGORIES)}')
            if category in counts:
                raise ChangelogError(f'{version}: "### {category}" appears twice')
            counts[category] = 0
            continue
        if re.match(r"^- \S", line):
            if not category:
                raise ChangelogError(f'{version}: an entry comes before any "### Added" / "### Fixed" / ... heading')
            bullets += 1
            counts[category] += 1
            continue
        if re.match(r"^ {2,}\S", line) and category:
            continue  # wrapped entry
        raise ChangelogError(f'{version}: unexpected line {line!r} (use "### Category" headings and "- " entries)')
    for c, n in counts.items():
        if n == 0:
            raise ChangelogError(f'{version}: "### {c}" has no entries; remove the heading')
    if bullets == 0:
        raise ChangelogError(f"{version}: no entries")
    return {"version": version, "date": date, "body": body}


def release_notes(section: dict, app_name: str) -> str:
    """The changelog section, then a rule and a short footer. The in-app updater cuts the notes at the rule."""
    v = section["version"]
    return "\n".join([
        f"## What's new in {app_name} {v}",
        "",
        section["body"],
        "",
        "---",
        "",
        f"**{app_name}** is a free offline music player for Android 9 and later: synced lyrics, a 32-band equalizer, a tag "
        "editor, gapless playback, and FLAC, APE, WavPack and DSD support.",
        "",
        f"**Download:** `{app_name.replace(' ', '-')}-{v}-release.apk` below, or update from inside the app "
        "(**Settings › About › Check for updates**). `SHA256SUMS.txt` lists the checksums. "
        f"[About {app_name}](https://github.com/{gradle_property('updateRepo')}#readme)",
        "",
    ])


def gradle_property(name: str) -> str:
    props = Path(__file__).resolve().parent.parent / "gradle.properties"
    for line in props.read_text(encoding="utf8").splitlines():
        if line.strip().startswith(name + "="):
            return line.split("=", 1)[1].strip()
    raise ChangelogError(f"gradle.properties has no {name}")


def main(argv: list) -> int:
    if len(argv) < 2:
        print(__doc__, file=sys.stderr)
        return 2
    path, version = argv[0], argv[1]
    try:
        text = Path(path).read_text(encoding="utf8")
        if version == "--check-current":
            current = gradle_property("appVersionName")
            release_section(text, current)
            print(f"CHANGELOG.md has a valid section for {current}")
            return 0
        notes = release_notes(release_section(text, version.removeprefix("v")), gradle_property("appDisplayName"))
        if len(argv) > 2:
            Path(argv[2]).write_text(notes, encoding="utf8")
        sys.stdout.write(notes)
        return 0
    except ChangelogError as e:
        print(f"::error file=CHANGELOG.md::{e}")
        return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
