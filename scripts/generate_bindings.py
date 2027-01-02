#!/usr/bin/env python3
"""
Deterministic UniFFI Kotlin bindings generator for Boxvi.

Runs `uniffi-bindgen` against `boxvi-core` and normalizes UniFFI 0.33's `BoxviException`
`message` field so it cleanly overrides `kotlin.Throwable.message` without duplicate
property collisions.
"""

from __future__ import annotations

import pathlib
import re
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
RUST_DIR = ROOT / "rust"
OUT_DIR = ROOT / "android" / "app" / "src" / "main" / "java"
BINDINGS_FILE = OUT_DIR / "dev" / "boxvi" / "android" / "core" / "boxvi_core.kt"


def normalize_boxvi_exception(src: str) -> str:
    """Fix UniFFI 0.33 generated `BoxviException` variants where `message` clashes with Throwable."""
    pattern = re.compile(
        r"sealed class BoxviException: kotlin\.Exception\(\) \{.*?companion object ErrorHandler",
        re.DOTALL,
    )

    def repl(match: re.Match[str]) -> str:
        block = match.group(0)
        # Convert `val `message`: kotlin.String` -> `override val `message`: kotlin.String`
        block = re.sub(
            r"(?<!override )val `message`: kotlin\.String",
            "override val `message`: kotlin.String",
            block,
        )
        # Drop duplicate UniFFI-generated `override val message get() = ...` body on subclasses
        block = re.sub(
            r"\{\s*override val message\s*\n\s*get\(\) = [^\n]+\n\s*\}",
            "",
            block,
        )
        return block

    updated, count = pattern.subn(repl, src, count=1)
    if count != 1:
        raise RuntimeError("Could not locate BoxviException block in generated boxvi_core.kt")
    return updated


def main() -> int:
    # Build host cdylib so uniffi-bindgen can extract metadata cleanly without needing an Android .so
    subprocess.run(
        ["cargo", "build", "--locked", "-p", "boxvi-core", "--lib"],
        cwd=RUST_DIR,
        check=True,
    )

    so_candidates = [
        RUST_DIR / "target" / "debug" / "libboxvi_core.so",
        RUST_DIR / "target" / "debug" / "libboxvi_core.dylib",
    ]
    lib_path = next((p for p in so_candidates if p.exists()), None)
    if lib_path is None:
        raise FileNotFoundError("Compiled host libboxvi_core shared library not found")

    subprocess.run(
        [
            "cargo",
            "run",
            "--locked",
            "-p",
            "boxvi-core",
            "--features",
            "bindgen",
            "--bin",
            "uniffi-bindgen",
            "--",
            "generate",
            "--library",
            str(lib_path),
            "--language",
            "kotlin",
            "--no-format",
            "--out-dir",
            str(OUT_DIR),
            "--config",
            str(RUST_DIR / "boxvi-core" / "uniffi.toml"),
        ],
        cwd=RUST_DIR,
        check=True,
    )

    if not BINDINGS_FILE.exists():
        raise FileNotFoundError(f"Expected generated bindings at {BINDINGS_FILE}")

    text = BINDINGS_FILE.read_text(encoding="utf-8")
    normalized = normalize_boxvi_exception(text)
    BINDINGS_FILE.write_text(normalized, encoding="utf-8")
    print(f"Generated & verified Kotlin UniFFI bindings: {BINDINGS_FILE.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
