#!/usr/bin/env python3
"""Best-effort offscreen Xvfb desktop screenshot capture for Birch CI samples.

Captures PNG screenshots of Linux desktop targets (birch-gtk, views-gtk, interop-gtk,
interop-jvm) inside an active X11/Xvfb display using Cairo rendering, writes
result.json, and never fails the workflow if a capture encounters an issue.
"""

from __future__ import annotations

import argparse
import datetime
import json
import os
import re
import shutil
import signal
import struct
import subprocess
import sys
import tarfile
import tempfile
import time
from pathlib import Path
from typing import Any

TARGET_ORDER = ("birch-gtk", "views-gtk", "interop-gtk", "interop-jvm")

SCREENSHOT_TARGETS: dict[str, dict[str, Any]] = {
    "birch-gtk": {
        "filename": "birch-gtk.png",
        "titleRegex": "Birch Demo",
        "archive": "birch-core-linux-x64.tar.gz",
        "archiveRoot": "birch-core-linux-x64",
        "timeout": 15.0,
        "settle": 1.5,
    },
    "views-gtk": {
        "filename": "views-gtk.png",
        "titleRegex": "Birch Views Showcase",
        "archive": "birch-views-linux-x64.tar.gz",
        "archiveRoot": "birch-views-linux-x64",
        "timeout": 15.0,
        "settle": 1.5,
    },
    "interop-gtk": {
        "filename": "interop-gtk.png",
        "titleRegex": "Birch Interop Showcase",
        "archive": "birch-interop-gtk-linux-x64.tar.gz",
        "archiveRoot": "birch-interop-gtk-linux-x64",
        "timeout": 15.0,
        "settle": 1.5,
    },
    "interop-jvm": {
        "filename": "interop-jvm.png",
        "titleRegex": "Birch Interop Showcase",
        "archive": "birch-interop-jvm-linux-x64.tar.gz",
        "archiveRoot": "BirchInteropShowcase",
        "timeout": 45.0,
        "settle": 3.0,
    },
}

XWININFO_LINE_RE = re.compile(r'^\s*(0x[0-9a-fA-F]+)\s+"([^"]*)":')


def read_png_dimensions(path: Path) -> tuple[int | None, int | None]:
    try:
        data = path.read_bytes()[:24]
        if len(data) == 24 and data[:8] == b"\x89PNG\r\n\x1a\n" and data[12:16] == b"IHDR":
            w, h = struct.unpack(">II", data[16:24])
            return int(w), int(h)
    except OSError:
        pass
    return None, None


def is_non_blank_png(path: Path) -> bool:
    if not path.is_file() or path.stat().st_size <= 1024:
        return False
    w, h = read_png_dimensions(path)
    if not w or not h or w < 50 or h < 50:
        return False
    try:
        from PIL import Image, ImageStat  # type: ignore

        with Image.open(path) as img:
            rgb = img.convert("RGB")
            stat = ImageStat.Stat(rgb)
            return any(std > 1.0 for std in stat.stddev)
    except Exception:
        return True


def run_quiet(args: list[str], *, env: dict[str, str] | None = None, timeout: float = 10.0) -> subprocess.CompletedProcess[str]:
    merged = os.environ.copy()
    if env:
        merged.update(env)
    return subprocess.run(
        args,
        env=merged,
        capture_output=True,
        text=True,
        timeout=timeout,
        check=False,
    )


def git_value(workspace: Path, args: list[str]) -> str:
    try:
        res = subprocess.run(
            ["git", *args],
            cwd=str(workspace),
            capture_output=True,
            text=True,
            timeout=5,
            check=False,
        )
        if res.returncode == 0:
            return res.stdout.strip()
    except (OSError, subprocess.SubprocessError):
        pass
    return ""


def start_window_manager(env: dict[str, str]) -> subprocess.Popen[bytes] | None:
    for wm in ("openbox", "fluxbox"):
        exe = shutil.which(wm)
        if not exe:
            continue
        try:
            proc = subprocess.Popen(
                [exe],
                env=env,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                start_new_session=True,
            )
            time.sleep(0.5)
            if proc.poll() is None:
                return proc
        except OSError:
            continue
    return None


def terminate_process_group(proc: subprocess.Popen[Any] | None) -> None:
    if proc is None:
        return
    try:
        pgid = os.getpgid(proc.pid)
    except OSError:
        pgid = None

    for sig, wait_s in ((signal.SIGTERM, 1.5), (signal.SIGKILL, 0.5)):
        if proc.poll() is not None:
            return
        try:
            if pgid is not None:
                os.killpg(pgid, sig)
            else:
                proc.send_signal(sig)
        except OSError:
            pass
        deadline = time.monotonic() + wait_s
        while time.monotonic() < deadline:
            if proc.poll() is not None:
                return
            time.sleep(0.05)


def find_window_id(title_regex: str, env: dict[str, str]) -> str | None:
    if shutil.which("xdotool"):
        res = run_quiet(["xdotool", "search", "--onlyvisible", "--name", title_regex], env=env, timeout=5)
        if res.returncode == 0:
            ids = [line.strip() for line in res.stdout.splitlines() if line.strip()]
            if ids:
                return ids[-1]
    if shutil.which("xwininfo"):
        res = run_quiet(["xwininfo", "-root", "-tree"], env=env, timeout=5)
        if res.returncode == 0:
            pat = re.compile(title_regex, re.IGNORECASE)
            for line in res.stdout.splitlines():
                match = XWININFO_LINE_RE.match(line)
                if match and pat.search(match.group(2)):
                    return match.group(1)
    return None


def resolve_launch_cmd(
    target_id: str,
    workspace: Path,
    portable_dir: Path | None,
    unpack_root: Path,
    build_type: str,
) -> tuple[list[str], Path]:
    spec = SCREENSHOT_TARGETS[target_id]

    if portable_dir:
        extracted_dir = portable_dir / spec["archiveRoot"]
        archive_path = portable_dir / spec["archive"]
        target_dir: Path | None = None
        if extracted_dir.is_dir():
            target_dir = extracted_dir
        elif archive_path.is_file():
            dest = unpack_root / target_id
            dest.mkdir(parents=True, exist_ok=True)
            with tarfile.open(archive_path, "r:gz") as tf:
                tf.extractall(dest)
            cand = dest / spec["archiveRoot"]
            if cand.is_dir():
                target_dir = cand
        if target_dir is not None:
            if target_id == "interop-jvm":
                bin_path = target_dir / "bin" / "BirchInteropShowcase"
                if bin_path.is_file():
                    return [str(bin_path)], target_dir
            else:
                run_sh = target_dir / "run.sh"
                if run_sh.is_file():
                    return [str(run_sh)], target_dir

    exec_cfg = "releaseExecutable" if build_type == "release" else "debugExecutable"
    alt_cfg = "debugExecutable" if build_type == "release" else "releaseExecutable"

    if target_id == "birch-gtk":
        for cfg in (exec_cfg, alt_cfg):
            cand = workspace / f"samples/birch/gtk/build/bin/linuxX64/{cfg}/gtk.kexe"
            if cand.is_file():
                return [str(cand)], workspace
    elif target_id == "views-gtk":
        for cfg in (exec_cfg, alt_cfg):
            cand = workspace / f"samples/showcase/views/gtk/build/bin/linuxX64/{cfg}/gtk.kexe"
            if cand.is_file():
                return [str(cand)], workspace
    elif target_id == "interop-gtk":
        cand = workspace / "samples/showcase/interop/gtk/c_host/build/birch-interop-gtk-host"
        if cand.is_file():
            return [str(cand)], workspace
    elif target_id == "interop-jvm":
        gradlew = workspace / "gradlew"
        if gradlew.is_file():
            return [str(gradlew), ":samples:showcase:interop:app:runDesktop", "--quiet", "--console=plain"], workspace

    raise FileNotFoundError(f"No built binary or portable bundle found for {target_id}")


def capture_one(
    target_id: str,
    workspace: Path,
    out_dir: Path,
    portable_dir: Path | None,
    unpack_root: Path,
    build_type: str,
    env: dict[str, str],
    commit: str,
    commit_short: str,
) -> dict[str, Any] | None:
    spec = SCREENSHOT_TARGETS[target_id]
    cmd, cwd = resolve_launch_cmd(target_id, workspace, portable_dir, unpack_root, build_type)

    proc: subprocess.Popen[bytes] | None = None
    try:
        proc = subprocess.Popen(
            cmd,
            cwd=str(cwd),
            env=env,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            start_new_session=True,
        )

        deadline = time.monotonic() + float(spec["timeout"])
        win_id: str | None = None
        while time.monotonic() < deadline:
            if proc.poll() is not None:
                raise RuntimeError(f"Process exited early with code {proc.returncode}")
            win_id = find_window_id(spec["titleRegex"], env)
            if win_id:
                break
            time.sleep(0.2)

        if not win_id:
            raise TimeoutError(f"Timed out waiting for window matching {spec['titleRegex']!r}")

        time.sleep(float(spec["settle"]))

        out_path = out_dir / spec["filename"]
        import_bin = shutil.which("import")
        if not import_bin:
            raise FileNotFoundError("ImageMagick `import` command not found")

        cap = run_quiet([import_bin, "-window", win_id, str(out_path)], env=env, timeout=15)
        if cap.returncode != 0 or not is_non_blank_png(out_path):
            cap_root = run_quiet([import_bin, "-window", "root", str(out_path)], env=env, timeout=15)
            if cap_root.returncode != 0 or not is_non_blank_png(out_path):
                if out_path.exists():
                    out_path.unlink(missing_ok=True)
                raise RuntimeError(
                    f"Captured screenshot was blank or invalid ({cap.stderr.strip() or cap_root.stderr.strip()})"
                )

        w, h = read_png_dimensions(out_path)
        now = datetime.datetime.now(datetime.timezone.utc)
        return {
            "targetId": target_id,
            "filename": spec["filename"],
            "sizeBytes": out_path.stat().st_size,
            "width": w,
            "height": h,
            "builtAt": now.strftime("%Y-%m-%d %H:%M:%S UTC"),
            "builtAtEpoch": int(now.timestamp()),
            "commit": commit,
            "commitShort": commit_short,
        }
    finally:
        terminate_process_group(proc)


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workspace", default=os.getcwd(), help="Birch repository root")
    parser.add_argument("--out", required=True, help="Output directory for PNGs and result.json")
    parser.add_argument(
        "--targets",
        default=",".join(TARGET_ORDER),
        help="Comma-separated screenshot targets (birch-gtk,views-gtk,interop-gtk,interop-jvm)",
    )
    parser.add_argument(
        "--portable-dir",
        default="",
        help="Optional directory with packaged Linux .tar.gz archives or extracted bundles",
    )
    parser.add_argument("--build-type", default="release", choices=["release", "debug"])
    parser.add_argument("--commit", default="")
    parser.add_argument("--commit-short", default="")
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    workspace = Path(args.workspace).resolve()
    out_dir = Path(args.out).resolve()
    out_dir.mkdir(parents=True, exist_ok=True)
    portable_dir = Path(args.portable_dir).resolve() if args.portable_dir.strip() else None

    commit = args.commit.strip() or git_value(workspace, ["rev-parse", "HEAD"])
    commit_short = args.commit_short.strip() or (commit[:7] if commit else git_value(workspace, ["rev-parse", "--short", "HEAD"]))

    requested = [t.strip() for t in args.targets.split(",") if t.strip() and t.strip() in SCREENSHOT_TARGETS]

    env = os.environ.copy()
    env["GDK_BACKEND"] = "x11"
    env["GSK_RENDERER"] = "cairo"
    env["_JAVA_AWT_WM_NONREPARENTING"] = "1"

    items: list[dict[str, Any]] = []
    if not env.get("DISPLAY"):
        print("warning: DISPLAY is not set; skipping CI screenshot capture", file=sys.stderr)
    else:
        wm_proc = start_window_manager(env)
        try:
            with tempfile.TemporaryDirectory(prefix="birch-ci-shots-") as tmp_str:
                unpack_root = Path(tmp_str)
                for target_id in requested:
                    try:
                        item = capture_one(
                            target_id,
                            workspace,
                            out_dir,
                            portable_dir,
                            unpack_root,
                            args.build_type,
                            env,
                            commit,
                            commit_short,
                        )
                        if item:
                            items.append(item)
                            print(f"Captured {item['filename']} ({item['width']}x{item['height']})")
                    except Exception as exc:
                        print(f"warning: screenshot capture skipped for {target_id}: {exc}", file=sys.stderr)
        finally:
            terminate_process_group(wm_proc)

    now = datetime.datetime.now(datetime.timezone.utc)
    result = {
        "commit": commit,
        "commitShort": commit_short,
        "builtAt": now.strftime("%Y-%m-%d %H:%M:%S UTC"),
        "builtAtEpoch": int(now.timestamp()),
        "items": items,
    }
    (out_dir / "result.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
