#!/usr/bin/env python3
"""Capture screenshots of built Birch desktop samples (GTK4, raylib, native C/raylib)
using an offscreen Hyprland headless output (`hyprctl output create headless`) and `grim`,
leaving the user's real monitors, focus, and desktop undisturbed.
"""

import argparse
import json
import os
import shlex
import signal
import subprocess
import sys
import tempfile
import time
from pathlib import Path

from PIL import Image, ImageStat


DEFAULT_WORKSPACE = os.path.abspath(os.environ.get("BIRCH_WORKSPACE_DIR", os.getcwd()))


def run_cmd(args, check=True, timeout=10):
    return subprocess.run(
        args,
        capture_output=True,
        text=True,
        timeout=timeout,
        check=check,
    )


def hyprctl(args, timeout=10):
    return run_cmd(["hyprctl", *args], check=True, timeout=timeout).stdout


def hyprctl_json(args, timeout=10):
    out = hyprctl(args, timeout=timeout)
    return json.loads(out)


RULE_NAME = "birch-samples-capture"


def lua_str(value):
    return json.dumps(value)


def use_lua_dispatch():
    res = run_cmd(["hyprctl", "eval", "return 1"], check=False, timeout=5)
    return res.returncode == 0


def hypr_set_capture_rule(headless_ws, lua_mode):
    if not lua_mode:
        return
    hyprctl([
        "eval",
        (
            "hl.window_rule({"
            f"name = {lua_str(RULE_NAME)}, "
            "enabled = true, "
            "match = { title = \"^Birch Demo\" }, "
            f"workspace = {lua_str(f'{headless_ws} silent')}, "
            "float = true"
            "})"
        ),
    ])


def hypr_clear_capture_rule(lua_mode):
    if not lua_mode:
        return
    hyprctl([
        "eval",
        f"hl.window_rule({{name = {lua_str(RULE_NAME)}, enabled = false}})",
    ])


def hypr_exec(cmd_str, headless_ws, lua_mode):
    if lua_mode:
        hyprctl([
            "eval",
            f"hl.exec_cmd({lua_str(cmd_str)}, {{workspace = {lua_str(f'{headless_ws} silent')}, float = true}})",
        ])
    else:
        hyprctl(["dispatch", "exec", f"[workspace {headless_ws} silent; float] {cmd_str}"])


def hypr_move_to_workspace(addr, headless_ws, lua_mode):
    if lua_mode:
        hyprctl([
            "eval",
            (
                f"local w = hl.get_window({lua_str(addr)}); "
                "if w then "
                "hl.dispatch(hl.dsp.window.float({action = \"on\", window = w})); "
                f"hl.dispatch(hl.dsp.window.move({{workspace = {lua_str(str(headless_ws))}, follow = false, window = {lua_str(f'address:{addr}')}}})) "
                "end"
            ),
        ])
    else:
        hyprctl(["dispatch", "movetoworkspacesilent", f"{headless_ws},address:{addr}"])


def hypr_focus_monitor(mon_name, lua_mode):
    if lua_mode:
        hyprctl(["eval", f"hl.dispatch(hl.dsp.focus({{monitor = {lua_str(mon_name)}}}))"])
    else:
        hyprctl(["dispatch", "focusmonitor", mon_name])


def hypr_close_window(addr, lua_mode):
    if lua_mode:
        hyprctl(["eval", f"local w = hl.get_window({lua_str(addr)}); if w then hl.dispatch(hl.dsp.window.close({{window = w}})) end"])
    else:
        hyprctl(["dispatch", "closewindow", f"address:{addr}"])


def pid_alive(pid):
    if not pid or pid <= 0:
        return False
    try:
        os.kill(pid, 0)
        return True
    except ProcessLookupError:
        return False
    except PermissionError:
        return True


def terminate_pid(pid, timeout=2.0):
    if not pid_alive(pid):
        return
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if not pid_alive(pid):
            return
        time.sleep(0.05)
    try:
        os.kill(pid, signal.SIGTERM)
    except OSError:
        return
    term_deadline = time.monotonic() + 1.0
    while time.monotonic() < term_deadline:
        if not pid_alive(pid):
            return
        time.sleep(0.05)
    try:
        os.kill(pid, signal.SIGKILL)
    except OSError:
        pass


def target_specs(workspace, build_type, gtk_bin, raylib_bin, native_bin):
    exec_dir = "releaseExecutable" if build_type == "release" else "debugExecutable"
    return {
        "gtk": {
            "label": "Birch GTK4 Sample",
            "binary": gtk_bin or os.path.join(
                workspace, f"samples/birch/gtk/build/bin/linuxX64/{exec_dir}/gtk.kexe"
            ),
            "cwd": workspace,
            "build_hint": (
                "./gradlew :samples:birch:gtk:linkReleaseExecutableLinuxX64"
                if build_type == "release"
                else "./gradlew :samples:birch:gtk:linkDebugExecutableLinuxX64"
            ),
            "filename": "birch-gtk.png",
        },
        "raylib": {
            "label": "Birch raylib Sample",
            "binary": raylib_bin or os.path.join(
                workspace, f"samples/birch/raylib/build/bin/linuxX64/{exec_dir}/raylib.kexe"
            ),
            "cwd": workspace,
            "build_hint": (
                "./gradlew :samples:birch:raylib:linkReleaseExecutableLinuxX64"
                if build_type == "release"
                else "./gradlew :samples:birch:raylib:linkDebugExecutableLinuxX64"
            ),
            "filename": "birch-raylib.png",
        },
        "native": {
            "label": "Native Desktop Sample (C11 + raylib)",
            "binary": native_bin or os.path.join(workspace, "samples/native/desktop/build/birch-native"),
            # Native C sample loads external Noto Sans TTFs relative to samples/native/desktop.
            "cwd": os.path.join(workspace, "samples/native/desktop"),
            "build_hint": "make -C samples/native/desktop",
            "filename": "native-desktop.png",
        },
    }


def create_headless_monitor(lua_mode):
    monitors_before = hyprctl_json(["monitors", "-j"])
    before_names = {m["name"] for m in monitors_before}
    prev_focused = next(
        (m["name"] for m in monitors_before if m.get("focused")),
        monitors_before[0]["name"] if monitors_before else None,
    )

    hyprctl(["output", "create", "headless"])

    deadline = time.monotonic() + 3.0
    headless = None
    while time.monotonic() < deadline:
        mons = hyprctl_json(["monitors", "-j"])
        created = [m for m in mons if m["name"] not in before_names]
        if created:
            headless = created[0]
            if prev_focused and not next((m.get("focused") for m in mons if m["name"] == prev_focused), True):
                hypr_focus_monitor(prev_focused, lua_mode)
            return headless, prev_focused
        time.sleep(0.05)

    raise RuntimeError("Timed out waiting for Hyprland headless output creation")


def get_monitor_info(name):
    for mon in hyprctl_json(["monitors", "-j"]):
        if mon.get("name") == name:
            return mon
    raise RuntimeError(f"Headless monitor {name!r} disappeared")


def capture_target(spec, headless_name, headless_ws, prev_focused, output_dir, settle_seconds, tracked, lua_mode):
    abs_bin = os.path.abspath(spec["binary"])
    if not os.path.isfile(abs_bin) or not os.access(abs_bin, os.X_OK):
        raise FileNotFoundError(
            f"Missing executable for {spec['label']}: {abs_bin}\n"
            f"Build it first with: {spec['build_hint']}"
        )

    before_addrs = {c["address"] for c in hyprctl_json(["clients", "-j"])}
    cmd_str = f"env -C {shlex.quote(spec['cwd'])} {shlex.quote(abs_bin)}"
    hypr_exec(cmd_str, headless_ws, lua_mode)

    deadline = time.monotonic() + 12.0
    client = None
    last_new_clients = []
    moved_addrs = set()
    while time.monotonic() < deadline:
        clients = hyprctl_json(["clients", "-j"])
        last_new_clients = [c for c in clients if c.get("address") not in before_addrs]
        for c in last_new_clients:
            ws_id = (c.get("workspace") or {}).get("id")
            size = c.get("size") or [0, 0]
            if not c.get("mapped", False) or size[0] < 50 or size[1] < 50:
                continue
            if ws_id == headless_ws:
                client = c
                break
            title = c.get("title") or ""
            win_class = c.get("class") or ""
            addr_cand = c.get("address")
            if addr_cand and addr_cand not in moved_addrs and ("Birch Demo" in title or "Birch Demo" in win_class):
                moved_addrs.add(addr_cand)
                item = (addr_cand, c.get("pid"))
                if item not in tracked:
                    tracked.append(item)
                hypr_move_to_workspace(addr_cand, headless_ws, lua_mode)
                if prev_focused:
                    hypr_focus_monitor(prev_focused, lua_mode)
        if client is not None:
            break
        time.sleep(0.1)

    if client is None:
        for c in last_new_clients:
            title = c.get("title") or ""
            win_class = c.get("class") or ""
            if "Birch Demo" in title or "Birch Demo" in win_class:
                item = (c.get("address"), c.get("pid"))
                if item not in tracked:
                    tracked.append(item)
        details = [
            {
                "title": c.get("title"),
                "class": c.get("class"),
                "workspace": c.get("workspace"),
                "mapped": c.get("mapped"),
                "floating": c.get("floating"),
                "size": c.get("size"),
            }
            for c in last_new_clients
        ]
        raise RuntimeError(
            f"Timed out waiting for {spec['label']} window on headless workspace {headless_ws}; "
            f"new clients observed: {json.dumps(details)}"
        )

    addr = client["address"]
    pid = client.get("pid")
    if (addr, pid) not in tracked:
        tracked.append((addr, pid))

    try:
        # Restore focus if any window activation touched real monitors before `silent` applied.
        if prev_focused:
            mons = hyprctl_json(["monitors", "-j"])
            if not next((m.get("focused") for m in mons if m["name"] == prev_focused), True):
                hypr_focus_monitor(prev_focused, lua_mode)

        time.sleep(settle_seconds)

        refreshed_clients = hyprctl_json(["clients", "-j"])
        live_client = next((c for c in refreshed_clients if c.get("address") == addr), None)
        if live_client is None:
            raise RuntimeError(f"Window for {spec['label']} closed unexpectedly before screenshot capture")

        mon = get_monitor_info(headless_name)
        mx, my = float(mon.get("x", 0)), float(mon.get("y", 0))
        scale = float(mon.get("scale", 1.0))
        wx, wy = live_client["at"]
        ww, wh = live_client["size"]

        with tempfile.TemporaryDirectory(prefix="birch-shot-") as tmp_dir:
            full_path = os.path.join(tmp_dir, "output.png")
            run_cmd(["grim", "-o", headless_name, full_path], check=True, timeout=10)
            with Image.open(full_path) as full_img:
                left = max(0, int(round((wx - mx) * scale)))
                top = max(0, int(round((wy - my) * scale)))
                right = min(full_img.width, int(round((wx - mx + ww) * scale)))
                bottom = min(full_img.height, int(round((wy - my + wh) * scale)))
                if right <= left + 20 or bottom <= top + 20:
                    raise RuntimeError(
                        f"Invalid crop bounds {(left, top, right, bottom)} for {spec['label']} "
                        f"on {headless_name} ({full_img.width}x{full_img.height}, client at {wx},{wy} {ww}x{wh})"
                    )
                crop = full_img.crop((left, top, right, bottom))
                stat = ImageStat.Stat(crop.convert("RGB"))
                max_stddev = max(stat.stddev)
                if max_stddev <= 2.0:
                    raise RuntimeError(
                        f"Captured frame for {spec['label']} looks blank (max channel stddev={max_stddev:.2f})"
                    )

                os.makedirs(output_dir, exist_ok=True)
                dest_path = os.path.join(output_dir, spec["filename"])
                tmp_dest = os.path.join(output_dir, f".{spec['filename']}.{os.getpid()}.tmp")
                crop.save(tmp_dest, format="PNG")
                os.replace(tmp_dest, dest_path)

                return {
                    "target": spec["filename"],
                    "label": spec["label"],
                    "path": dest_path,
                    "width": crop.width,
                    "height": crop.height,
                    "sizeBytes": os.path.getsize(dest_path),
                    "maxStddev": round(max_stddev, 2),
                }
    finally:
        try:
            hypr_close_window(addr, lua_mode)
        except Exception:
            pass
        terminate_pid(pid)


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workspace", default=DEFAULT_WORKSPACE, help="Birch repository root path")
    parser.add_argument("--output-dir", default=None, help="Output directory (default: <workspace>/build/screenshots)")
    parser.add_argument("--build-type", choices=["debug", "release"], default="debug")
    parser.add_argument(
        "--targets",
        default=None,
        help="Comma-separated targets: gtk,raylib,native (default: gtk,raylib plus native if built)",
    )
    parser.add_argument("--gtk-bin", default=None, help="Explicit path to built GTK4 executable")
    parser.add_argument("--raylib-bin", default=None, help="Explicit path to built raylib executable")
    parser.add_argument("--native-bin", default=None, help="Explicit path to built native desktop executable")
    parser.add_argument("--settle-seconds", type=float, default=1.5, help="Render settle delay before grim capture")
    return parser.parse_args()


def main():
    if not os.environ.get("HYPRLAND_INSTANCE_SIGNATURE"):
        print("error: HYPRLAND_INSTANCE_SIGNATURE is not set; Hyprland headless capture requires an active Hyprland session.", file=sys.stderr)
        return 1

    signal.signal(signal.SIGTERM, lambda *_: sys.exit(143))

    args = parse_args()
    workspace = os.path.abspath(args.workspace)
    output_dir = os.path.abspath(args.output_dir or os.path.join(workspace, "build/screenshots"))
    specs = target_specs(workspace, args.build_type, args.gtk_bin, args.raylib_bin, args.native_bin)

    if args.targets:
        selected = [t.strip() for t in args.targets.split(",") if t.strip()]
        unknown = [t for t in selected if t not in specs]
        if unknown:
            print(f"error: unknown target(s): {', '.join(unknown)} (expected: {', '.join(specs)})", file=sys.stderr)
            return 2
    else:
        selected = ["gtk", "raylib"]
        if os.path.isfile(specs["native"]["binary"]) and os.access(specs["native"]["binary"], os.X_OK):
            selected.append("native")

    lua_mode = use_lua_dispatch()
    headless_mon, prev_focused = create_headless_monitor(lua_mode)
    headless_name = headless_mon["name"]
    headless_ws = int(headless_mon["activeWorkspace"]["id"])
    tracked = []
    results = []

    try:
        hypr_set_capture_rule(headless_ws, lua_mode)
        for name in selected:
            results.append(
                capture_target(
                    spec=specs[name],
                    headless_name=headless_name,
                    headless_ws=headless_ws,
                    prev_focused=prev_focused,
                    output_dir=output_dir,
                    settle_seconds=args.settle_seconds,
                    tracked=tracked,
                    lua_mode=lua_mode,
                )
            )
    finally:
        try:
            hypr_clear_capture_rule(lua_mode)
        except Exception:
            pass
        for addr, pid in tracked:
            if pid_alive(pid):
                try:
                    hypr_close_window(addr, lua_mode)
                except Exception:
                    pass
                terminate_pid(pid, timeout=1.0)
        try:
            hyprctl(["output", "remove", headless_name])
        except Exception:
            pass
        if prev_focused:
            try:
                hypr_focus_monitor(prev_focused, lua_mode)
            except Exception:
                pass

    print(json.dumps({"outputDir": output_dir, "captured": results}, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
