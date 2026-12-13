#!/usr/bin/env python3
"""Plan PR sample builds by inspecting PR metadata and --NO-* flags in the head commit message."""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
from pathlib import Path
from typing import Any

FLAG_TOKEN_RE = re.compile(r"(?<![A-Za-z0-9_-])(--NO-[A-Z0-9-]+)(?![A-Za-z0-9_-])", re.IGNORECASE)

CANONICAL_FLAGS = {
    "--NO-HOST",
    "--NO-SAMPLES",
    "--NO-WEB",
    "--NO-ANDROID",
    "--NO-LINUX",
    "--NO-MACOS",
    "--NO-WINDOWS",
    "--NO-DESKTOP",
    "--NO-SCREENSHOTS",
    "--NO-CORE",
    "--NO-NATIVE-ANDROID",
    "--NO-NATIVE-WEB",
    "--NO-INTEROP",
    "--NO-VIEWS",
    "--NO-JVM",
}

WEB_TARGETS = [
    "birch-wasm",
    "birch-js",
    "native",
    "interop-wasm",
    "interop-js",
    "views-wasm",
    "views-js",
]

ANDROID_TARGETS = [
    "birch",
    "native",
    "interop",
    "views",
]

DESKTOP_TARGETS = [
    "birch-gtk",
    "views-gtk",
    "interop-gtk",
    "interop-jvm",
]

TARGET_GROUP_BY_PLATFORM_TARGET: dict[str, dict[str, tuple[str, str]]] = {
    "web": {
        "birch-wasm": ("core", "--NO-CORE"),
        "birch-js": ("core", "--NO-CORE"),
        "native": ("native-web", "--NO-NATIVE-WEB"),
        "interop-wasm": ("interop", "--NO-INTEROP"),
        "interop-js": ("interop", "--NO-INTEROP"),
        "views-wasm": ("views", "--NO-VIEWS"),
        "views-js": ("views", "--NO-VIEWS"),
    },
    "android": {
        "birch": ("core", "--NO-CORE"),
        "native": ("native-android", "--NO-NATIVE-ANDROID"),
        "interop": ("interop", "--NO-INTEROP"),
        "views": ("views", "--NO-VIEWS"),
    },
    "desktop": {
        "birch-gtk": ("core", "--NO-CORE"),
        "views-gtk": ("views", "--NO-VIEWS"),
        "interop-gtk": ("interop", "--NO-INTEROP"),
        "interop-jvm": ("interop-jvm", "--NO-INTEROP"),
    },
}


def parse_skip_flags(commit_message: str) -> list[str]:
    """Extract sorted canonical --NO-* flags from a commit message (subject + body)."""
    matched: set[str] = set()
    for raw in FLAG_TOKEN_RE.findall(commit_message or ""):
        upper = raw.upper()
        if upper in CANONICAL_FLAGS:
            matched.add(upper)
    return sorted(matched)


def parse_bool_str(raw: str | bool) -> bool:
    if isinstance(raw, bool):
        return raw
    return str(raw).strip().lower() in {"1", "true", "yes", "y", "on"}


def compute_plan(
    *,
    commit_message: str,
    pr_number: int,
    pr_title: str,
    pr_url: str,
    branch: str,
    head_sha: str,
    is_draft: bool = False,
    is_fork: bool = False,
) -> tuple[dict[str, str], dict[str, Any]]:
    """Compute workflow job outputs and metadata dictionary for a PR samples run."""
    flags = parse_skip_flags(commit_message)
    flag_set = set(flags)

    lines = [line.strip() for line in (commit_message or "").splitlines() if line.strip()]
    commit_subject = lines[0] if lines else ""
    head_sha_short = head_sha[:7] if head_sha else ""

    skipped_targets: dict[str, dict[str, str]] = {
        "web": {},
        "android": {},
        "linux": {},
        "macos": {},
        "windows": {},
    }
    enabled_targets: dict[str, list[str]] = {
        "web": [],
        "android": [],
        "linux": [],
        "macos": [],
        "windows": [],
    }

    no_host_flag = "--NO-HOST" if "--NO-HOST" in flag_set else ("--NO-SAMPLES" if "--NO-SAMPLES" in flag_set else None)
    no_desktop = "--NO-DESKTOP" in flag_set

    def resolve_web_skip_reason(target: str) -> str | None:
        if no_host_flag:
            return no_host_flag
        if "--NO-WEB" in flag_set:
            return "--NO-WEB"
        _, sample_flag = TARGET_GROUP_BY_PLATFORM_TARGET["web"][target]
        if sample_flag in flag_set:
            return sample_flag
        return None

    def resolve_android_skip_reason(target: str) -> str | None:
        if no_host_flag:
            return no_host_flag
        if "--NO-ANDROID" in flag_set:
            return "--NO-ANDROID"
        _, sample_flag = TARGET_GROUP_BY_PLATFORM_TARGET["android"][target]
        if sample_flag in flag_set:
            return sample_flag
        return None

    def resolve_desktop_skip_reason(os_name: str, target: str) -> str | None:
        if no_host_flag:
            return no_host_flag
        os_flag = f"--NO-{os_name.upper()}"
        if os_flag in flag_set:
            return os_flag
        if no_desktop:
            return "--NO-DESKTOP"
        if target == "interop-jvm" and "--NO-JVM" in flag_set:
            return "--NO-JVM"
        _, sample_flag = TARGET_GROUP_BY_PLATFORM_TARGET["desktop"][target]
        if sample_flag in flag_set:
            return sample_flag
        return None

    for target in WEB_TARGETS:
        reason = resolve_web_skip_reason(target)
        if reason:
            skipped_targets["web"][target] = reason
        else:
            enabled_targets["web"].append(target)

    for target in ANDROID_TARGETS:
        reason = resolve_android_skip_reason(target)
        if reason:
            skipped_targets["android"][target] = reason
        else:
            enabled_targets["android"].append(target)

    for os_name in ("linux", "macos", "windows"):
        for target in DESKTOP_TARGETS:
            reason = resolve_desktop_skip_reason(os_name, target)
            if reason:
                skipped_targets[os_name][target] = reason
            else:
                enabled_targets[os_name].append(target)

    build_web = bool(enabled_targets["web"])
    build_android = bool(enabled_targets["android"])
    build_linux = bool(enabled_targets["linux"])
    build_macos = bool(enabled_targets["macos"])
    build_windows = bool(enabled_targets["windows"])
    capture_screenshots = build_linux and ("--NO-SCREENSHOTS" not in flag_set)

    skip_reason = ""
    should_publish = True

    if is_fork:
        should_publish = False
        skip_reason = "fork"
    elif is_draft:
        should_publish = False
        skip_reason = "draft"
    elif no_host_flag is not None:
        should_publish = False
        skip_reason = "no-host"
    elif not any([build_web, build_android, build_linux, build_macos, build_windows]):
        should_publish = False
        skip_reason = "all-targets-skipped"

    if not should_publish:
        build_web = False
        build_android = False
        build_linux = False
        build_macos = False
        build_windows = False
        capture_screenshots = False

    def bstr(val: bool) -> str:
        return "true" if val else "false"

    outputs = {
        "should_publish": bstr(should_publish),
        "skip_reason": skip_reason,
        "build_web": bstr(build_web),
        "web_targets": ",".join(enabled_targets["web"]) if build_web else "",
        "build_android": bstr(build_android),
        "android_targets": ",".join(enabled_targets["android"]) if build_android else "",
        "build_linux": bstr(build_linux),
        "linux_targets": ",".join(enabled_targets["linux"]) if build_linux else "",
        "capture_screenshots": bstr(capture_screenshots),
        "build_macos": bstr(build_macos),
        "macos_targets": ",".join(enabled_targets["macos"]) if build_macos else "",
        "build_windows": bstr(build_windows),
        "windows_targets": ",".join(enabled_targets["windows"]) if build_windows else "",
        "flags_display": " ".join(flags) if flags else "none",
    }

    meta = {
        "prNumber": pr_number,
        "prTitle": pr_title or f"PR #{pr_number}",
        "prUrl": pr_url,
        "branch": branch,
        "headSha": head_sha,
        "headShaShort": head_sha_short,
        "commitSubject": commit_subject,
        "shouldPublish": should_publish,
        "skipReason": skip_reason,
        "flags": flags,
        "skippedTargets": skipped_targets,
        "enabledTargets": enabled_targets if should_publish else {k: [] for k in enabled_targets},
        "captureScreenshots": capture_screenshots,
    }
    return outputs, meta


def write_github_outputs(path: str, outputs: dict[str, str]) -> None:
    target = Path(path)
    target.parent.mkdir(parents=True, exist_ok=True)
    with target.open("a", encoding="utf-8") as fh:
        for key, value in outputs.items():
            clean_val = str(value).replace("\r", " ").replace("\n", " ")
            fh.write(f"{key}={clean_val}\n")


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    msg_group = parser.add_mutually_exclusive_group()
    msg_group.add_argument("--commit-message", default="", help="Head commit subject + body")
    msg_group.add_argument("--commit-message-file", default="", help="File containing head commit subject + body")
    parser.add_argument("--pr-number", type=int, required=True, help="Pull request number")
    parser.add_argument("--pr-title", default="", help="Pull request title")
    parser.add_argument("--pr-url", default="", help="Pull request HTML URL")
    parser.add_argument("--branch", default="", help="PR head branch ref name")
    parser.add_argument("--head-sha", default="", help="PR head commit SHA")
    parser.add_argument("--is-draft", default="false", help="Whether the PR is a draft (true/false)")
    parser.add_argument("--is-fork", default="false", help="Whether the PR comes from a fork (true/false)")
    parser.add_argument("--meta-out", required=True, help="Output JSON file path for pr-samples-meta.json")
    parser.add_argument(
        "--github-output",
        default=os.environ.get("GITHUB_OUTPUT", ""),
        help="Optional GITHUB_OUTPUT path (defaults to $GITHUB_OUTPUT)",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    if args.commit_message_file:
        commit_message = Path(args.commit_message_file).read_text(encoding="utf-8")
    else:
        commit_message = args.commit_message

    outputs, meta = compute_plan(
        commit_message=commit_message,
        pr_number=args.pr_number,
        pr_title=args.pr_title,
        pr_url=args.pr_url,
        branch=args.branch,
        head_sha=args.head_sha,
        is_draft=parse_bool_str(args.is_draft),
        is_fork=parse_bool_str(args.is_fork),
    )

    meta_path = Path(args.meta_out)
    meta_path.parent.mkdir(parents=True, exist_ok=True)
    meta_path.write_text(json.dumps(meta, indent=2) + "\n", encoding="utf-8")

    if args.github_output:
        write_github_outputs(args.github_output, outputs)

    print(json.dumps({"outputs": outputs, "meta": meta}, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
