#!/usr/bin/env python3
"""
SHA-256 & SHA-1 Git-native Conventional Commits SemVer + sleek Release Notes &
Fastlane changelog generator for Boxvi.
Uses the system `git` binary directly (zero Node.js, zero libgit2 SHA-256 limits).

Privacy & signal hygiene:
- Never includes author names, author emails, or commit hashes in Release Notes / CHANGELOG.
- Strictly filters out internal/non-app commits (ci, cargo, build, chore, test, docs,
  refactor, dependabot, fastlane, workflows, signing, tooling, etc.).
- Separates New Features, Bug Fixes, Security, Performance, and Design cleanly with icons.
- Generates <= 500-char Fastlane changelogs matching Android deterministic versionCodes.
"""

from __future__ import annotations

import argparse
import datetime as dt
import pathlib
import re
import subprocess
import sys

REPO_URL = "https://github.com/nytharrea/Boxvi"
INITIAL_TAG = "v1.0.0"
SIGNING_CERT_SHA256 = (
    "AA:5D:44:11:07:D9:C3:22:21:F0:2F:C7:D4:37:F5:15:"
    "81:D6:77:D7:D3:68:7A:67:9A:79:FD:0A:0F:5F:6D:7D"
)

SEMVER_TAG_RE = re.compile(r"^v(\d+)\.(\d+)\.(\d+)$")
ANY_RELEASE_TAG_RE = re.compile(
    r"^v(\d+)\.(\d+)\.(\d+)(?:-(alpha|beta|rc)\.(\d+))?$"
)
CONVENTIONAL_RE = re.compile(
    r"^(?P<type>[a-z]+)(?:\((?P<scope>[^)]+)\))?(?P<breaking>!)?:\s*(?P<desc>.+)$"
)
INTERNAL_MARKER_RE = re.compile(r"\[(?:skip[- ]?notes|internal)\]", re.IGNORECASE)
STRIP_SKIP_CI_RE = re.compile(r"\s*\[skip ci\]\s*", re.IGNORECASE)

# Strictly app-facing categories — each renders under its own icon-backed heading
# (headings with 0 items are automatically omitted so release notes stay spotless).
USER_FACING_GROUPS: list[tuple[str, str, str]] = [
    ("breaking", "💥 Breaking Changes", "Breaking Changes"),
    ("feat", "✨ New Features", "New Features"),
    ("theme", "🎨 Themes & Design", "Themes & Design"),
    ("perf", "⚡ Performance & Optimization", "Performance & Optimization"),
    ("fix", "🐛 Bug Fixes", "Bug Fixes"),
    ("security", "🛡️ Security & Privacy", "Security & Privacy"),
    ("improve", "🔧 Improvements", "Improvements"),
    ("i18n", "🌍 Localization & Accessibility", "Localization & Accessibility"),
]

# Explicit commit types eligible for user-facing Release Notes
TYPE_TO_GROUP: dict[str, str] = {
    "feat": "feat",
    "feature": "feat",
    "theme": "theme",
    "design": "theme",
    "ui": "theme",
    "ux": "theme",
    "style": "theme",
    "perf": "perf",
    "opt": "perf",
    "optimize": "perf",
    "fix": "fix",
    "bugfix": "fix",
    "hotfix": "fix",
    "sec": "security",
    "security": "security",
    "privacy": "security",
    "improve": "improve",
    "enhance": "improve",
    "polish": "improve",
    "i18n": "i18n",
    "l10n": "i18n",
    "a11y": "i18n",
}

ALLOWED_TYPES = set(TYPE_TO_GROUP.keys())

# Types that bump SemVer minor (1.X.0) instead of patch (1.0.X)
MINOR_BUMP_TYPES = {"feat", "feature", "theme"}

# Scopes that automatically route `feat(...)` / `fix(...)` into a dedicated category
THEME_SCOPES = {"theme", "themes", "palette", "palettes", "design", "ui", "ux", "icon", "icons", "splash", "refresh"}
SECURITY_SCOPES = {"security", "privacy", "vault", "keystore", "auth"}
PERF_SCOPES = {"perf", "performance", "opt", "optimization", "speed", "startup", "memory", "battery"}
I18N_SCOPES = {"i18n", "l10n", "lang", "locale", "translation", "translations", "a11y", "accessibility"}

# Non-app / engineering scopes strictly excluded from Release Notes & SemVer bumps
EXCLUDED_SCOPES = {
    "ci",
    "cd",
    "cargo",
    "build",
    "deps",
    "dep",
    "release",
    "test",
    "tests",
    "docs",
    "doc",
    "readme",
    "contract",
    "lint",
    "clippy",
    "fmt",
    "rustfmt",
    "workflow",
    "workflows",
    "gradle",
    "scripts",
    "script",
    "chore",
    "infra",
    "actions",
    "runner",
    "github",
    "dependabot",
    "zizmor",
    "fastlane",
    "metadata",
    "screenshots",
    "screenshot",
    "assets",
    "social",
    "license",
    "licenses",
    "sbom",
    "signing",
    "keystore-ci",
    "audit",
    "deny",
    "toolchain",
    "tooling",
    "bindgen",
    "ffi",
    "proguard",
    "r8",
    "sdk",
    "ndk",
    "version",
    "changelog",
    "repo",
    "git",
}

# Relevant icons paired with human-readable Boxvi app area labels
SCOPE_DISPLAY: dict[str, tuple[str, str]] = {
    "home": ("🏠", "Home"),
    "library": ("📚", "Library"),
    "torrents": ("🧲", "Torrents"),
    "torrent": ("🧲", "Torrents"),
    "webdl": ("🌐", "Web Downloads"),
    "usenet": ("📰", "Usenet"),
    "downloads": ("⬇️", "Device Downloads"),
    "download": ("⬇️", "Device Downloads"),
    "details": ("📄", "Item Details"),
    "watch": ("🎬", "Watch & Catalog"),
    "addons": ("🧩", "Watch Addons"),
    "addon": ("🧩", "Watch Addons"),
    "ai": ("🤖", "AI Assistant"),
    "assistant": ("🤖", "AI Assistant"),
    "stats": ("📊", "Statistics"),
    "rss": ("📡", "RSS Feeds"),
    "status": ("🩺", "Service Status"),
    "speedtest": ("⚡", "CDN Speedtest"),
    "refresh": ("🎟️", "Pull to Refresh"),
    "splash": ("🚀", "Launch Animation"),
    "theme": ("🎨", "Themes"),
    "themes": ("🎨", "Themes"),
    "palette": ("🎨", "Themes"),
    "palettes": ("🎨", "Themes"),
    "design": ("✨", "Design"),
    "icon": ("🎟️", "App Icon"),
    "icons": ("🎟️", "App Icon"),
    "ui": ("📱", "Interface"),
    "ux": ("📱", "Experience"),
    "auth": ("🔑", "Sign-In"),
    "account": ("👤", "Account"),
    "settings": ("⚙️", "Settings"),
    "notifications": ("🔔", "Notifications"),
    "cache": ("💾", "Local Cache"),
    "storage": ("💾", "Local Storage"),
    "startup": ("🚀", "Startup"),
    "memory": ("🧠", "Memory"),
    "battery": ("🔋", "Battery"),
    "net": ("🌐", "Network"),
    "vault": ("🔐", "Keystore Vault"),
    "security": ("🔒", "Security"),
    "privacy": ("🛡️", "Privacy"),
    "updates": ("⬆️", "Updates"),
    "fdroid": ("📦", "F-Droid"),
    "i18n": ("🌍", "Languages"),
    "l10n": ("🌍", "Languages"),
    "a11y": ("♿", "Accessibility"),
    "accessibility": ("♿", "Accessibility"),
}

CHANGELOG_HEADER = """# Changelog

All notable user-facing changes to **Boxvi** are documented in this file.
"""


def classify_commit(commit: dict[str, str | bool]) -> str:
    """Route a parsed user-facing commit into exactly one clean release-note category."""
    if commit.get("breaking"):
        return "breaking"
    ctype = str(commit["type"])
    scope = str(commit["scope"])

    # Dedicated scope routing so e.g. `feat(theme): ...` lands under Themes & Design
    # and `fix(security): ...` lands under Security & Privacy.
    if scope in SECURITY_SCOPES:
        return "security"
    if scope in PERF_SCOPES:
        return "perf"
    if scope in I18N_SCOPES:
        return "i18n"
    if scope in THEME_SCOPES and ctype in ("feat", "feature", "theme", "design", "ui", "ux", "style", "improve", "enhance", "polish"):
        return "theme"

    return TYPE_TO_GROUP.get(ctype, "feat")


def run_git(*args: str) -> str:
    proc = subprocess.run(
        ["git", *args],
        check=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
    )
    return proc.stdout


def compute_base_version_code(tag: str) -> int:
    """Matches computeBaseVersionCode() in android/app/build.gradle.kts exactly."""
    m = ANY_RELEASE_TAG_RE.match(tag.strip())
    if not m:
        raise ValueError(f"Unsupported release tag format: {tag}")
    major = int(m.group(1))
    minor = int(m.group(2))
    patch = int(m.group(3))
    stage = m.group(4) or ""
    stage_num = int(m.group(5)) if m.group(5) else 0
    stage_code = {
        "alpha": 10 + stage_num,
        "beta": 20 + stage_num,
        "rc": 30 + stage_num,
    }.get(stage, 99)
    return major * 1_000_000 + minor * 10_000 + patch * 100 + stage_code


def list_semver_tags() -> list[tuple[tuple[int, int, int], str]]:
    out = run_git("tag", "-l", "v*.*.*")
    tags: list[tuple[tuple[int, int, int], str]] = []
    for line in out.splitlines():
        tag = line.strip()
        m = SEMVER_TAG_RE.match(tag)
        if m:
            ver = (int(m.group(1)), int(m.group(2)), int(m.group(3)))
            tags.append((ver, tag))
    tags.sort(key=lambda item: item[0])
    return tags


def parse_user_facing_commits(rev_range: str | None) -> list[dict[str, str | bool]]:
    args = ["log", "--no-merges", "--format=%s%x1f%b%x1e"]
    if rev_range:
        args.append(rev_range)
    raw = run_git(*args)
    commits: list[dict[str, str | bool]] = []
    seen_bullets: set[tuple[str, str, str]] = set()
    for record in raw.split("\x1e"):
        record = record.strip("\r\n")
        if not record:
            continue
        parts = record.split("\x1f", 1)
        subject = parts[0].strip()
        body = parts[1].strip() if len(parts) > 1 else ""
        if not subject:
            continue
        if subject.startswith(("chore(release):", "Merge ", 'Revert "chore')):
            continue
        if INTERNAL_MARKER_RE.search(subject) or INTERNAL_MARKER_RE.search(body):
            continue
        subject = STRIP_SKIP_CI_RE.sub("", subject).strip()
        m = CONVENTIONAL_RE.match(subject)
        if not m:
            continue
        ctype = m.group("type").lower()
        if ctype not in ALLOWED_TYPES:
            continue
        scope = (m.group("scope") or "").strip().lower()
        if scope in EXCLUDED_SCOPES:
            continue

        breaking = (
            bool(m.group("breaking"))
            or ("BREAKING CHANGE:" in body)
            or ("BREAKING-CHANGE:" in body)
        )
        desc = m.group("desc").strip()
        dedupe_key = (ctype, scope, desc.lower())
        if dedupe_key in seen_bullets:
            continue
        seen_bullets.add(dedupe_key)
        commits.append(
            {
                "type": ctype,
                "scope": scope,
                "breaking": breaking,
                "desc": desc,
            }
        )
    return commits


def compute_next_tag() -> str:
    tags = list_semver_tags()
    if not tags:
        return INITIAL_TAG

    (major, minor, patch), latest_tag = tags[-1]
    commits = parse_user_facing_commits(f"{latest_tag}..HEAD")
    if not commits:
        return latest_tag

    has_breaking = any(bool(c["breaking"]) for c in commits)
    has_minor = any(str(c["type"]) in MINOR_BUMP_TYPES for c in commits)

    if major == 0:
        if has_breaking or has_minor:
            return f"v0.{minor + 1}.0"
        return f"v0.{minor}.{patch + 1}"

    if has_breaking:
        return f"v{major + 1}.0.0"
    if has_minor:
        return f"v{major}.{minor + 1}.0"
    return f"v{major}.{minor}.{patch + 1}"


def format_bullet(
    commit: dict[str, str | bool], with_icons: bool, group_key: str = ""
) -> str:
    desc = str(commit["desc"]).strip()
    if desc:
        desc = desc[0].upper() + desc[1:]
    scope = str(commit["scope"])
    breaking_badge = (
        ""
        if group_key == "breaking"
        else (
            "⚠️ **Breaking:** "
            if (commit["breaking"] and with_icons)
            else ("**BREAKING:** " if commit["breaking"] else "")
        )
    )

    if scope:
        if scope in SCOPE_DISPLAY:
            icon, label = SCOPE_DISPLAY[scope]
            prefix = f"{icon} **{label}:** " if with_icons else f"**{label}:** "
        else:
            label = scope.replace("-", " ").replace("_", " ").title()
            prefix = f"**{label}:** "
    else:
        prefix = ""

    return f"- {breaking_badge}{prefix}{desc}"


def format_plain_bullet(commit: dict[str, str | bool]) -> str:
    desc = str(commit["desc"]).strip()
    if desc:
        desc = desc[0].upper() + desc[1:]
    scope = str(commit["scope"])
    if scope in SCOPE_DISPLAY:
        _, label = SCOPE_DISPLAY[scope]
        return f"• {label}: {desc}"
    if scope:
        label = scope.replace("-", " ").replace("_", " ").title()
        return f"• {label}: {desc}"
    return f"• {desc}"


def render_changelog_section(
    version_tag: str, commits: list[dict[str, str | bool]], date_str: str
) -> str:
    ver = version_tag.removeprefix("v")
    lines = [f"## [{ver}] - {date_str}", ""]
    grouped: dict[str, list[dict[str, str | bool]]] = {
        key: [] for key, _, _ in USER_FACING_GROUPS
    }

    for c in commits:
        grouped[classify_commit(c)].append(c)

    emitted_any = False
    for key, _, plain in USER_FACING_GROUPS:
        items = grouped[key]
        if not items:
            continue
        emitted_any = True
        lines.append(f"### {plain}")
        for c in items:
            lines.append(format_bullet(c, with_icons=False, group_key=key))
        lines.append("")

    if not emitted_any:
        lines.append(f"- Stability and maintenance improvements for `{version_tag}`.")
        lines.append("")

    return "\n".join(lines).rstrip() + "\n"


def render_release_notes_markdown(
    tag: str,
    prev_tag: str | None,
    commits: list[dict[str, str | bool]],
    date_str: str,
) -> str:
    lines = [
        f"## 🚀 Boxvi {tag}",
        "",
        f"🗓️ _{date_str}_",
        "",
    ]

    grouped: dict[str, list[dict[str, str | bool]]] = {
        key: [] for key, _, _ in USER_FACING_GROUPS
    }
    for c in commits:
        grouped[classify_commit(c)].append(c)

    emitted_any = False
    for key, fancy, _ in USER_FACING_GROUPS:
        items = grouped[key]
        if not items:
            continue
        emitted_any = True
        lines.append(f"### {fancy}")
        for c in items:
            lines.append(format_bullet(c, with_icons=True, group_key=key))
        lines.append("")

    if not emitted_any:
        lines.append("### ✨ Highlights")
        lines.append(f"- Stability and reliability improvements for **{tag}**.")
        lines.append("")

    lines.extend(
        [
            "---",
            "",
            "### 📱 Download Guide",
            "",
            "| APK File | Recommended For |",
            "|---|---|",
            "| **`app-arm64-v8a-release.apk`** | Modern 64-bit Android phones *(smaller & recommended)* |",
            "| **`app-universal-release.apk`** | All Android devices *(arm64-v8a, armeabi-v7a, x86_64)* |",
            "",
            "> 💡 **Tip:** You can track automatic updates with **[Obtainium](https://obtainium.imranr.dev/)** by pasting this repository URL.",
            "",
            "<details>",
            "<summary><strong>🔐 Verify Signature, Checksums &amp; Provenance</strong></summary>",
            "",
            "**Signing Certificate SHA-256:**",
            "```text",
            SIGNING_CERT_SHA256,
            "```",
            "",
            "```bash",
            "sha256sum -c SHA256SUMS.txt --ignore-missing",
            "apksigner verify -v --min-sdk-version 29 --print-certs app-arm64-v8a-release.apk",
            "gh attestation verify app-arm64-v8a-release.apk --repo nytharrea/Boxvi",
            "```",
            "",
            "📦 A CycloneDX 1.5 dependency inventory (`boxvi-sbom.cdx.json`) is attached to every release.",
            "",
            "</details>",
        ]
    )

    if prev_tag:
        lines.extend(
            [
                "",
                f"🔗 **Full Changelog:** {REPO_URL}/compare/{prev_tag}...{tag}",
            ]
        )

    return "\n".join(lines).rstrip() + "\n"


def render_fastlane_changelog(tag: str, max_chars: int = 500) -> str:
    """Renders a concise <= 500-char plain-text changelog for F-Droid / Obtainium."""
    tags = list_semver_tags()
    tag_names = [t for _, t in tags]
    if tag in tag_names:
        idx = tag_names.index(tag)
        prev_tag = tag_names[idx - 1] if idx > 0 else None
        rev_range = f"{prev_tag}..{tag}" if prev_tag else tag
    else:
        prev_tag = tag_names[-1] if tag_names else None
        rev_range = f"{prev_tag}..HEAD" if prev_tag else None

    commits = parse_user_facing_commits(rev_range)
    if not commits:
        return f"Stability and reliability improvements for Boxvi {tag}.\n"

    lines: list[str] = []
    used = 0
    for c in commits:
        bullet = format_plain_bullet(c)
        needed = len(bullet) + 1
        if used + needed > max_chars - 24:
            if not lines:
                lines.append(bullet[: max_chars - 4].rstrip() + "...")
            else:
                lines.append("• And more improvements.")
            break
        lines.append(bullet)
        used += needed

    return "\n".join(lines).rstrip() + "\n"


def get_tag_date(tag: str) -> str:
    try:
        out = run_git("log", "-1", "--format=%cs", tag).strip()
        if out:
            return out
    except subprocess.CalledProcessError:
        pass
    return dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%d")


def render_full_changelog(upcoming_tag: str | None = None) -> str:
    tags = list_semver_tags()
    sections: list[str] = []

    if upcoming_tag and all(t != upcoming_tag for _, t in tags):
        rev_range = f"{tags[-1][1]}..HEAD" if tags else None
        unreleased_commits = parse_user_facing_commits(rev_range)
        if unreleased_commits:
            today = dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%d")
            sections.append(
                render_changelog_section(upcoming_tag, unreleased_commits, today)
            )

    for idx in range(len(tags) - 1, -1, -1):
        _, tag = tags[idx]
        prev_tag = tags[idx - 1][1] if idx > 0 else None
        rev_range = f"{prev_tag}..{tag}" if prev_tag else tag
        commits = parse_user_facing_commits(rev_range)
        sections.append(render_changelog_section(tag, commits, get_tag_date(tag)))

    return CHANGELOG_HEADER.rstrip() + "\n\n" + "\n".join(sections).rstrip() + "\n"


def render_release_notes(tag: str) -> str:
    tags = list_semver_tags()
    tag_names = [t for _, t in tags]
    if tag in tag_names:
        idx = tag_names.index(tag)
        prev_tag = tag_names[idx - 1] if idx > 0 else None
        rev_range = f"{prev_tag}..{tag}" if prev_tag else tag
        commits = parse_user_facing_commits(rev_range)
        return render_release_notes_markdown(tag, prev_tag, commits, get_tag_date(tag))

    prev_tag = tag_names[-1] if tag_names else None
    rev_range = f"{prev_tag}..HEAD" if prev_tag else None
    commits = parse_user_facing_commits(rev_range)
    today = dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%d")
    return render_release_notes_markdown(tag, prev_tag, commits, today)


def main() -> int:
    parser = argparse.ArgumentParser(
        description="SHA-256 Git-native SemVer, Release Notes & Fastlane changelog generator"
    )
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument("--next-tag", action="store_true", help="Print next SemVer tag")
    group.add_argument(
        "--update-changelog",
        metavar="TAG",
        help="Regenerate CHANGELOG.md including upcoming TAG",
    )
    group.add_argument(
        "--release-notes",
        metavar="TAG",
        help="Print clean user-facing Release Notes markdown for TAG",
    )
    group.add_argument(
        "--app-changelog",
        metavar="TAG",
        help="Print clean plain-text release highlights for update.json",
    )
    group.add_argument(
        "--write-fastlane-changelog",
        metavar="TAG",
        help="Write <=500-char Fastlane changelogs for universal & arm64 versionCodes",
    )
    args = parser.parse_args()

    if args.next_tag:
        print(compute_next_tag())
        return 0

    if args.update_changelog:
        content = render_full_changelog(upcoming_tag=args.update_changelog)
        pathlib.Path("CHANGELOG.md").write_text(content, encoding="utf-8")
        return 0

    if args.release_notes:
        print(render_release_notes(args.release_notes), end="")
        return 0

    if args.app_changelog:
        print(render_fastlane_changelog(args.app_changelog, max_chars=2000), end="")
        return 0

    if args.write_fastlane_changelog:
        tag = args.write_fastlane_changelog
        base_code = compute_base_version_code(tag)
        changelogs_dir = pathlib.Path("fastlane/metadata/android/en-US/changelogs")
        changelogs_dir.mkdir(parents=True, exist_ok=True)
        text = render_fastlane_changelog(tag)
        for code in (base_code * 10, base_code * 10 + 1):
            (changelogs_dir / f"{code}.txt").write_text(text, encoding="utf-8")
        print(
            f"Wrote Fastlane changelogs: {base_code * 10}.txt, {base_code * 10 + 1}.txt ({len(text)} chars)"
        )
        return 0

    return 1


if __name__ == "__main__":
    sys.exit(main())
