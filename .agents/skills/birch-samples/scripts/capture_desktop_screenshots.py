#!/usr/bin/env python3
"""Capture screenshots of built Birch desktop samples (core GTK4/raylib, views showcase GTK4/raylib,
interop showcase Desktop JVM, and native C/raylib) using an offscreen Hyprland headless output
(`hyprctl output create headless`) and `grim`, leaving the user's real monitors, focus, and
desktop undisturbed.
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
            "match = { title = \"^Birch \" }, "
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
    addr_sel = addr if addr.startswith("address:") else f"address:{addr}"
    if lua_mode:
        hyprctl([
            "eval",
            (
                f"local w = hl.get_window({lua_str(addr_sel)}); "
                "if w then "
                "hl.dispatch(hl.dsp.window.float({action = \"on\", window = w})); "
                f"hl.dispatch(hl.dsp.window.move({{workspace = {lua_str(str(headless_ws))}, follow = false, window = w}})); "
                "hl.dispatch(hl.dsp.window.center({window = w})) "
                "end"
            ),
        ])
    else:
        hyprctl(["dispatch", "movetoworkspacesilent", f"{headless_ws},{addr_sel}"])


def hypr_focus_monitor(mon_name, lua_mode):
    if lua_mode:
        hyprctl(["eval", f"hl.dispatch(hl.dsp.focus({{monitor = {lua_str(mon_name)}}}))"])
    else:
        hyprctl(["dispatch", "focusmonitor", mon_name])


def hypr_close_window(addr, lua_mode):
    addr_sel = addr if addr.startswith("address:") else f"address:{addr}"
    if lua_mode:
        hyprctl(["eval", f"local w = hl.get_window({lua_str(addr_sel)}); if w then hl.dispatch(hl.dsp.window.close({{window = w}})) end"])
    else:
        hyprctl(["dispatch", "closewindow", addr_sel])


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


def resolve_native_binary(workspace, build_type, native_bin):
    """Find the compiled C11 + raylib executable across release/debug output folders."""
    if native_bin:
        return native_bin
    preferred_order = ["release", "debug"] if build_type == "release" else ["debug", "release"]
    candidates = [
        os.path.join(workspace, f"samples/native/desktop/build/{variant}/birch-native")
        for variant in preferred_order
    ]
    candidates.append(os.path.join(workspace, "samples/native/desktop/build/birch-native"))
    for candidate in candidates:
        if os.path.isfile(candidate) and os.access(candidate, os.X_OK):
            return candidate
    return candidates[0]


def detect_java_home():
    """Prefer JDK 21 for Gradle/JVM desktop execution on hosts with newer default JDKs."""
    brew_jdk21 = "/home/linuxbrew/.linuxbrew/opt/openjdk@21"
    env_java_home = os.environ.get("JAVA_HOME", "").strip()
    if os.path.isfile(os.path.join(brew_jdk21, "bin/java")) and (
        not env_java_home or "21" not in env_java_home
    ):
        return brew_jdk21
    if env_java_home and os.path.isfile(os.path.join(env_java_home, "bin/java")):
        return env_java_home
    if os.path.isfile(os.path.join(brew_jdk21, "bin/java")):
        return brew_jdk21
    return env_java_home or None


def target_specs(workspace, build_type, gtk_bin, raylib_bin, views_gtk_bin, views_raylib_bin, native_bin):
    exec_dir = "releaseExecutable" if build_type == "release" else "debugExecutable"
    link_task = "linkReleaseExecutableLinuxX64" if build_type == "release" else "linkDebugExecutableLinuxX64"
    return {
        "gtk": {
            "label": "Birch Core (GTK4)",
            "launch_mode": "binary",
            "binary": gtk_bin or os.path.join(
                workspace, f"samples/birch/gtk/build/bin/linuxX64/{exec_dir}/gtk.kexe"
            ),
            "cwd": workspace,
            "title_match": "Birch Demo",
            "build_hint": f"./gradlew :samples:birch:gtk:{link_task}",
            "filename": "birch-gtk.png",
        },
        "raylib": {
            "label": "Birch Core (raylib)",
            "launch_mode": "binary",
            "binary": raylib_bin or os.path.join(
                workspace, f"samples/birch/raylib/build/bin/linuxX64/{exec_dir}/raylib.kexe"
            ),
            "cwd": workspace,
            "title_match": "Birch Demo",
            "build_hint": f"./gradlew :samples:birch:raylib:{link_task}",
            "filename": "birch-raylib.png",
        },
        "views-gtk": {
            "label": "Views Showcase (GTK4)",
            "launch_mode": "binary",
            "binary": views_gtk_bin or os.path.join(
                workspace, f"samples/showcase/views/gtk/build/bin/linuxX64/{exec_dir}/gtk.kexe"
            ),
            "cwd": workspace,
            "title_match": "Birch Views Showcase",
            "build_hint": f"./gradlew :samples:showcase:views:gtk:{link_task}",
            "filename": "views-gtk.png",
        },
        "views-raylib": {
            "label": "Views Showcase (raylib)",
            "launch_mode": "binary",
            "binary": views_raylib_bin or os.path.join(
                workspace, f"samples/showcase/views/raylib/build/bin/linuxX64/{exec_dir}/raylib.kexe"
            ),
            "cwd": workspace,
            "title_match": "Birch Views Showcase",
            "build_hint": f"./gradlew :samples:showcase:views:raylib:{link_task}",
            "filename": "views-raylib.png",
        },
        "native": {
            "label": "Native Desktop Sample (C11 + raylib)",
            "launch_mode": "binary",
            "binary": resolve_native_binary(workspace, build_type, native_bin),
            # Native C sample loads external Noto Sans TTFs relative to samples/native/desktop.
            "cwd": os.path.join(workspace, "samples/native/desktop"),
            "title_match": "Birch Demo",
            "build_hint": "make -C samples/native/desktop",
            "filename": "native-desktop.png",
        },
        "interop-jvm": {
            "label": "Interop Showcase (JVM: Native Screen + CMP)",
            "launch_mode": "gradle_jvm",
            "readiness_dir": os.path.join(workspace, "samples/showcase/interop/app/build/classes/kotlin/jvm/main"),
            "gradlew": os.path.join(workspace, "gradlew"),
            "cwd": workspace,
            "title_match": "Birch Interop Showcase",
            "startup_timeout": 45.0,
            "min_settle_seconds": 2.5,
            "build_hint": "JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21 ./gradlew :samples:showcase:interop:app:compileKotlinJvm",
            "filename": "interop-jvm.png",
        },
        "interop-gtk": {
            "label": "Interop Showcase C Host (GTK4)",
            "launch_mode": "binary",
            "binary": os.path.join(workspace, "samples/showcase/interop/gtk/c_host/build/birch-interop-gtk-host"),
            "cwd": workspace,
            "title_match": "Birch Interop Showcase",
            "build_hint": "make -C samples/showcase/interop/gtk/c_host",
            "filename": "interop-gtk.png",
        },
        "interop-raylib": {
            "label": "Interop Showcase C Host (raylib)",
            "launch_mode": "binary",
            "binary": os.path.join(workspace, "samples/showcase/interop/raylib/c_host/build/birch-interop-raylib-host"),
            "cwd": workspace,
            "title_match": "Birch Interop Showcase",
            "build_hint": "make -C samples/showcase/interop/raylib/c_host",
            "filename": "interop-raylib.png",
        },
    }


def is_target_built(spec):
    """Return True when the target's compiled binary or JVM classes exist on disk."""
    if spec.get("launch_mode") == "gradle_jvm":
        return os.path.isdir(spec["readiness_dir"]) and os.path.isfile(spec["gradlew"])
    binary = spec["binary"]
    return os.path.isfile(binary) and os.access(binary, os.X_OK)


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
            if lua_mode:
                # Match native 1x logical=pixel coordinates so XWayland and Wayland windows crop cleanly.
                hyprctl([
                    "eval",
                    f"hl.monitor({{output = {lua_str(headless['name'])}, mode = \"1920x1080@60\", position = \"auto\", scale = 1}})",
                ])
                time.sleep(0.15)
                headless = get_monitor_info(headless["name"])
            if prev_focused and not next((m.get("focused") for m in hyprctl_json(["monitors", "-j"]) if m["name"] == prev_focused), True):
                hypr_focus_monitor(prev_focused, lua_mode)
            return headless, prev_focused
        time.sleep(0.05)

    raise RuntimeError("Timed out waiting for Hyprland headless output creation")


def get_monitor_info(name):
    for mon in hyprctl_json(["monitors", "-j"]):
        if mon.get("name") == name:
            return mon
    raise RuntimeError(f"Headless monitor {name!r} disappeared")


def build_launch_command(spec):
    """Verify build artifacts exist and construct the shell launch string for Hyprland exec."""
    if spec.get("launch_mode") == "gradle_jvm":
        readiness_dir = os.path.abspath(spec["readiness_dir"])
        gradlew = os.path.abspath(spec["gradlew"])
        if not os.path.isdir(readiness_dir) or not os.path.isfile(gradlew):
            raise FileNotFoundError(
                f"Missing compiled JVM classes for {spec['label']}: {readiness_dir}\n"
                f"Build it first with: {spec['build_hint']}"
            )
        java_home = detect_java_home()
        env_parts = [f"-C {shlex.quote(spec['cwd'])}", "_JAVA_AWT_WM_NONREPARENTING=1"]
        if java_home:
            env_parts.append(f"JAVA_HOME={shlex.quote(java_home)}")
            env_parts.append(
                f"PATH={shlex.quote(os.path.join(java_home, 'bin') + ':' + os.environ.get('PATH', ''))}"
            )
        return (
            f"env {' '.join(env_parts)} "
            f"{shlex.quote(gradlew)} :samples:showcase:interop:app:runDesktop --quiet --console=plain"
        )

    abs_bin = os.path.abspath(spec["binary"])
    if not os.path.isfile(abs_bin) or not os.access(abs_bin, os.X_OK):
        raise FileNotFoundError(
            f"Missing executable for {spec['label']}: {abs_bin}\n"
            f"Build it first with: {spec['build_hint']}"
        )
    return f"env -C {shlex.quote(spec['cwd'])} {shlex.quote(abs_bin)}"


def matches_spec_window(client, spec):
    title = client.get("title") or ""
    win_class = client.get("class") or ""
    title_match = spec["title_match"]
    if title_match in title or title_match in win_class or "Birch " in title:
        return True
    if spec.get("launch_mode") == "gradle_jvm" and "MainKt" in win_class:
        return True
    return False


def capture_target(spec, headless_name, headless_ws, prev_focused, output_dir, settle_seconds, tracked, lua_mode):
    cmd_str = build_launch_command(spec)

    before_addrs = {c["address"] for c in hyprctl_json(["clients", "-j"])}
    hypr_exec(cmd_str, headless_ws, lua_mode)

    deadline = time.monotonic() + spec.get("startup_timeout", 12.0)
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
            addr_cand = c.get("address")
            if addr_cand and addr_cand not in moved_addrs and matches_spec_window(c, spec):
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
            if matches_spec_window(c, spec):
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

        time.sleep(max(settle_seconds, spec.get("min_settle_seconds", 0.0)))

        with tempfile.TemporaryDirectory(prefix="birch-shot-") as tmp_dir:
            last_stddev = 0.0
            for attempt in range(4):
                refreshed_clients = hyprctl_json(["clients", "-j"])
                live_client = next((c for c in refreshed_clients if c.get("address") == addr), None)
                if live_client is None:
                    raise RuntimeError(f"Window for {spec['label']} closed unexpectedly before screenshot capture")

                mon = get_monitor_info(headless_name)
                mx, my = float(mon.get("x", 0)), float(mon.get("y", 0))
                scale = float(mon.get("scale", 1.0))
                wx, wy = live_client["at"]
                ww, wh = live_client["size"]

                full_path = os.path.join(tmp_dir, f"output-{attempt}.png")
                run_cmd(["grim", "-o", headless_name, full_path], check=True, timeout=10)
                with Image.open(full_path) as full_img:
                    left = max(0, int(round((wx - mx) * scale)))
                    top = max(0, int(round((wy - my) * scale)))
                    right = min(full_img.width, int(round((wx - mx + ww) * scale)))
                    bottom = min(full_img.height, int(round((wy - my + wh) * scale)))
                    if right <= left + 20 or bottom <= top + 20:
                        if attempt < 3:
                            hypr_move_to_workspace(addr, headless_ws, lua_mode)
                            if prev_focused:
                                hypr_focus_monitor(prev_focused, lua_mode)
                            time.sleep(0.5)
                            continue
                        raise RuntimeError(
                            f"Invalid crop bounds {(left, top, right, bottom)} for {spec['label']} "
                            f"on {headless_name} ({full_img.width}x{full_img.height}, client at {wx},{wy} {ww}x{wh})"
                        )
                    crop = full_img.crop((left, top, right, bottom))
                    stat = ImageStat.Stat(crop.convert("RGB"))
                    max_stddev = max(stat.stddev)
                    last_stddev = max_stddev
                    if max_stddev > 2.0:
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
                if attempt < 3:
                    time.sleep(0.8)

            raise RuntimeError(
                f"Captured frame for {spec['label']} looks blank after retries (max channel stddev={last_stddev:.2f})"
            )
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
        help=(
            "Comma-separated targets: gtk,raylib,views-gtk,views-raylib,native,interop-jvm,interop-gtk,interop-raylib "
            "(default: gtk,raylib plus any built views-gtk, views-raylib, native, interop-jvm, interop-gtk, interop-raylib)"
        ),
    )
    parser.add_argument("--gtk-bin", default=None, help="Explicit path to built core GTK4 executable")
    parser.add_argument("--raylib-bin", default=None, help="Explicit path to built core raylib executable")
    parser.add_argument("--views-gtk-bin", default=None, help="Explicit path to built Views Showcase GTK4 executable")
    parser.add_argument("--views-raylib-bin", default=None, help="Explicit path to built Views Showcase raylib executable")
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
    specs = target_specs(
        workspace,
        args.build_type,
        args.gtk_bin,
        args.raylib_bin,
        args.views_gtk_bin,
        args.views_raylib_bin,
        args.native_bin,
    )

    if args.targets:
        selected = [t.strip() for t in args.targets.split(",") if t.strip()]
        unknown = [t for t in selected if t not in specs]
        if unknown:
            print(f"error: unknown target(s): {', '.join(unknown)} (expected: {', '.join(specs)})", file=sys.stderr)
            return 2
    else:
        selected = ["gtk", "raylib"]
        for opt_target in (
            "views-gtk",
            "views-raylib",
            "native",
            "interop-jvm",
            "interop-gtk",
            "interop-raylib",
        ):
            if is_target_built(specs[opt_target]):
                selected.append(opt_target)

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
