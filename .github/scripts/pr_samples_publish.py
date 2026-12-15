#!/usr/bin/env python3
"""Publish, render, and clean up Birch PR sample previews on GitHub Pages and Releases."""

from __future__ import annotations

import argparse
import datetime
import html
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path
from typing import Any

STICKY_MARKER = "<!-- birch-pr-samples -->"

APK_SPECS = [
    {
        "id": "birch",
        "filename": "birch-sample-debug.apk",
        "title": "Birch Core Android Sample",
        "badge": "Birch Core",
        "badge_class": "badge-birch",
        "package_id": "dev.babananick.birch.sample.birchandroid",
        "description": "Pure 4-screen Birch parity gallery (Counter, Animation, Layout, Scroll) on AndroidView with zero Skiko.",
    },
    {
        "id": "native",
        "filename": "native-sample-debug.apk",
        "title": "Native Android Sample",
        "badge": "Jetpack Compose",
        "badge_class": "badge-native",
        "package_id": "dev.babananick.birch.sample.nativeandroid",
        "description": "Idiomatic Jetpack Compose 4-screen reference implementation for side-by-side comparison.",
    },
    {
        "id": "interop",
        "filename": "interop-sample-debug.apk",
        "title": "Interop Showcase (Native + CMP)",
        "badge": "Native + CMP",
        "badge_class": "badge-interop",
        "package_id": "dev.babananick.birch.sample.interop",
        "description": "Unified Native (Compose BirchScreenView + Legacy ViewGroup/BirchAndroidView) and bidirectional Birch <-> Compose Multiplatform showcase.",
    },
    {
        "id": "views",
        "filename": "views-sample-debug.apk",
        "title": "Birch Views Showcase",
        "badge": "Pure Birch",
        "badge_class": "badge-wasm",
        "package_id": "dev.babananick.birch.sample.views",
        "description": "Pure-Birch LazyColumn, LazyRow, Grid, custom Paint, and BirchTheme showcase with zero Skiko.",
    },
]

DESKTOP_SPECS = [
    {
        "id": "birch-gtk",
        "title": "Birch Core (GTK4)",
        "badge": "GTK4 Desktop",
        "badge_class": "badge-wasm",
        "description": "Core 4-screen Birch sample gallery rendered natively with GTK4 and FlexLiteLayoutEngine.",
        "filenames": {
            "linux": "birch-core-linux-x64",
            "macos": "birch-core-macos-arm64.dmg",
            "windows": "birch-core-windows-x64.exe",
        },
    },
    {
        "id": "views-gtk",
        "title": "Views Showcase (GTK4)",
        "badge": "GTK4 · Pure Birch",
        "badge_class": "badge-wasm",
        "description": "Pure-Birch LazyColumn, LazyRow, Grid, Custom Paint, and Theme showcase on GTK4.",
        "filenames": {
            "linux": "birch-views-linux-x64",
            "macos": "birch-views-macos-arm64.dmg",
            "windows": "birch-views-windows-x64.exe",
        },
    },
    {
        "id": "interop-gtk",
        "title": "Interop Showcase C Host (GTK4)",
        "badge": "C11 GTK4 -> Birch -> GTK4",
        "badge_class": "badge-interop",
        "description": "Native C11 GTK4 host with statically linked Birch runtime embedding UserAreaScreen and native GTK4 slot widgets.",
        "filenames": {
            "linux": "birch-interop-gtk-linux-x64",
            "macos": "birch-interop-gtk-macos-arm64.dmg",
            "windows": "birch-interop-gtk-windows-x64.exe",
        },
    },
    {
        "id": "interop-jvm",
        "title": "Interop Showcase (Desktop JVM)",
        "badge": "JVM · Native + CMP",
        "badge_class": "badge-interop",
        "description": "Self-contained jpackage Compose Multiplatform Desktop app hosting BirchView & bidirectional Birch <-> CMP demos.",
        "filenames": {
            "linux": "birch-interop-jvm-linux-x64",
            "macos": "birch-interop-jvm-macos-arm64.dmg",
            "windows": "birch-interop-jvm-windows-x64.exe",
        },
    },
]

WEB_APP_SPECS = [
    {
        "id": "birch-wasm",
        "group": "core",
        "title": "Birch Core WasmJS",
        "badge": "Kotlin / Wasm",
        "badge_class": "badge-wasm",
        "btn_label": "Launch Birch Wasm",
        "btn_class": "btn",
        "description": "Pure-Birch Kotlin/Wasm 4-screen parity bundle running Canvas-free DOM nodes.",
    },
    {
        "id": "birch-js",
        "group": "core",
        "title": "Birch Core JS",
        "badge": "Kotlin / JS",
        "badge_class": "badge-birch",
        "btn_label": "Launch Birch JS",
        "btn_class": "btn",
        "description": "Pure-Birch Kotlin/JS production bundle using the identical reactive tree and DOM engine.",
    },
    {
        "id": "native",
        "group": "core",
        "title": "Native Web",
        "badge": "Vanilla ES6 + CSS",
        "badge_class": "badge-native",
        "btn_label": "Launch Native Web",
        "btn_class": "btn btn-secondary",
        "description": "Zero-dependency vanilla JavaScript and CSS 4-screen reference benchmark implementation.",
    },
    {
        "id": "interop-wasm",
        "group": "showcase",
        "title": "Interop Showcase (Native + CMP · WasmJS)",
        "badge": "Native + CMP · Wasm",
        "badge_class": "badge-interop",
        "btn_label": "Launch Interop Wasm",
        "btn_class": "btn btn-interop",
        "description": "Unified Native Web (Shadow DOM + Light DOM slots, imperative mountWeb) and Birch <-> CMP showcase on Kotlin/Wasm.",
    },
    {
        "id": "interop-js",
        "group": "showcase",
        "title": "Interop Showcase (Native + CMP · JS)",
        "badge": "Native + CMP · JS",
        "badge_class": "badge-interop",
        "btn_label": "Launch Interop JS",
        "btn_class": "btn btn-interop",
        "description": "Unified Native Web (<birch-user-area> Shadow DOM Web Component + imperative mountWeb) and Birch <-> CMP showcase on Kotlin/JS.",
    },
    {
        "id": "views-wasm",
        "group": "showcase",
        "title": "Birch Views Showcase (WasmJS)",
        "badge": "Pure Birch · Wasm",
        "badge_class": "badge-wasm",
        "btn_label": "Launch Views Wasm",
        "btn_class": "btn",
        "description": "Pure-Birch LazyColumn, LazyRow, Grid, Paint, and Theme showcase on Kotlin/Wasm.",
    },
    {
        "id": "views-js",
        "group": "showcase",
        "title": "Birch Views Showcase (JS)",
        "badge": "Pure Birch · JS",
        "badge_class": "badge-birch",
        "btn_label": "Launch Views JS",
        "btn_class": "btn",
        "description": "Pure-Birch LazyColumn, LazyRow, Grid, Paint, and Theme showcase on Kotlin/JS.",
    },
]

SCREENSHOT_SPECS = [
    {
        "targetId": "birch-gtk",
        "filename": "birch-gtk.png",
        "title": "Birch Core (GTK4)",
        "badge": "GTK4 Desktop",
        "badge_class": "badge-wasm",
        "module": ":samples:birch:gtk",
        "description": "Linux x64 GTK4 core 4-screen sample rendered via BirchGtk and FlexLiteLayoutEngine.",
    },
    {
        "targetId": "views-gtk",
        "filename": "views-gtk.png",
        "title": "Views Showcase (GTK4)",
        "badge": "GTK4 · Pure Birch",
        "badge_class": "badge-wasm",
        "module": ":samples:showcase:views:gtk",
        "description": "Pure-Birch Lazy, Grid, and Custom Paint views showcase built for Linux x64 GTK4.",
    },
    {
        "targetId": "interop-jvm",
        "filename": "interop-jvm.png",
        "title": "Interop Showcase (JVM: Native Screen + CMP)",
        "badge": "Desktop JVM · Native + CMP",
        "badge_class": "badge-interop",
        "module": ":samples:showcase:interop:app",
        "description": "Desktop JVM Compose Multiplatform host embedding BirchScreenView and bidirectional Birch <-> CMP demos.",
    },
    {
        "targetId": "interop-gtk",
        "filename": "interop-gtk.png",
        "title": "Interop Showcase C Host (GTK4)",
        "badge": "C11 GTK4 -> Birch -> GTK4",
        "badge_class": "badge-interop",
        "module": "samples/showcase/interop/gtk/c_host",
        "description": "Native C11 GTK4 host with statically linked libbirch_interop_gtk.a and a native C GTK4 slot.",
    },
]

OS_LABELS = {
    "linux": "Linux x64 (ELF executable)",
    "macos": "macOS arm64 (.dmg)",
    "windows": "Windows x64 (.exe)",
}

PORTAL_CSS = """    :root {
      --bg: #0f1115;
      --card-bg: #181b21;
      --card-border: #262a33;
      --accent: #10b981;
      --text-main: #f3f4f6;
      --text-muted: #9ca3af;
    }
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      background: var(--bg);
      color: var(--text-main);
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      line-height: 1.5;
      padding: 20px 16px;
      max-width: 860px;
      margin: 0 auto;
    }
    header { margin-bottom: 24px; text-align: center; }
    h1 { font-size: 1.65rem; font-weight: 700; margin-bottom: 8px; overflow-wrap: anywhere; }
    .subtitle { color: var(--text-muted); font-size: 0.95rem; margin-bottom: 10px; overflow-wrap: anywhere; }
    .meta-pills {
      display: flex; flex-wrap: wrap; justify-content: center; gap: 8px;
      margin-top: 8px; font-size: 0.8rem;
    }
    .pill {
      display: inline-flex; align-items: center; gap: 6px;
      background: rgba(255, 255, 255, 0.06); border: 1px solid var(--card-border);
      padding: 3px 10px; border-radius: 9999px; color: #cbd5e1; text-decoration: none;
    }
    .pill code { background: none; padding: 0; color: #f3f4f6; }
    .pill-warn { background: rgba(245, 158, 11, 0.14); border-color: rgba(245, 158, 11, 0.35); color: #fbbf24; }
    .pill-fail { background: rgba(239, 68, 68, 0.15); border-color: rgba(239, 68, 68, 0.4); color: #fca5a5; }
    .nav-bar { display: flex; justify-content: space-between; align-items: center; gap: 12px; margin-bottom: 14px; flex-wrap: wrap; }
    .back-link { color: #60a5fa; text-decoration: none; font-size: 0.88rem; font-weight: 500; }
    .back-link:hover { text-decoration: underline; }
    .banner {
      background: rgba(239, 68, 68, 0.12); border: 1px solid rgba(239, 68, 68, 0.35);
      border-radius: 10px; padding: 12px 16px; margin-bottom: 18px; font-size: 0.88rem; color: #fecaca;
    }
    .banner a { color: #93c5fd; }
    .note-box {
      background: rgba(59, 130, 246, 0.08); border: 1px solid rgba(59, 130, 246, 0.25);
      border-radius: 10px; padding: 10px 14px; margin-bottom: 12px; font-size: 0.84rem; color: #cbd5e1;
    }
    .note-box code { background: rgba(255, 255, 255, 0.08); padding: 1px 5px; border-radius: 4px; }
    .badge {
      display: inline-block; font-size: 0.72rem; font-weight: 600;
      padding: 2px 8px; border-radius: 9999px; text-transform: uppercase;
    }
    .badge-birch { background: rgba(59, 130, 246, 0.15); color: #60a5fa; border: 1px solid rgba(59, 130, 246, 0.3); }
    .badge-native { background: rgba(139, 92, 246, 0.15); color: #a78bfa; border: 1px solid rgba(139, 92, 246, 0.3); }
    .badge-wasm { background: rgba(16, 185, 129, 0.15); color: #34d399; border: 1px solid rgba(16, 185, 129, 0.3); }
    .badge-interop { background: rgba(245, 158, 11, 0.15); color: #fbbf24; border: 1px solid rgba(245, 158, 11, 0.3); }
    .badge-fail { background: rgba(239, 68, 68, 0.18); color: #fca5a5; border: 1px solid rgba(239, 68, 68, 0.4); }
    .badge-skip { background: rgba(156, 163, 175, 0.16); color: #d1d5db; border: 1px solid rgba(156, 163, 175, 0.32); }
    .section-title {
      font-size: 0.8rem; font-weight: 600; margin: 24px 0 12px;
      color: var(--text-muted); text-transform: uppercase; letter-spacing: 0.05em;
    }
    .grid { display: flex; flex-direction: column; gap: 12px; }
    .card {
      background: var(--card-bg); border: 1px solid var(--card-border);
      border-radius: 12px; padding: 16px; display: flex; flex-direction: column; gap: 8px;
    }
    .card-header { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 8px; }
    .card-title { font-size: 1.08rem; font-weight: 600; overflow-wrap: anywhere; }
    .card-desc { font-size: 0.88rem; color: var(--text-muted); overflow-wrap: anywhere; }
    .card-meta { font-size: 0.8rem; color: #cbd5e1; }
    .card-meta code { background: rgba(255, 255, 255, 0.08); padding: 1px 5px; border-radius: 4px; }
    .btn {
      display: inline-flex; align-items: center; justify-content: center; gap: 8px;
      background: var(--accent); color: #000; font-weight: 600; font-size: 0.92rem;
      padding: 10px 16px; border-radius: 8px; text-decoration: none; cursor: pointer;
      margin-top: 4px; align-self: flex-start;
    }
    .btn-secondary { background: #2a2f3b; color: var(--text-main); }
    .btn-download { background: #2563eb; color: #fff; }
    .btn-interop { background: #f59e0b; color: #000; }
    .desktop-rows { display: flex; flex-direction: column; gap: 8px; margin-top: 4px; }
    .desktop-row {
      display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 8px;
      padding: 8px 10px; border-radius: 8px; background: rgba(255, 255, 255, 0.03); border: 1px solid var(--card-border);
    }
    .desktop-row-info { display: flex; flex-direction: column; gap: 2px; font-size: 0.82rem; }
    .desktop-row-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
    .desktop-row .btn { margin-top: 0; padding: 6px 12px; font-size: 0.84rem; }
    .screenshot-frame { display: block; margin-top: 6px; }
    .screenshot-frame img {
      width: 100%; max-width: 520px; height: auto; display: block;
      border-radius: 8px; border: 1px solid var(--card-border); background: #0b0d11;
    }
    .empty-state {
      background: var(--card-bg); border: 1px dashed var(--card-border);
      border-radius: 12px; padding: 24px; text-align: center; color: var(--text-muted);
    }
    footer { margin-top: 32px; text-align: center; font-size: 0.8rem; color: #6b7280; }
    footer a { color: #60a5fa; text-decoration: none; }
    footer a:hover { text-decoration: underline; }"""


def format_size(size_bytes: int | None) -> str:
    if not size_bytes or size_bytes <= 0:
        return "0 B"
    if size_bytes >= 1024 * 1024:
        return f"{size_bytes / (1024 * 1024):.2f} MiB"
    if size_bytes >= 1024:
        return f"{size_bytes / 1024:.1f} KiB"
    return f"{size_bytes} B"


def atomic_write_text(dest_path: Path, content: str) -> None:
    dest_path.parent.mkdir(parents=True, exist_ok=True)
    tmp_path = dest_path.parent / f".{dest_path.name}.{os.getpid()}.tmp"
    tmp_path.write_text(content, encoding="utf-8")
    os.replace(tmp_path, dest_path)


def run_gh(args: list[str], *, input_data: str | None = None, check: bool = True) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        ["gh", *args],
        input=input_data,
        capture_output=True,
        text=True,
        check=check,
    )


def gh_api_json(endpoint: str, *, method: str = "GET", payload: dict[str, Any] | None = None, check: bool = True) -> tuple[int, Any]:
    cmd = ["api", "--method", method, endpoint]
    input_str = None
    if payload is not None:
        cmd.extend(["--input", "-"])
        input_str = json.dumps(payload)
    res = run_gh(cmd, input_data=input_str, check=False)
    parsed: Any = None
    if res.stdout.strip():
        try:
            parsed = json.loads(res.stdout)
        except json.JSONDecodeError:
            parsed = res.stdout.strip()
    if check and res.returncode != 0:
        raise RuntimeError(f"gh api {method} {endpoint} failed ({res.returncode}): {res.stderr.strip() or res.stdout.strip()}")
    return res.returncode, parsed


def load_json_if_exists(path: Path) -> dict[str, Any] | None:
    if not path.is_file():
        return None
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        return None


def release_download_url(repo: str, tag: str, filename: str) -> str:
    return f"https://github.com/{repo}/releases/download/{tag}/{filename}"


def release_page_url(repo: str, tag: str) -> str:
    return f"https://github.com/{repo}/releases/tag/{tag}"


def ensure_pr_release_and_upload(
    *,
    repo: str,
    pr_number: int,
    head_sha: str,
    pr_url: str,
    files_to_upload: list[Path],
) -> str:
    tag = f"pr-preview-{pr_number}"
    rel_url = release_page_url(repo, tag)
    if not files_to_upload:
        return rel_url

    rel_name = f"PR #{pr_number} Samples"
    rel_body = (
        f"Automated portable sample builds and Android APKs for PR #{pr_number}"
        + (f" ({pr_url})" if pr_url else "")
        + ".\n\nAutomatically updated on PR pushes and removed when the PR is closed or merged."
    )

    rc, existing = gh_api_json(f"repos/{repo}/releases/tags/{tag}", check=False)
    if rc == 0 and isinstance(existing, dict) and existing.get("id"):
        if head_sha:
            gh_api_json(
                f"repos/{repo}/git/refs/tags/{tag}",
                method="PATCH",
                payload={"sha": head_sha, "force": True},
                check=False,
            )
        gh_api_json(
            f"repos/{repo}/releases/{existing['id']}",
            method="PATCH",
            payload={
                "name": rel_name,
                "body": rel_body,
                "prerelease": True,
                "make_latest": "false",
            },
            check=True,
        )
    else:
        payload: dict[str, Any] = {
            "tag_name": tag,
            "name": rel_name,
            "body": rel_body,
            "draft": False,
            "prerelease": True,
            "make_latest": "false",
        }
        if head_sha:
            payload["target_commitish"] = head_sha
        gh_api_json(f"repos/{repo}/releases", method="POST", payload=payload, check=True)

    run_gh(
        ["release", "upload", tag, "--clobber", "--repo", repo, *[str(p) for p in files_to_upload]],
        check=True,
    )
    return rel_url


def merge_binary_item(
    *,
    spec_id: str,
    filename: str,
    new_item: dict[str, Any] | None,
    prev_item: dict[str, Any] | None,
    skip_flag: str | None,
    job_failed: bool,
    failed_run_url: str | None,
    repo: str,
    release_tag: str,
    extra: dict[str, Any] | None = None,
) -> dict[str, Any]:
    base: dict[str, Any] = dict(extra or {})
    base["filename"] = filename

    if new_item is not None:
        commit_short = new_item.get("commitShort") or (new_item.get("commit") or "")[:7]
        size_bytes = int(new_item.get("sizeBytes") or 0)
        return {
            **base,
            "status": "available",
            "exists": True,
            "carriedForward": False,
            "skipFlag": None,
            "lastRunFailed": False,
            "failedRunUrl": None,
            "downloadUrl": release_download_url(repo, release_tag, filename),
            "sizeBytes": size_bytes,
            "sizeMiB": round(size_bytes / (1024 * 1024), 2),
            "sha256": new_item.get("sha256"),
            "commit": commit_short,
            "commitFull": new_item.get("commit") or commit_short,
            "builtAt": new_item.get("builtAt"),
            "builtAtEpoch": int(new_item.get("builtAtEpoch") or 0),
        }

    if prev_item and prev_item.get("exists"):
        return {
            **base,
            **{k: v for k, v in prev_item.items() if k not in base},
            "status": "available",
            "exists": True,
            "carriedForward": True,
            "skipFlag": skip_flag,
            "lastRunFailed": bool(job_failed),
            "failedRunUrl": failed_run_url if job_failed else None,
            "downloadUrl": prev_item.get("downloadUrl") or release_download_url(repo, release_tag, filename),
        }

    if skip_flag:
        return {
            **base,
            "status": "skipped",
            "exists": False,
            "carriedForward": False,
            "skipFlag": skip_flag,
            "lastRunFailed": False,
            "failedRunUrl": None,
            "downloadUrl": None,
            "sizeBytes": 0,
            "sizeMiB": 0.0,
            "commit": None,
            "builtAt": None,
            "builtAtEpoch": 0,
        }

    return {
        **base,
        "status": "failed" if job_failed else "missing",
        "exists": False,
        "carriedForward": False,
        "skipFlag": None,
        "lastRunFailed": bool(job_failed),
        "failedRunUrl": failed_run_url if job_failed else None,
        "downloadUrl": None,
        "sizeBytes": 0,
        "sizeMiB": 0.0,
        "commit": None,
        "builtAt": None,
        "builtAtEpoch": 0,
    }


def merge_web_item(
    *,
    spec: dict[str, Any],
    new_item: dict[str, Any] | None,
    src_bundle_dir: Path | None,
    pr_dir: Path,
    prev_item: dict[str, Any] | None,
    skip_flag: str | None,
    job_failed: bool,
    failed_run_url: str | None,
) -> dict[str, Any]:
    web_id = spec["id"]
    dest_bundle = pr_dir / web_id

    if new_item is not None and src_bundle_dir is not None and (src_bundle_dir / "index.html").is_file():
        tmp_dir = pr_dir / f".tmp-{web_id}-{os.getpid()}"
        if tmp_dir.exists():
            shutil.rmtree(tmp_dir)
        shutil.copytree(src_bundle_dir, tmp_dir)
        if dest_bundle.exists():
            backup = pr_dir / f".old-{web_id}-{os.getpid()}"
            if backup.exists():
                shutil.rmtree(backup)
            os.replace(dest_bundle, backup)
            os.replace(tmp_dir, dest_bundle)
            shutil.rmtree(backup, ignore_errors=True)
        else:
            os.replace(tmp_dir, dest_bundle)

        size_bytes = int(new_item.get("sizeBytes") or 0)
        commit_short = new_item.get("commitShort") or (new_item.get("commit") or "")[:7]
        return {
            "status": "available",
            "exists": True,
            "carriedForward": False,
            "skipFlag": None,
            "lastRunFailed": False,
            "failedRunUrl": None,
            "group": spec["group"],
            "route": f"{web_id}/",
            "sizeBytes": size_bytes,
            "sizeKiB": round(size_bytes / 1024, 1),
            "sizeMiB": round(size_bytes / (1024 * 1024), 2),
            "commit": commit_short,
            "builtAt": new_item.get("builtAt"),
            "builtAtEpoch": int(new_item.get("builtAtEpoch") or 0),
        }

    bundle_on_disk = (dest_bundle / "index.html").is_file()
    if prev_item and prev_item.get("exists") and bundle_on_disk:
        return {
            **prev_item,
            "status": "available",
            "exists": True,
            "carriedForward": True,
            "skipFlag": skip_flag,
            "lastRunFailed": bool(job_failed),
            "failedRunUrl": failed_run_url if job_failed else None,
        }

    if dest_bundle.exists() and not skip_flag and not job_failed:
        shutil.rmtree(dest_bundle, ignore_errors=True)

    return {
        "status": "skipped" if skip_flag else ("failed" if job_failed else "missing"),
        "exists": False,
        "carriedForward": False,
        "skipFlag": skip_flag,
        "lastRunFailed": bool(job_failed),
        "failedRunUrl": failed_run_url if job_failed else None,
        "group": spec["group"],
        "route": f"{web_id}/",
        "sizeBytes": 0,
        "sizeKiB": 0.0,
        "sizeMiB": 0.0,
        "commit": None,
        "builtAt": None,
        "builtAtEpoch": 0,
    }


def merge_screenshot_item(
    *,
    spec: dict[str, Any],
    new_item: dict[str, Any] | None,
    src_shot_path: Path | None,
    pr_dir: Path,
    prev_item: dict[str, Any] | None,
    skip_flag: str | None,
    linux_failed: bool,
    failed_run_url: str | None,
) -> dict[str, Any]:
    filename = spec["filename"]
    shots_dir = pr_dir / "screenshots"
    dest_shot = shots_dir / filename

    if new_item is not None and src_shot_path is not None and src_shot_path.is_file():
        shots_dir.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src_shot_path, dest_shot)
        size_bytes = int(new_item.get("sizeBytes") or dest_shot.stat().st_size)
        commit_short = new_item.get("commitShort") or (new_item.get("commit") or "")[:7]
        return {
            "status": "available",
            "exists": True,
            "carriedForward": False,
            "skipFlag": None,
            "lastRunFailed": False,
            "failedRunUrl": None,
            "route": f"screenshots/{filename}",
            "filename": filename,
            "sizeBytes": size_bytes,
            "sizeKiB": round(size_bytes / 1024, 1),
            "width": new_item.get("width"),
            "height": new_item.get("height"),
            "module": spec["module"],
            "commit": commit_short,
            "builtAt": new_item.get("builtAt"),
            "builtAtEpoch": int(new_item.get("builtAtEpoch") or 0),
        }

    if prev_item and prev_item.get("exists") and dest_shot.is_file() and (skip_flag or linux_failed):
        return {
            **prev_item,
            "status": "available",
            "exists": True,
            "carriedForward": True,
            "skipFlag": skip_flag,
            "lastRunFailed": bool(linux_failed),
            "failedRunUrl": failed_run_url if linux_failed else None,
        }

    if dest_shot.exists() and not skip_flag and not linux_failed:
        dest_shot.unlink(missing_ok=True)

    return {
        "status": "skipped" if skip_flag else ("failed" if linux_failed else "missing"),
        "exists": False,
        "carriedForward": False,
        "skipFlag": skip_flag,
        "lastRunFailed": bool(linux_failed),
        "failedRunUrl": failed_run_url if linux_failed else None,
        "route": f"screenshots/{filename}",
        "filename": filename,
        "sizeBytes": 0,
        "sizeKiB": 0.0,
        "width": None,
        "height": None,
        "module": spec["module"],
        "commit": None,
        "builtAt": None,
        "builtAtEpoch": 0,
    }


def status_badges_html(item: dict[str, Any]) -> str:
    badges: list[str] = []
    if item.get("lastRunFailed"):
        run_url = item.get("failedRunUrl")
        label = "Latest build failed" if item.get("exists") else "Build failed"
        if run_url:
            badges.append(
                f'<a href="{html.escape(run_url, quote=True)}" target="_blank" class="badge badge-fail">{label}</a>'
            )
        else:
            badges.append(f'<span class="badge badge-fail">{label}</span>')
    if item.get("carriedForward") and item.get("exists"):
        csha = item.get("commit") or "prev"
        reason = f" · {item['skipFlag']}" if item.get("skipFlag") else ""
        badges.append(f'<span class="badge badge-skip">Carried from {html.escape(csha)}{html.escape(reason)}</span>')
    elif item.get("skipFlag") and not item.get("exists"):
        badges.append(f'<span class="badge badge-skip">Skipped ({html.escape(item["skipFlag"])})</span>')
    return " ".join(badges)


def render_pr_portal_html(manifest: dict[str, Any]) -> str:
    pr_num = manifest["prNumber"]
    pr_url = manifest.get("prUrl") or ""
    release_url = manifest.get("releaseUrl") or ""
    flags = manifest.get("activeFlags") or []
    job_status = manifest.get("jobStatus") or {}

    failed_jobs = [
        (job_name, info)
        for job_name, info in job_status.items()
        if isinstance(info, dict) and info.get("status") == "failed"
    ]

    banner_html = ""
    if failed_jobs:
        parts = []
        for jname, info in failed_jobs:
            rurl = info.get("runUrl")
            if rurl:
                parts.append(f'<a href="{html.escape(rurl, quote=True)}" target="_blank">{html.escape(jname)}</a>')
            else:
                parts.append(f"<code>{html.escape(jname)}</code>")
        banner_html = (
            '<div class="banner"><strong>Partial build failure:</strong> '
            f"Some platform jobs failed ({', '.join(parts)}). Previously built artifacts (if any) were preserved below.</div>"
        )

    flags_pill = (
        f'<span class="pill pill-warn">Flags: <code>{html.escape(" ".join(flags))}</code></span>'
        if flags
        else '<span class="pill">Flags: none</span>'
    )
    pr_link_pill = (
        f'<a href="{html.escape(pr_url, quote=True)}" target="_blank" class="pill">PR #{pr_num}</a>'
        if pr_url
        else f'<span class="pill">PR #{pr_num}</span>'
    )
    release_pill = (
        f'<a href="{html.escape(release_url, quote=True)}" target="_blank" class="pill">Release: <code>{html.escape(manifest["releaseTag"])}</code></a>'
        if release_url
        else f'<span class="pill">Release: <code>{html.escape(manifest["releaseTag"])}</code></span>'
    )

    # Android cards
    apk_cards: list[str] = []
    for spec in APK_SPECS:
        fname = spec["filename"]
        item = manifest["apks"][fname]
        extra_badges = status_badges_html(item)
        if item.get("exists") and item.get("downloadUrl"):
            meta_line = (
                f"Package: <code>{html.escape(spec['package_id'])}</code> &bull; "
                f"{format_size(item.get('sizeBytes'))} &bull; "
                f"Commit <code>{html.escape(item.get('commit') or manifest['commit'])}</code> &bull; "
                f"{html.escape(item.get('builtAt') or '')}"
            )
            action_html = (
                f'<a href="{html.escape(item["downloadUrl"], quote=True)}" class="btn btn-download">'
                f"Download {html.escape(fname)}</a>"
            )
        else:
            meta_line = f"Package: <code>{html.escape(spec['package_id'])}</code> &bull; Not available"
            action_html = '<span class="btn btn-secondary">Unavailable</span>'

        apk_cards.append(
            f"""    <div class="card">
      <div class="card-header">
        <span class="card-title">{html.escape(spec['title'])}</span>
        <div><span class="badge {spec['badge_class']}">{html.escape(spec['badge'])}</span> {extra_badges}</div>
      </div>
      <p class="card-desc">{html.escape(spec['description'])}</p>
      <p class="card-meta">{meta_line}</p>
      {action_html}
    </div>"""
        )

    # Desktop cards (grouped by sample app with Linux, macOS, Windows rows)
    desktop_cards: list[str] = []
    for spec in DESKTOP_SPECS:
        tid = spec["id"]
        rows_html: list[str] = []
        for os_name in ("linux", "macos", "windows"):
            item = manifest["desktop"][os_name][tid]
            os_label = OS_LABELS[os_name]
            extra_badges = status_badges_html(item)
            if item.get("exists") and item.get("downloadUrl"):
                info_meta = (
                    f"{format_size(item.get('sizeBytes'))} &bull; "
                    f"Commit <code>{html.escape(item.get('commit') or manifest['commit'])}</code>"
                )
                btn_html = (
                    f'<a href="{html.escape(item["downloadUrl"], quote=True)}" class="btn btn-download">'
                    f"Download {html.escape(item['filename'])}</a>"
                )
            else:
                info_meta = "Not available"
                btn_html = '<span class="btn btn-secondary">Unavailable</span>'
            rows_html.append(
                f"""        <div class="desktop-row">
          <div class="desktop-row-info">
            <strong>{html.escape(os_label)}</strong>
            <span>{info_meta}</span>
          </div>
          <div class="desktop-row-actions">
            {extra_badges}
            {btn_html}
          </div>
        </div>"""
            )
        desktop_cards.append(
            f"""    <div class="card">
      <div class="card-header">
        <span class="card-title">{html.escape(spec['title'])}</span>
        <span class="badge {spec['badge_class']}">{html.escape(spec['badge'])}</span>
      </div>
      <p class="card-desc">{html.escape(spec['description'])}</p>
      <div class="desktop-rows">
{chr(10).join(rows_html)}
      </div>
    </div>"""
        )

    def build_web_cards(group_name: str) -> str:
        cards: list[str] = []
        for spec in WEB_APP_SPECS:
            if spec["group"] != group_name:
                continue
            item = manifest["webApps"][spec["id"]]
            extra_badges = status_badges_html(item)
            if item.get("exists"):
                meta_line = (
                    f"Bundle {format_size(item.get('sizeBytes'))} &bull; "
                    f"Commit <code>{html.escape(item.get('commit') or manifest['commit'])}</code> &bull; "
                    f"{html.escape(item.get('builtAt') or '')}"
                )
                action_html = (
                    f'<a href="{html.escape(item["route"], quote=True)}" '
                    f'class="{html.escape(spec["btn_class"], quote=True)}">'
                    f"{html.escape(spec['btn_label'])}</a>"
                )
            else:
                meta_line = "Web bundle not available"
                action_html = '<span class="btn btn-secondary">Unavailable</span>'
            cards.append(
                f"""    <div class="card">
      <div class="card-header">
        <span class="card-title">{html.escape(spec['title'])}</span>
        <div><span class="badge {spec['badge_class']}">{html.escape(spec['badge'])}</span> {extra_badges}</div>
      </div>
      <p class="card-desc">{html.escape(spec['description'])}</p>
      <p class="card-meta">{meta_line}</p>
      {action_html}
    </div>"""
            )
        return "\n\n".join(cards)

    # Screenshots
    shot_cards: list[str] = []
    for spec in SCREENSHOT_SPECS:
        fname = spec["filename"]
        item = manifest["screenshots"][fname]
        if not item.get("exists") and item.get("status") == "missing":
            continue
        extra_badges = status_badges_html(item)
        if item.get("exists"):
            dims = f"{item['width']}x{item['height']} &bull; " if item.get("width") and item.get("height") else ""
            meta_line = (
                f"Module: <code>{html.escape(spec['module'])}</code> &bull; "
                f"{dims}{format_size(item.get('sizeBytes'))} &bull; "
                f"Commit <code>{html.escape(item.get('commit') or manifest['commit'])}</code>"
            )
            img_url = f"screenshots/{html.escape(fname, quote=True)}?v={html.escape(item.get('commit') or str(item.get('builtAtEpoch') or 0), quote=True)}"
            preview_html = (
                f'<a href="{img_url}" target="_blank" class="screenshot-frame">'
                f'<img src="{img_url}" alt="{html.escape(spec["title"], quote=True)}" loading="lazy">'
                f"</a>"
            )
        else:
            meta_line = f"Module: <code>{html.escape(spec['module'])}</code> &bull; Screenshot not captured"
            preview_html = '<span class="btn btn-secondary">Not captured</span>'
        shot_cards.append(
            f"""    <div class="card">
      <div class="card-header">
        <span class="card-title">{html.escape(spec['title'])}</span>
        <div><span class="badge {spec['badge_class']}">{html.escape(spec['badge'])}</span> {extra_badges}</div>
      </div>
      <p class="card-desc">{html.escape(spec['description'])}</p>
      <p class="card-meta">{meta_line}</p>
      {preview_html}
    </div>"""
        )

    shots_section = ""
    if shot_cards:
        shots_section = f"""
  <div class="section-title">Desktop Sample Screenshots (Linux x64 Xvfb)</div>
  <div class="grid">
{chr(10).join(shot_cards)}
  </div>"""

    return f"""<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
  <title>PR #{pr_num}: {html.escape(manifest['title'])} &mdash; Birch PR Preview</title>
  <style>
{PORTAL_CSS}
  </style>
</head>
<body>
  <nav class="nav-bar">
    <a href="../" class="back-link">&larr; All PR Previews</a>
    <a href="../../" class="back-link">Birch Docs &rarr;</a>
  </nav>

  <header>
    <h1>PR #{pr_num}: {html.escape(manifest['title'])}</h1>
    <p class="subtitle">GitHub Pages Web Samples, Android APKs &amp; Portable Desktop Downloads</p>
    <div class="meta-pills">
      {pr_link_pill}
      <span class="pill">Branch: <code>{html.escape(manifest['branch'])}</code></span>
      <span class="pill">Commit: <code>{html.escape(manifest['commit'])}</code></span>
      <span class="pill">Updated: {html.escape(manifest['builtAt'])}</span>
      {flags_pill}
      {release_pill}
    </div>
  </header>

  {banner_html}

  <div class="section-title">Core Parity Web Samples (Live in Browser)</div>
  <div class="grid">
{build_web_cards("core")}
  </div>

  <div class="section-title">Feature Showcase Web Apps (Interop &amp; Views)</div>
  <div class="grid">
{build_web_cards("showcase")}
  </div>

  <div class="section-title">Android APK Downloads (Direct Install)</div>
  <div class="grid">
{chr(10).join(apk_cards)}
  </div>

  <div class="section-title">Self-Contained Desktop Downloads (Linux · macOS · Windows)</div>
  <div class="note-box">
    <strong>Desktop notes:</strong> Linux binaries are single self-extracting executables (run <code>chmod +x</code> then execute; cached once under <code>~/.cache/birch-samples/</code>).
    Windows builds are single self-extracting <code>.exe</code> binaries (cached under <code>%LOCALAPPDATA%\\BirchSamples\\</code>).
    macOS <code>.dmg</code> images hold ad-hoc signed <code>.app</code> bundles (drag to Applications; if Gatekeeper warns, Right-click &rarr; <em>Open</em> or run <code>xattr -cr /Applications/&lt;App&gt;.app</code>).
  </div>
  <div class="grid">
{chr(10).join(desktop_cards)}
  </div>
{shots_section}

  <footer>
    Birch Framework &bull; GitHub Pages PR Preview &bull;
    <a href="manifest.json">manifest.json</a>
  </footer>
</body>
</html>
"""


def scan_active_previews(previews_root: Path) -> list[dict[str, Any]]:
    previews: list[dict[str, Any]] = []
    if not previews_root.is_dir():
        return previews
    for entry in previews_root.iterdir():
        if not entry.is_dir() or not re.fullmatch(r"pr-\d+", entry.name):
            continue
        data = load_json_if_exists(entry / "manifest.json")
        if not data:
            continue
        previews.append(
            {
                "prNumber": int(data.get("prNumber") or entry.name.split("-", 1)[1]),
                "slug": entry.name,
                "title": data.get("title") or entry.name,
                "branch": data.get("branch") or "",
                "commit": data.get("commit") or "",
                "builtAt": data.get("builtAt") or "",
                "builtAtEpoch": int(data.get("builtAtEpoch") or 0),
                "activeFlags": data.get("activeFlags") or [],
                "counts": data.get("counts") or {},
                "route": f"{entry.name}/",
                "releaseUrl": data.get("releaseUrl") or "",
            }
        )
    previews.sort(key=lambda item: (item["builtAtEpoch"], item["prNumber"]), reverse=True)
    return previews


def regenerate_previews_index(previews_root: Path) -> list[dict[str, Any]]:
    previews_root.mkdir(parents=True, exist_ok=True)
    previews = scan_active_previews(previews_root)
    now_str = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%d %H:%M:%S UTC")

    root_manifest = {
        "status": "ok",
        "generatedAt": now_str,
        "count": len(previews),
        "previews": previews,
    }
    atomic_write_text(previews_root / "manifest.json", json.dumps(root_manifest, indent=2) + "\n")

    if previews:
        cards: list[str] = []
        for item in previews:
            counts = item["counts"]
            flags_str = (
                f" &bull; Flags: <code>{html.escape(' '.join(item['activeFlags']))}</code>"
                if item.get("activeFlags")
                else ""
            )
            cards.append(
                f"""    <div class="card">
      <div class="card-header">
        <span class="card-title">PR #{item['prNumber']}: {html.escape(item['title'])}</span>
        <span class="badge badge-birch">{html.escape(item['branch'] or item['slug'])}</span>
      </div>
      <p class="card-meta">
        Commit: <code>{html.escape(item['commit'])}</code> &bull;
        Updated {html.escape(item['builtAt'])}{flags_str}
      </p>
      <p class="card-meta">
        {int(counts.get('webApps', 0))} Web Apps &bull;
        {int(counts.get('apks', 0))} APKs &bull;
        {int(counts.get('desktop', 0))} Desktop Archives &bull;
        {int(counts.get('screenshots', 0))} Screenshots
      </p>
      <a href="{html.escape(item['route'], quote=True)}" class="btn">Open Preview</a>
    </div>"""
            )
        content_html = f'<div class="grid">\n{chr(10).join(cards)}\n  </div>'
    else:
        content_html = '<div class="empty-state">No open PR previews published right now.</div>'

    root_html = f"""<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
  <title>Birch PR Sample Previews</title>
  <style>
{PORTAL_CSS}
  </style>
</head>
<body>
  <nav class="nav-bar">
    <a href="../" class="back-link">&larr; Back to Birch Docs</a>
  </nav>

  <header>
    <h1>Birch PR Sample Previews</h1>
    <p class="subtitle">Live Web bundles, Android APKs &amp; portable Linux/macOS/Windows desktop builds for open PRs</p>
    <div class="meta-pills">
      <span class="pill">{len(previews)} Active PR(s)</span>
      <span class="pill">Updated: {html.escape(now_str)}</span>
    </div>
  </header>

  <div class="section-title">Active Pull Request Previews</div>
  {content_html}

  <footer>
    Birch Framework &bull; GitHub Pages PR Hosting &bull;
    <a href="manifest.json">manifest.json</a>
  </footer>
</body>
</html>
"""
    atomic_write_text(previews_root / "index.html", root_html)
    return previews


def render_sticky_comment(manifest: dict[str, Any], pages_base_url: str) -> str:
    pr_num = manifest["prNumber"]
    slug = manifest["slug"]
    base = pages_base_url.rstrip("/")
    portal_url = f"{base}/previews/{slug}/"
    index_url = f"{base}/previews/"
    release_url = manifest.get("releaseUrl") or ""
    flags = manifest.get("activeFlags") or []
    job_status = manifest.get("jobStatus") or {}

    lines: list[str] = [
        STICKY_MARKER,
        f"## Birch PR #{pr_num} Sample Previews",
        "",
        f"**Preview Portal:** [{portal_url}]({portal_url}) &bull; "
        f"**All Previews:** [{index_url}]({index_url})"
        + (f" &bull; **Release Assets:** [{manifest['releaseTag']}]({release_url})" if release_url else ""),
        f"**Commit:** `{manifest['commit']}` &bull; **Skip Flags:** "
        + ("`" + " ".join(flags) + "`" if flags else "none"),
    ]

    failed_jobs = [
        (name, info)
        for name, info in job_status.items()
        if isinstance(info, dict) and info.get("status") == "failed"
    ]
    if failed_jobs:
        fail_links = [
            f"[{name}]({info['runUrl']})" if info.get("runUrl") else f"`{name}`"
            for name, info in failed_jobs
        ]
        lines.extend(
            [
                "",
                f"> **Warning — Partial build failure:** {', '.join(fail_links)} failed on `{manifest['commit']}`. "
                "Succeeded platforms were updated; previously published builds (if any) were preserved.",
            ]
        )

    def item_note(item: dict[str, Any]) -> str:
        notes: list[str] = []
        if item.get("carriedForward") and item.get("exists"):
            csha = item.get("commit") or "prev"
            notes.append(f"carried from `{csha}`")
        elif item.get("skipFlag") and not item.get("exists"):
            notes.append(f"skipped `{item['skipFlag']}`")
        if item.get("lastRunFailed"):
            notes.append("latest failed")
        return f" ({', '.join(notes)})" if notes else ""

    # Web table
    lines.extend(["", "### Live Web Samples", "", "| Sample | Link | Size | Status |", "|---|---|---|---|"])
    for spec in WEB_APP_SPECS:
        item = manifest["webApps"][spec["id"]]
        if item.get("exists"):
            link = f"[Launch]({portal_url}{item['route']})"
            size_str = format_size(item.get("sizeBytes"))
            status_str = f"`{item.get('commit')}`{item_note(item)}"
        else:
            link = "—"
            size_str = "—"
            status_str = item["status"] + item_note(item)
        lines.append(f"| {spec['title']} | {link} | {size_str} | {status_str} |")

    # Android table
    lines.extend(["", "### Android APKs", "", "| App | Download | Size | Status |", "|---|---|---|---|"])
    for spec in APK_SPECS:
        item = manifest["apks"][spec["filename"]]
        if item.get("exists") and item.get("downloadUrl"):
            dl = f"[{spec['filename']}]({item['downloadUrl']})"
            size_str = format_size(item.get("sizeBytes"))
            status_str = f"`{item.get('commit')}`{item_note(item)}"
        else:
            dl = "—"
            size_str = "—"
            status_str = item["status"] + item_note(item)
        lines.append(f"| {spec['title']} | {dl} | {size_str} | {status_str} |")

    # Desktop table
    lines.extend(
        [
            "",
            "### Self-Contained Desktop Builds",
            "",
            "| Sample | Linux x64 | macOS arm64 | Windows x64 |",
            "|---|---|---|---|",
        ]
    )
    for spec in DESKTOP_SPECS:
        tid = spec["id"]
        cols: list[str] = []
        for os_name in ("linux", "macos", "windows"):
            item = manifest["desktop"][os_name][tid]
            if item.get("exists") and item.get("downloadUrl"):
                label = {"linux": "`ELF`", "macos": "`.dmg`", "windows": "`.exe`"}[os_name]
                cols.append(f"[{label}]({item['downloadUrl']}) ({format_size(item.get('sizeBytes'))}){item_note(item)}")
            else:
                cols.append(f"{item['status']}{item_note(item)}")
        lines.append(f"| {spec['title']} | {cols[0]} | {cols[1]} | {cols[2]} |")

    lines.extend(
        [
            "",
            "<details><summary>Single-file desktop notes</summary>",
            "",
            "- **Linux x64:** Single-file self-extracting ELF executable (`chmod +x birch-*-linux-x64 && ./birch-*-linux-x64`; unpacks once into `~/.cache/birch-samples/`).",
            "- **macOS arm64:** Compressed `.dmg` containing an ad-hoc signed `.app` bundle. If Gatekeeper warns on first launch, Right-click &rarr; **Open** or run `xattr -cr /Applications/<App>.app`.",
            "- **Windows x64:** Single-file self-extracting `.exe` (`-mwindows`, unpacks once into `%LOCALAPPDATA%\\BirchSamples\\`).",
            "",
            "</details>",
        ]
    )
    return "\n".join(lines) + "\n"


def render_cleanup_comment(pr_number: int) -> str:
    return (
        f"{STICKY_MARKER}\n"
        f"**PR #{pr_number} Samples Cleaned Up** — This PR was merged or closed. "
        f"The GitHub Pages preview (`/previews/pr-{pr_number}/`), pre-release binaries "
        f"(`pr-preview-{pr_number}`), git tag, and CI sample artifacts have been removed.\n"
    )


def find_sticky_comment_id(repo: str, pr_number: int) -> int | None:
    page = 1
    while True:
        rc, comments = gh_api_json(
            f"repos/{repo}/issues/{pr_number}/comments?per_page=100&page={page}",
            check=False,
        )
        if rc != 0 or not isinstance(comments, list) or not comments:
            return None
        for comment in comments:
            body = comment.get("body") or ""
            if STICKY_MARKER in body:
                return int(comment["id"])
        if len(comments) < 100:
            return None
        page += 1


def upsert_sticky_comment(repo: str, pr_number: int, body: str) -> None:
    existing_id = find_sticky_comment_id(repo, pr_number)
    if existing_id is not None:
        gh_api_json(
            f"repos/{repo}/issues/comments/{existing_id}",
            method="PATCH",
            payload={"body": body},
            check=True,
        )
    else:
        gh_api_json(
            f"repos/{repo}/issues/{pr_number}/comments",
            method="POST",
            payload={"body": body},
            check=True,
        )


def index_items(result_json: dict[str, Any] | None, key_field: str) -> dict[str, dict[str, Any]]:
    mapping: dict[str, dict[str, Any]] = {}
    if not result_json:
        return mapping
    for item in result_json.get("items") or []:
        k = item.get(key_field)
        if k:
            mapping[str(k)] = item
    return mapping


def build_pr_manifest_and_stage(
    *,
    summary: dict[str, Any],
    previews_root: Path,
    artifacts_dir: Path,
    repo: str,
) -> tuple[dict[str, Any], list[Path]]:
    pr_number = int(summary["prNumber"])
    slug = f"pr-{pr_number}"
    pr_dir = previews_root / slug
    pr_dir.mkdir(parents=True, exist_ok=True)
    prev_manifest = load_json_if_exists(pr_dir / "manifest.json") or {}

    release_tag = f"pr-preview-{pr_number}"
    release_url = release_page_url(repo, release_tag)
    skipped_targets = summary.get("skippedTargets") or {}
    job_status = summary.get("jobStatus") or {}

    def job_failed(job_key: str) -> tuple[bool, str | None]:
        info = job_status.get(job_key) or {}
        return info.get("status") == "failed", info.get("runUrl")

    web_res = load_json_if_exists(artifacts_dir / "web" / "result.json")
    android_res = load_json_if_exists(artifacts_dir / "android" / "result.json")
    linux_res = load_json_if_exists(artifacts_dir / "linux" / "result.json")
    macos_res = load_json_if_exists(artifacts_dir / "macos" / "result.json")
    windows_res = load_json_if_exists(artifacts_dir / "windows" / "result.json")
    shots_res = load_json_if_exists(artifacts_dir / "screenshots" / "result.json")

    files_to_upload: list[Path] = []

    # Android APKs
    android_failed, android_run_url = job_failed("android")
    new_apks = index_items(android_res, "id")
    prev_apks = prev_manifest.get("apks") or {}
    apks_meta: dict[str, Any] = {}
    for spec in APK_SPECS:
        sid = spec["id"]
        fname = spec["filename"]
        new_item = new_apks.get(sid)
        if new_item is not None:
            candidate = artifacts_dir / "android" / fname
            if candidate.is_file():
                files_to_upload.append(candidate)
            else:
                new_item = None
        skip_flag = (skipped_targets.get("android") or {}).get(sid)
        apks_meta[fname] = merge_binary_item(
            spec_id=sid,
            filename=fname,
            new_item=new_item,
            prev_item=prev_apks.get(fname),
            skip_flag=skip_flag,
            job_failed=android_failed,
            failed_run_url=android_run_url,
            repo=repo,
            release_tag=release_tag,
            extra={"id": sid, "packageId": spec["package_id"]},
        )

    # Desktop portable archives
    desktop_meta: dict[str, dict[str, Any]] = {}
    prev_desktop = prev_manifest.get("desktop") or {}
    for os_name, res_json in (("linux", linux_res), ("macos", macos_res), ("windows", windows_res)):
        os_failed, os_run_url = job_failed(os_name)
        new_items = index_items(res_json, "id")
        prev_os = prev_desktop.get(os_name) or {}
        desktop_meta[os_name] = {}
        for spec in DESKTOP_SPECS:
            tid = spec["id"]
            fname = spec["filenames"][os_name]
            new_item = new_items.get(tid)
            if new_item is not None:
                candidate = artifacts_dir / os_name / fname
                if candidate.is_file():
                    files_to_upload.append(candidate)
                else:
                    new_item = None
            skip_flag = (skipped_targets.get(os_name) or {}).get(tid)
            desktop_meta[os_name][tid] = merge_binary_item(
                spec_id=tid,
                filename=fname,
                new_item=new_item,
                prev_item=prev_os.get(tid),
                skip_flag=skip_flag,
                job_failed=os_failed,
                failed_run_url=os_run_url,
                repo=repo,
                release_tag=release_tag,
                extra={"id": tid, "os": os_name},
            )

    # Web bundles
    web_failed, web_run_url = job_failed("web")
    new_webs = index_items(web_res, "id")
    prev_webs = prev_manifest.get("webApps") or {}
    web_meta: dict[str, Any] = {}
    for spec in WEB_APP_SPECS:
        wid = spec["id"]
        new_item = new_webs.get(wid)
        src_dir = (artifacts_dir / "web" / wid) if new_item is not None else None
        skip_flag = (skipped_targets.get("web") or {}).get(wid)
        web_meta[wid] = merge_web_item(
            spec=spec,
            new_item=new_item,
            src_bundle_dir=src_dir,
            pr_dir=pr_dir,
            prev_item=prev_webs.get(wid),
            skip_flag=skip_flag,
            job_failed=web_failed,
            failed_run_url=web_run_url,
        )

    # Screenshots
    linux_failed, linux_run_url = job_failed("linux")
    new_shots = index_items(shots_res, "filename")
    prev_shots = prev_manifest.get("screenshots") or {}
    shots_meta: dict[str, Any] = {}
    no_screenshots_flag = "--NO-SCREENSHOTS" if "--NO-SCREENSHOTS" in (summary.get("flags") or []) else None
    for spec in SCREENSHOT_SPECS:
        fname = spec["filename"]
        tid = spec["targetId"]
        new_item = new_shots.get(fname)
        src_shot = (artifacts_dir / "screenshots" / fname) if new_item is not None else None
        skip_flag = (skipped_targets.get("linux") or {}).get(tid) or no_screenshots_flag
        shots_meta[fname] = merge_screenshot_item(
            spec=spec,
            new_item=new_item,
            src_shot_path=src_shot,
            pr_dir=pr_dir,
            prev_item=prev_shots.get(fname),
            skip_flag=skip_flag,
            linux_failed=linux_failed,
            failed_run_url=linux_run_url,
        )

    now = datetime.datetime.now(datetime.timezone.utc)
    apk_count = sum(1 for item in apks_meta.values() if item.get("exists"))
    web_count = sum(1 for item in web_meta.values() if item.get("exists"))
    shot_count = sum(1 for item in shots_meta.values() if item.get("exists"))
    desktop_count = sum(
        1
        for os_map in desktop_meta.values()
        for item in os_map.values()
        if item.get("exists")
    )

    head_sha = summary.get("headSha") or ""
    head_short = summary.get("headShaShort") or head_sha[:7]

    manifest = {
        "status": "ok",
        "prNumber": pr_number,
        "slug": slug,
        "title": summary.get("prTitle") or f"PR #{pr_number}",
        "prUrl": summary.get("prUrl") or "",
        "branch": summary.get("branch") or "",
        "commit": head_short,
        "commitFull": head_sha or head_short,
        "builtAt": now.strftime("%Y-%m-%d %H:%M:%S UTC"),
        "builtAtEpoch": int(now.timestamp()),
        "releaseTag": release_tag,
        "releaseUrl": release_url,
        "activeFlags": summary.get("flags") or [],
        "jobStatus": job_status,
        "counts": {
            "apks": apk_count,
            "desktop": desktop_count,
            "webApps": web_count,
            "screenshots": shot_count,
        },
        "apks": apks_meta,
        "desktop": desktop_meta,
        "webApps": web_meta,
        "screenshots": shots_meta,
    }

    atomic_write_text(pr_dir / "manifest.json", json.dumps(manifest, indent=2) + "\n")
    atomic_write_text(pr_dir / "index.html", render_pr_portal_html(manifest))
    regenerate_previews_index(previews_root)
    return manifest, files_to_upload


def write_github_output(path: str, key: str, value: str) -> None:
    if not path:
        return
    with Path(path).open("a", encoding="utf-8") as fh:
        fh.write(f"{key}={value}\n")


def cleanup_workflow_artifacts(repo: str, pr_number: int, branch: str = "") -> int:
    deleted = 0
    rc, runs_data = gh_api_json(
        f"repos/{repo}/actions/workflows/pr-samples.yml/runs?per_page=100",
        check=False,
    )
    if rc != 0 or not isinstance(runs_data, dict):
        return deleted

    for run in runs_data.get("workflow_runs") or []:
        if run.get("event") != "pull_request":
            continue
        prs = run.get("pull_requests") or []
        matched = any(pr.get("number") == pr_number for pr in prs)
        if not matched and branch and branch != "main":
            matched = not prs and run.get("head_branch") == branch
        if not matched:
            continue
        run_id = run.get("id")
        if not run_id:
            continue
        arc_rc, arc_data = gh_api_json(
            f"repos/{repo}/actions/runs/{run_id}/artifacts?per_page=100",
            check=False,
        )
        if arc_rc != 0 or not isinstance(arc_data, dict):
            continue
        for art in arc_data.get("artifacts") or []:
            art_id = art.get("id")
            if art_id:
                del_rc, _ = gh_api_json(
                    f"repos/{repo}/actions/artifacts/{art_id}",
                    method="DELETE",
                    check=False,
                )
                if del_rc == 0:
                    deleted += 1
    return deleted


def cmd_publish(args: argparse.Namespace) -> int:
    summary = json.loads(Path(args.summary).read_text(encoding="utf-8"))
    previews_root = Path(args.previews_dir).resolve()
    artifacts_dir = Path(args.artifacts_dir).resolve()

    manifest, files_to_upload = build_pr_manifest_and_stage(
        summary=summary,
        previews_root=previews_root,
        artifacts_dir=artifacts_dir,
        repo=args.repo,
    )

    if files_to_upload and not args.no_github:
        ensure_pr_release_and_upload(
            repo=args.repo,
            pr_number=manifest["prNumber"],
            head_sha=manifest["commitFull"],
            pr_url=manifest["prUrl"],
            files_to_upload=files_to_upload,
        )

    comment_md = render_sticky_comment(manifest, args.pages_base_url)
    if args.comment_out:
        atomic_write_text(Path(args.comment_out), comment_md)

    if not args.no_github:
        upsert_sticky_comment(args.repo, manifest["prNumber"], comment_md)

    print(json.dumps({"prNumber": manifest["prNumber"], "counts": manifest["counts"], "uploaded": [p.name for p in files_to_upload]}, indent=2))
    return 0


def cmd_cleanup(args: argparse.Namespace) -> int:
    if args.pr_number <= 0:
        raise ValueError(f"PR number must be a positive integer, got {args.pr_number}")
    pr_num = args.pr_number
    slug = f"pr-{pr_num}"
    tag = f"pr-preview-{pr_num}"
    previews_root = Path(args.previews_dir).resolve()

    if not args.no_github:
        rc, existing = gh_api_json(f"repos/{args.repo}/releases/tags/{tag}", check=False)
        if rc == 0 and isinstance(existing, dict) and existing.get("id"):
            gh_api_json(f"repos/{args.repo}/releases/{existing['id']}", method="DELETE", check=False)
        gh_api_json(f"repos/{args.repo}/git/refs/tags/{tag}", method="DELETE", check=False)

    pr_dir = previews_root / slug
    pages_changed = False
    if pr_dir.exists():
        shutil.rmtree(pr_dir)
        regenerate_previews_index(previews_root)
        pages_changed = True

    gh_out = os.environ.get("GITHUB_OUTPUT", "") or args.github_output
    write_github_output(gh_out, "pages_changed", "true" if pages_changed else "false")

    deleted_artifacts = 0
    if not args.no_github:
        deleted_artifacts = cleanup_workflow_artifacts(args.repo, pr_num, branch=args.branch)
        comment_id = find_sticky_comment_id(args.repo, pr_num)
        if comment_id is not None:
            gh_api_json(
                f"repos/{args.repo}/issues/comments/{comment_id}",
                method="PATCH",
                payload={"body": render_cleanup_comment(pr_num)},
                check=False,
            )

    print(
        json.dumps(
            {
                "prNumber": pr_num,
                "pagesChanged": pages_changed,
                "deletedArtifacts": deleted_artifacts,
            },
            indent=2,
        )
    )
    return 0


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)

    for sub_name in ("publish", "render-only"):
        p = sub.add_parser(sub_name)
        p.add_argument("--summary", required=True, help="Path to pr-samples-summary.json")
        p.add_argument("--artifacts-dir", required=True, help="Directory holding platform artifact folders")
        p.add_argument("--previews-dir", required=True, help="Root directory for previews (e.g. _previews_work)")
        p.add_argument("--repo", required=True, help="GitHub repository <owner>/<repo>")
        p.add_argument("--pages-base-url", required=True, help="Base GitHub Pages URL (e.g. https://user.github.io/repo)")
        p.add_argument("--comment-out", default="", help="Optional path to write sticky PR comment markdown")
        p.add_argument("--no-github", action="store_true", help="Skip GitHub Release/comment API calls")

    p_clean = sub.add_parser("cleanup")
    p_clean.add_argument("--pr-number", type=int, required=True, help="Pull request number")
    p_clean.add_argument("--previews-dir", required=True, help="Root directory for previews (e.g. _previews_work)")
    p_clean.add_argument("--repo", required=True, help="GitHub repository <owner>/<repo>")
    p_clean.add_argument("--branch", default="", help="Optional PR head branch name for artifact cleanup matching")
    p_clean.add_argument("--github-output", default="", help="Optional GITHUB_OUTPUT file path")
    p_clean.add_argument("--no-github", action="store_true", help="Skip GitHub API calls (local cleanup testing)")

    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    if args.command == "render-only":
        args.no_github = True
        return cmd_publish(args)
    if args.command == "publish":
        return cmd_publish(args)
    if args.command == "cleanup":
        return cmd_cleanup(args)
    raise ValueError(f"Unknown command {args.command!r}")


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:
        print(f"error: {exc}", file=sys.stderr)
        sys.exit(1)
