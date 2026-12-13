#!/usr/bin/env python3
"""Package built Birch desktop sample apps into self-contained portable archives
for Linux x64 (.tar.gz), macOS arm64 (.zip), and Windows x64 (.zip).
"""

from __future__ import annotations

import argparse
import collections
import datetime
import hashlib
import json
import os
import re
import shutil
import stat
import subprocess
import sys
import tarfile
import tempfile
import zipfile
from pathlib import Path
from typing import Any

ALL_TARGETS = ("birch-gtk", "views-gtk", "interop-gtk", "interop-jvm")

TARGET_METADATA: dict[str, dict[str, Any]] = {
    "birch-gtk": {
        "title": "Birch Core (GTK4)",
        "appSlug": "birch-core",
        "macAppName": "BirchCore",
        "bundleId": "dev.babananick.birch.sample.birchcore",
        "archiveStem": {
            "linux": "birch-core-linux-x64",
            "macos": "birch-core-macos-arm64",
            "windows": "birch-core-windows-x64",
        },
        "ext": {"linux": ".tar.gz", "macos": ".zip", "windows": ".zip"},
    },
    "views-gtk": {
        "title": "Views Showcase (GTK4)",
        "appSlug": "birch-views",
        "macAppName": "BirchViews",
        "bundleId": "dev.babananick.birch.sample.views",
        "archiveStem": {
            "linux": "birch-views-linux-x64",
            "macos": "birch-views-macos-arm64",
            "windows": "birch-views-windows-x64",
        },
        "ext": {"linux": ".tar.gz", "macos": ".zip", "windows": ".zip"},
    },
    "interop-gtk": {
        "title": "Interop Showcase C Host (GTK4)",
        "appSlug": "birch-interop-gtk",
        "macAppName": "BirchInteropGtk",
        "bundleId": "dev.babananick.birch.sample.interopgtk",
        "archiveStem": {
            "linux": "birch-interop-gtk-linux-x64",
            "macos": "birch-interop-gtk-macos-arm64",
            "windows": "birch-interop-gtk-windows-x64",
        },
        "ext": {"linux": ".tar.gz", "macos": ".zip", "windows": ".zip"},
    },
    "interop-jvm": {
        "title": "Interop Showcase (Desktop JVM)",
        "appSlug": "BirchInteropShowcase",
        "macAppName": "BirchInteropShowcase",
        "bundleId": "dev.babananick.birch.sample.interopjvm",
        "archiveStem": {
            "linux": "birch-interop-jvm-linux-x64",
            "macos": "birch-interop-jvm-macos-arm64",
            "windows": "birch-interop-jvm-windows-x64",
        },
        "ext": {"linux": ".tar.gz", "macos": ".zip", "windows": ".zip"},
    },
}

LINUX_SYSTEM_LIB_PREFIXES = (
    "ld-linux",
    "libc.so.",
    "libm.so.",
    "libdl.so.",
    "libpthread.so.",
    "librt.so.",
    "libresolv.so.",
    "libanl.so.",
    "libutil.so.",
    "libgcc_s.so.",
    "libstdc++.so.",
    "libgl",
    "libegl",
    "libglx",
    "libgldispatch",
    "libopengl",
    "libvulkan",
    "libdrm",
    "libgbm",
    "libx11",
    "libxcb",
    "libxext",
    "libxrender",
    "libxfixes",
    "libxi.so.",
    "libxrandr",
    "libxcursor",
    "libxdamage",
    "libxinerama",
    "libxcomposite",
    "libxau",
    "libxdmcp",
    "libwayland-",
    "libxkbcommon",
    "libfontconfig",
    "libfreetype",
    "libdbus-1",
    "libsystemd",
    "libexpat",
    "libz.so.",
    "libuuid",
    "libmount",
    "libblkid",
    "libselinux",
    "libnss",
    "libasound",
    "libpipewire",
    "libpulse",
    "libgmp",
    "libgpg-error",
    "libgcrypt",
)

LDD_LINE_RE = re.compile(r"^\s*([^\s=>]+)\s+=>\s+([^\s]+)\s+\(0x[0-9a-fA-F]+\)")
LDD_MISSING_RE = re.compile(r"^\s*([^\s=>]+)\s+=>\s+not found")
OBJDUMP_DLL_RE = re.compile(r"^\s*DLL Name:\s*(.+?)\s*$", re.IGNORECASE)
LOADERS_CACHE_MODULE_RE = re.compile(
    r'^"(?:[^"]*?[\\/])?([^"\\/]+\.(?:so|dll|dylib))"(\s*)$', re.IGNORECASE
)


def run_cmd(
    args: list[str],
    *,
    cwd: Path | str | None = None,
    env: dict[str, str] | None = None,
    check: bool = True,
) -> subprocess.CompletedProcess[str]:
    merged_env = os.environ.copy()
    if env:
        merged_env.update(env)
    res = subprocess.run(
        args,
        cwd=str(cwd) if cwd else None,
        env=merged_env,
        capture_output=True,
        text=True,
        check=False,
    )
    if check and res.returncode != 0:
        detail = (res.stderr or res.stdout or "").strip()
        raise RuntimeError(
            f"Command {args!r} exited with code {res.returncode}"
            + (f":\n{detail}" if detail else "")
        )
    return res


def git_value(workspace: Path, args: list[str]) -> str:
    try:
        res = run_cmd(["git", *args], cwd=workspace, check=False)
        if res.returncode == 0:
            return res.stdout.strip()
    except OSError:
        pass
    return ""


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        while True:
            chunk = fh.read(1024 * 1024)
            if not chunk:
                break
            h.update(chunk)
    return h.hexdigest()


def is_excluded_linux_lib(soname: str) -> bool:
    lower = os.path.basename(soname).lower()
    if lower.startswith("linux-vdso"):
        return True
    return any(lower.startswith(prefix) for prefix in LINUX_SYSTEM_LIB_PREFIXES)


def parse_ldd_output(output: str) -> tuple[dict[str, str], list[str]]:
    """Parse `ldd` stdout into ({soname: resolved_path}, [missing_sonames])."""
    resolved: dict[str, str] = {}
    missing: list[str] = []
    for line in output.splitlines():
        miss = LDD_MISSING_RE.match(line)
        if miss:
            missing.append(miss.group(1))
            continue
        match = LDD_LINE_RE.match(line)
        if match:
            soname, path = match.group(1), match.group(2)
            if path != "not" and os.path.isabs(path):
                resolved[soname] = path
    return resolved, missing


def parse_objdump_dlls(output: str) -> list[str]:
    """Parse `objdump -p` output and return imported DLL filenames."""
    dlls: list[str] = []
    seen: set[str] = set()
    for line in output.splitlines():
        match = OBJDUMP_DLL_RE.match(line)
        if match:
            dll_name = match.group(1).strip()
            key = dll_name.lower()
            if dll_name and key not in seen:
                seen.add(key)
                dlls.append(dll_name)
    return dlls


def parse_otool_load_commands(output: str) -> tuple[list[str], list[str]]:
    """Parse `otool -l` output into (loaded_dylibs, rpaths)."""
    dylibs: list[str] = []
    rpaths: list[str] = []
    current_cmd: str | None = None
    for raw_line in output.splitlines():
        line = raw_line.strip()
        if line.startswith("cmd "):
            current_cmd = line.split(None, 1)[1].strip()
            continue
        if current_cmd in {"LC_LOAD_DYLIB", "LC_LOAD_WEAK_DYLIB", "LC_REEXPORT_DYLIB"}:
            if line.startswith("name "):
                val = line[5:].split(" (offset ", 1)[0].strip()
                if val and val not in dylibs:
                    dylibs.append(val)
        elif current_cmd == "LC_RPATH":
            if line.startswith("path "):
                val = line[5:].split(" (offset ", 1)[0].strip()
                if val and val not in rpaths:
                    rpaths.append(val)
    return dylibs, rpaths


def parse_otool_l_deps(output: str, *, is_dylib: bool = False) -> list[str]:
    """Parse `otool -L` output into external dependency paths."""
    deps: list[str] = []
    lines = output.splitlines()
    start_idx = 2 if is_dylib else 1
    for line in lines[start_idx:]:
        stripped = line.strip()
        if not stripped:
            continue
        dep = stripped.split(" (compatibility version ", 1)[0].strip()
        if dep and dep not in deps:
            deps.append(dep)
    return deps


def normalize_loaders_cache(content: str, module_prefix: str) -> str:
    """Rewrite absolute gdk-pixbuf loader module paths to `<module_prefix>/<filename>`."""
    prefix = module_prefix.rstrip("/\\")
    out_lines: list[str] = []
    for line in content.splitlines():
        match = LOADERS_CACHE_MODULE_RE.match(line)
        if match:
            fname, suffix = match.group(1), match.group(2)
            out_lines.append(f'"{prefix}/{fname}"{suffix}')
        else:
            out_lines.append(line)
    return "\n".join(out_lines) + ("\n" if content.endswith("\n") else "")


def copy_icon_themes(share_root: Path, dest_share: Path) -> None:
    """Copy minimal icon themes (hicolor + Adwaita symbolic) if available."""
    icons_src = share_root / "icons"
    if not icons_src.is_dir():
        return
    icons_dst = dest_share / "icons"

    hicolor = icons_src / "hicolor"
    if (hicolor / "index.theme").is_file():
        (icons_dst / "hicolor").mkdir(parents=True, exist_ok=True)
        shutil.copy2(hicolor / "index.theme", icons_dst / "hicolor" / "index.theme")

    adwaita = icons_src / "Adwaita"
    if adwaita.is_dir():
        (icons_dst / "Adwaita").mkdir(parents=True, exist_ok=True)
        if (adwaita / "index.theme").is_file():
            shutil.copy2(adwaita / "index.theme", icons_dst / "Adwaita" / "index.theme")
        symbolic = adwaita / "symbolic"
        if symbolic.is_dir():
            shutil.copytree(symbolic, icons_dst / "Adwaita" / "symbolic", dirs_exist_ok=True)
        scalable = adwaita / "scalable"
        if not symbolic.is_dir() and scalable.is_dir():
            shutil.copytree(scalable, icons_dst / "Adwaita" / "scalable", dirs_exist_ok=True)


def copy_gschemas(share_root: Path, dest_share: Path) -> None:
    schemas_src = share_root / "glib-2.0" / "schemas"
    compiled = schemas_src / "gschemas.compiled"
    if not compiled.is_file():
        raise FileNotFoundError(f"Missing gschemas.compiled under {schemas_src}")
    schemas_dst = dest_share / "glib-2.0" / "schemas"
    schemas_dst.mkdir(parents=True, exist_ok=True)
    shutil.copy2(compiled, schemas_dst / "gschemas.compiled")


def pkg_config_var(pkg: str, var: str, pkg_config_bin: str = "pkg-config") -> str:
    try:
        res = run_cmd([pkg_config_bin, f"--variable={var}", pkg], check=False)
        if res.returncode == 0:
            return res.stdout.strip()
    except OSError:
        pass
    return ""


def source_binary_paths(workspace: Path, os_name: str, target_id: str, build_type: str) -> dict[str, Path]:
    exec_cfg = "releaseExecutable" if build_type == "release" else "debugExecutable"
    shared_cfg = "releaseShared" if build_type == "release" else "debugShared"
    if os_name == "linux":
        kn_target = "linuxX64"
        if target_id == "birch-gtk":
            return {"binary": workspace / f"samples/birch/gtk/build/bin/{kn_target}/{exec_cfg}/gtk.kexe"}
        if target_id == "views-gtk":
            return {"binary": workspace / f"samples/showcase/views/gtk/build/bin/{kn_target}/{exec_cfg}/gtk.kexe"}
        if target_id == "interop-gtk":
            return {
                "binary": workspace / "samples/showcase/interop/gtk/c_host/build/birch-interop-gtk-host",
                "sharedLib": workspace / f"samples/showcase/interop/gtk/build/bin/{kn_target}/{shared_cfg}/libbirch_interop_gtk.so",
            }
    elif os_name == "macos":
        kn_target = "macosArm64"
        if target_id == "birch-gtk":
            return {"binary": workspace / f"samples/birch/gtk/build/bin/{kn_target}/{exec_cfg}/gtk.kexe"}
        if target_id == "views-gtk":
            return {"binary": workspace / f"samples/showcase/views/gtk/build/bin/{kn_target}/{exec_cfg}/gtk.kexe"}
        if target_id == "interop-gtk":
            return {
                "binary": workspace / "samples/showcase/interop/gtk/c_host/build/birch-interop-gtk-host",
                "sharedLib": workspace / f"samples/showcase/interop/gtk/build/bin/{kn_target}/{shared_cfg}/libbirch_interop_gtk.dylib",
            }
    elif os_name == "windows":
        kn_target = "mingwX64"
        if target_id == "birch-gtk":
            return {"binary": workspace / f"samples/birch/gtk/build/bin/{kn_target}/{exec_cfg}/gtk.exe"}
        if target_id == "views-gtk":
            return {"binary": workspace / f"samples/showcase/views/gtk/build/bin/{kn_target}/{exec_cfg}/gtk.exe"}
        if target_id == "interop-gtk":
            return {
                "binary": workspace / "samples/showcase/interop/gtk/c_host/build/birch-interop-gtk-host.exe",
                "sharedLib": workspace / f"samples/showcase/interop/gtk/build/bin/{kn_target}/{shared_cfg}/birch_interop_gtk.dll",
            }
    if target_id == "interop-jvm":
        return {"jpackageInput": workspace / "samples/showcase/interop/app/build/jpackage-input"}
    raise ValueError(f"Unsupported target {target_id!r} for OS {os_name!r}")


def find_main_jar(jpackage_input: Path) -> str:
    preferred = jpackage_input / "app-jvm.jar"
    if preferred.is_file():
        return preferred.name
    candidates = sorted(p.name for p in jpackage_input.glob("app-*.jar"))
    if not candidates:
        candidates = sorted(p.name for p in jpackage_input.glob("*.jar"))
    if not candidates:
        raise FileNotFoundError(f"No JAR files found in {jpackage_input}")
    return candidates[0]


def find_jpackage_bin(java_home: str | None) -> str:
    exe_name = "jpackage.exe" if os.name == "nt" else "jpackage"
    if java_home:
        candidate = Path(java_home) / "bin" / exe_name
        if candidate.is_file():
            return str(candidate)
    found = shutil.which("jpackage")
    if found:
        return found
    raise FileNotFoundError("Could not locate `jpackage` in JAVA_HOME or PATH")


def make_tar_gz(source_dir: Path, dest_archive: Path) -> None:
    dest_archive.parent.mkdir(parents=True, exist_ok=True)
    with tarfile.open(dest_archive, "w:gz") as tf:
        tf.add(source_dir, arcname=source_dir.name)


def make_zip_dir(source_dir: Path, dest_archive: Path) -> None:
    dest_archive.parent.mkdir(parents=True, exist_ok=True)
    parent = source_dir.parent
    with zipfile.ZipFile(dest_archive, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for root, dirs, files in os.walk(source_dir):
            root_path = Path(root)
            if not dirs and not files:
                rel = root_path.relative_to(parent)
                zf.write(root_path, arcname=str(rel))
            for fname in files:
                fpath = root_path / fname
                rel = fpath.relative_to(parent)
                zf.write(fpath, arcname=str(rel))


def find_linux_gtk_runtime() -> tuple[Path, Path | None, Path | None]:
    glib_prefix = Path(pkg_config_var("glib-2.0", "prefix") or "/usr")
    share_root = glib_prefix / "share"
    if not (share_root / "glib-2.0" / "schemas" / "gschemas.compiled").is_file():
        for cand in (Path("/usr/share"), Path("/usr/local/share")):
            if (cand / "glib-2.0" / "schemas" / "gschemas.compiled").is_file():
                share_root = cand
                break

    loaders_dir: Path | None = None
    loaders_cache: Path | None = None
    mod_var = pkg_config_var("gdk-pixbuf-2.0", "gdk_pixbuf_moduledir")
    cache_var = pkg_config_var("gdk-pixbuf-2.0", "gdk_pixbuf_cache_file")
    if mod_var and Path(mod_var).is_dir():
        loaders_dir = Path(mod_var)
    if cache_var and Path(cache_var).is_file():
        loaders_cache = Path(cache_var)

    if loaders_dir is None:
        for cand in (
            Path("/usr/lib/x86_64-linux-gnu/gdk-pixbuf-2.0/2.10.0/loaders"),
            Path("/usr/lib64/gdk-pixbuf-2.0/2.10.0/loaders"),
            Path("/usr/lib/gdk-pixbuf-2.0/2.10.0/loaders"),
        ):
            if cand.is_dir():
                loaders_dir = cand
                break
    if loaders_cache is None and loaders_dir is not None:
        cand_cache = loaders_dir.parent / "loaders.cache"
        if cand_cache.is_file():
            loaders_cache = cand_cache

    return share_root, loaders_dir, loaders_cache


def package_linux_gtk(
    target_id: str,
    workspace: Path,
    out_dir: Path,
    build_type: str,
    stage_root: Path,
) -> Path:
    meta = TARGET_METADATA[target_id]
    stem = meta["archiveStem"]["linux"]
    app_slug = meta["appSlug"]
    paths = source_binary_paths(workspace, "linux", target_id, build_type)

    src_bin = paths["binary"]
    if not src_bin.is_file():
        raise FileNotFoundError(f"Missing Linux executable for {target_id}: {src_bin}")

    bundle_dir = stage_root / stem
    bin_dir = bundle_dir / "bin"
    lib_dir = bundle_dir / "lib"
    share_dir = bundle_dir / "share"
    loaders_dst = lib_dir / "gdk-pixbuf-2.0" / "2.10.0" / "loaders"
    (lib_dir / "gtk-4.0").mkdir(parents=True, exist_ok=True)
    bin_dir.mkdir(parents=True, exist_ok=True)
    loaders_dst.mkdir(parents=True, exist_ok=True)

    dst_bin = bin_dir / app_slug
    shutil.copy2(src_bin, dst_bin)
    dst_bin.chmod(0o755)

    seed_files: list[Path] = [src_bin]
    shared_lib = paths.get("sharedLib")
    if shared_lib is not None:
        if not shared_lib.is_file():
            raise FileNotFoundError(f"Missing Linux shared library for {target_id}: {shared_lib}")
        dst_shared = lib_dir / shared_lib.name
        shutil.copy2(shared_lib, dst_shared)
        dst_shared.chmod(0o755)
        seed_files.append(shared_lib)

    linux_share_root, loaders_dir, loaders_cache = find_linux_gtk_runtime()
    copy_gschemas(linux_share_root, share_dir)
    copy_icon_themes(linux_share_root, share_dir)

    if loaders_dir and loaders_dir.is_dir():
        for loader in sorted(loaders_dir.glob("*.so")):
            dst_loader = loaders_dst / loader.name
            shutil.copy2(loader, dst_loader)
            dst_loader.chmod(0o755)
            seed_files.append(loader)

    cache_in_text = ""
    if loaders_cache and loaders_cache.is_file():
        cache_in_text = normalize_loaders_cache(
            loaders_cache.read_text(encoding="utf-8"),
            "@BUNDLE_ROOT@/lib/gdk-pixbuf-2.0/2.10.0/loaders",
        )
    else:
        qloaders = shutil.which("gdk-pixbuf-query-loaders") or shutil.which("gdk-pixbuf-query-loaders-64")
        if qloaders and loaders_dir:
            res = run_cmd([qloaders, *[str(p) for p in sorted(loaders_dir.glob("*.so"))]], check=False)
            if res.returncode == 0 and res.stdout.strip():
                cache_in_text = normalize_loaders_cache(
                    res.stdout,
                    "@BUNDLE_ROOT@/lib/gdk-pixbuf-2.0/2.10.0/loaders",
                )
    if cache_in_text:
        (lib_dir / "gdk-pixbuf-2.0" / "2.10.0" / "loaders.cache.in").write_text(
            cache_in_text, encoding="utf-8"
        )

    # BFS over ldd dependencies.
    queue: collections.deque[Path] = collections.deque(seed_files)
    visited_bins: set[str] = set()
    copied_sonames: set[str] = {shared_lib.name} if shared_lib else set()

    ldd_env = {"LD_LIBRARY_PATH": str(shared_lib.parent)} if shared_lib else None
    while queue:
        current = queue.popleft()
        key = str(current.resolve())
        if key in visited_bins:
            continue
        visited_bins.add(key)

        res = run_cmd(["ldd", str(current)], env=ldd_env, check=False)
        if res.returncode != 0 and not res.stdout:
            continue
        resolved_map, _ = parse_ldd_output(res.stdout)
        for soname, resolved_path in resolved_map.items():
            if is_excluded_linux_lib(soname):
                continue
            target_name = os.path.basename(soname)
            if target_name in copied_sonames:
                continue
            real_dep = Path(resolved_path).resolve()
            if not real_dep.is_file():
                continue
            dst_dep = lib_dir / target_name
            shutil.copy2(real_dep, dst_dep)
            dst_dep.chmod(0o755)
            copied_sonames.add(target_name)
            queue.append(real_dep)

    patchelf = shutil.which("patchelf")
    if patchelf:
        run_cmd([patchelf, "--set-rpath", "$ORIGIN/../lib", str(dst_bin)], check=False)
        if shared_lib is not None:
            run_cmd([patchelf, "--set-rpath", "$ORIGIN", str(lib_dir / shared_lib.name)], check=False)

    launcher_script = f"""#!/bin/sh
set -eu
DIR="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
ESC_DIR=$(printf '%s' "$DIR" | sed 's/[&|\\\\]/\\\\&/g')
CACHE_DIR="${{XDG_CACHE_HOME:-${{HOME:-/tmp}}/.cache}}/birch-samples"
mkdir -p "$CACHE_DIR"
CACHE_FILE="$CACHE_DIR/{app_slug}-loaders.cache"
if [ -f "$DIR/lib/gdk-pixbuf-2.0/2.10.0/loaders.cache.in" ]; then
  sed "s|@BUNDLE_ROOT@|$ESC_DIR|g" "$DIR/lib/gdk-pixbuf-2.0/2.10.0/loaders.cache.in" > "$CACHE_FILE"
  export GDK_PIXBUF_MODULE_FILE="$CACHE_FILE"
fi
export LD_LIBRARY_PATH="$DIR/lib${{LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}}"
export GSETTINGS_SCHEMA_DIR="$DIR/share/glib-2.0/schemas"
export XDG_DATA_DIRS="$DIR/share:${{XDG_DATA_DIRS:-/usr/local/share:/usr/share}}"
export GTK_PATH="$DIR/lib/gtk-4.0"
exec "$DIR/bin/{app_slug}" "$@"
"""
    for launcher_name in ("run.sh", app_slug):
        lpath = bundle_dir / launcher_name
        lpath.write_text(launcher_script, encoding="utf-8")
        lpath.chmod(0o755)

    verify = run_cmd(["ldd", str(dst_bin)], env={"LD_LIBRARY_PATH": str(lib_dir)}, check=True)
    resolved_after, missing_after = parse_ldd_output(verify.stdout)
    if missing_after:
        raise RuntimeError(f"Missing Linux shared libs after bundling {target_id}: {missing_after}")
    gtk_path = resolved_after.get("libgtk-4.so.1", "")
    if not gtk_path.startswith(str(lib_dir)):
        raise RuntimeError(
            f"Expected libgtk-4.so.1 to resolve inside {lib_dir}, got {gtk_path!r}"
        )

    out_archive = out_dir / f"{stem}.tar.gz"
    make_tar_gz(bundle_dir, out_archive)
    return out_archive


def resolve_macos_dep(
    dep: str,
    owner_dir: Path,
    rpaths: list[str],
    extra_search_dirs: list[Path],
) -> Path | None:
    if dep.startswith(("/System/", "/usr/lib/")):
        return None
    if dep.startswith(("@executable_path/", "@loader_path/")):
        rel = dep.split("/", 1)[1]
        cand = owner_dir / rel
        if cand.exists():
            return cand.resolve()
        return None
    if dep.startswith("@rpath/"):
        rel = dep[len("@rpath/") :]
        for rpath in rpaths:
            if rpath.startswith(("@loader_path", "@executable_path")):
                suffix = rpath.split("/", 1)[1] if "/" in rpath else ""
                base = (owner_dir / suffix).resolve()
            else:
                base = Path(rpath)
            cand = base / rel
            if cand.exists():
                return cand.resolve()
        for base in extra_search_dirs:
            cand = base / rel
            if cand.exists():
                return cand.resolve()
        return None
    cand = Path(dep)
    if cand.exists():
        return cand.resolve()
    if not os.path.isabs(dep):
        dep_name = os.path.basename(dep)
        for base in (owner_dir, *extra_search_dirs):
            alt = base / dep_name
            if alt.exists():
                return alt.resolve()
    return None


def find_macos_gtk_runtime() -> tuple[Path, Path | None, Path | None, list[Path]]:
    candidate_prefixes: list[Path] = []
    seen_prefixes: set[str] = set()

    def add_prefix(raw: str | Path | None) -> None:
        if not raw:
            return
        p = Path(raw)
        key = str(p)
        if key not in seen_prefixes:
            seen_prefixes.add(key)
            candidate_prefixes.append(p)

    try:
        brew_res = run_cmd(["brew", "--prefix"], check=False)
        if brew_res.returncode == 0 and brew_res.stdout.strip():
            add_prefix(brew_res.stdout.strip())
    except OSError:
        pass

    for entry in os.environ.get("XDG_DATA_DIRS", "").split(":"):
        entry = entry.strip()
        if entry:
            p = Path(entry)
            add_prefix(p.parent if p.name == "share" else p)

    add_prefix("/opt/homebrew")
    add_prefix("/usr/local")
    add_prefix(pkg_config_var("glib-2.0", "prefix"))

    share_root: Path | None = None
    chosen_prefix: Path | None = None
    for prefix in candidate_prefixes:
        cand_share = prefix / "share"
        if (cand_share / "glib-2.0" / "schemas" / "gschemas.compiled").is_file():
            share_root = cand_share
            chosen_prefix = prefix
            break
    if share_root is None:
        fallback_prefix = next((p for p in candidate_prefixes if (p / "share").is_dir()), Path("/opt/homebrew"))
        share_root = fallback_prefix / "share"
        chosen_prefix = fallback_prefix

    loaders_dir: Path | None = None
    loaders_cache: Path | None = None
    for prefix in candidate_prefixes:
        cand_loaders = prefix / "lib" / "gdk-pixbuf-2.0" / "2.10.0" / "loaders"
        if loaders_dir is None and cand_loaders.is_dir():
            loaders_dir = cand_loaders
        cand_cache = prefix / "lib" / "gdk-pixbuf-2.0" / "2.10.0" / "loaders.cache"
        if loaders_cache is None and cand_cache.is_file():
            loaders_cache = cand_cache

    if loaders_dir is None:
        mod_var = pkg_config_var("gdk-pixbuf-2.0", "gdk_pixbuf_moduledir")
        if mod_var and Path(mod_var).is_dir():
            loaders_dir = Path(mod_var)
    if loaders_cache is None:
        cache_var = pkg_config_var("gdk-pixbuf-2.0", "gdk_pixbuf_cache_file")
        if cache_var and Path(cache_var).is_file():
            loaders_cache = Path(cache_var)

    lib_search_dirs = [
        p / "lib"
        for p in ([chosen_prefix, *candidate_prefixes] if chosen_prefix else candidate_prefixes)
        if (p / "lib").is_dir()
    ]
    return share_root, loaders_dir, loaders_cache, lib_search_dirs


def build_macos_launcher_source(app_name: str, app_slug: str) -> str:
    return f"""#define _DARWIN_C_SOURCE
#ifndef _XOPEN_SOURCE
#define _XOPEN_SOURCE 700
#endif
#include <limits.h>
#include <mach-o/dyld.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif

static void write_loaders_cache(const char *tmpl_path, const char *out_path, const char *bundle_root) {{
    FILE *in = fopen(tmpl_path, "rb");
    if (!in) return;
    FILE *out = fopen(out_path, "wb");
    if (!out) {{
        fclose(in);
        return;
    }}
    const char *marker = "@BUNDLE_ROOT@";
    const size_t marker_len = strlen(marker);
    char buf[8192];
    while (fgets(buf, sizeof(buf), in)) {{
        const char *cur = buf;
        const char *hit;
        while ((hit = strstr(cur, marker)) != NULL) {{
            fwrite(cur, 1, (size_t)(hit - cur), out);
            fputs(bundle_root, out);
            cur = hit + marker_len;
        }}
        fputs(cur, out);
    }}
    fclose(in);
    fclose(out);
}}

static int dirname_copy(const char *path, char *out, size_t out_size) {{
    const char *slash = strrchr(path, '/');
    if (!slash) return -1;
    size_t len = (size_t)(slash - path);
    if (len == 0) len = 1;
    if (len >= out_size) return -1;
    memcpy(out, path, len);
    out[len] = '\\0';
    return 0;
}}

int main(int argc, char **argv) {{
    (void)argc;
    uint32_t cap = PATH_MAX;
    char *raw_exe = malloc(cap);
    if (!raw_exe) return 1;
    if (_NSGetExecutablePath(raw_exe, &cap) != 0) {{
        char *bigger = realloc(raw_exe, cap);
        if (!bigger) {{
            free(raw_exe);
            return 1;
        }}
        raw_exe = bigger;
        if (_NSGetExecutablePath(raw_exe, &cap) != 0) {{
            free(raw_exe);
            return 1;
        }}
    }}

    char resolved_exe[PATH_MAX];
    if (!realpath(raw_exe, resolved_exe)) {{
        free(raw_exe);
        return 1;
    }}
    free(raw_exe);

    char macos_dir[PATH_MAX];
    char contents_dir[PATH_MAX];
    if (dirname_copy(resolved_exe, macos_dir, sizeof(macos_dir)) != 0 ||
        dirname_copy(macos_dir, contents_dir, sizeof(contents_dir)) != 0) {{
        return 1;
    }}

    char resources_dir[PATH_MAX + 64];
    char schemas_dir[PATH_MAX + 128];
    char share_dir[PATH_MAX + 96];
    char gtk_path[PATH_MAX + 96];
    char tmpl_path[PATH_MAX + 128];
    char target_bin[PATH_MAX + 128];

    if (snprintf(resources_dir, sizeof(resources_dir), "%s/Resources", contents_dir) >= (int)sizeof(resources_dir) ||
        snprintf(schemas_dir, sizeof(schemas_dir), "%s/share/glib-2.0/schemas", resources_dir) >= (int)sizeof(schemas_dir) ||
        snprintf(share_dir, sizeof(share_dir), "%s/share", resources_dir) >= (int)sizeof(share_dir) ||
        snprintf(gtk_path, sizeof(gtk_path), "%s/PlugIns/gtk-4.0", contents_dir) >= (int)sizeof(gtk_path) ||
        snprintf(tmpl_path, sizeof(tmpl_path), "%s/gdk-pixbuf-2.0/loaders.cache.in", resources_dir) >= (int)sizeof(tmpl_path) ||
        snprintf(target_bin, sizeof(target_bin), "%s/{app_name}-bin", macos_dir) >= (int)sizeof(target_bin)) {{
        return 1;
    }}

    const char *tmpdir_env = getenv("TMPDIR");
    char tmpdir[PATH_MAX];
    if (tmpdir_env && tmpdir_env[0]) {{
        snprintf(tmpdir, sizeof(tmpdir), "%s", tmpdir_env);
        size_t tlen = strlen(tmpdir);
        while (tlen > 1 && tmpdir[tlen - 1] == '/') {{
            tmpdir[--tlen] = '\\0';
        }}
    }} else {{
        snprintf(tmpdir, sizeof(tmpdir), "/tmp");
    }}

    char cache_file[PATH_MAX + 128];
    if (snprintf(cache_file, sizeof(cache_file), "%s/birch-samples-{app_slug}-loaders.cache", tmpdir) < (int)sizeof(cache_file) &&
        access(tmpl_path, R_OK) == 0) {{
        write_loaders_cache(tmpl_path, cache_file, contents_dir);
        setenv("GDK_PIXBUF_MODULE_FILE", cache_file, 1);
    }}

    setenv("GSETTINGS_SCHEMA_DIR", schemas_dir, 1);
    setenv("XDG_DATA_DIRS", share_dir, 1);
    setenv("GTK_PATH", gtk_path, 1);

    argv[0] = target_bin;
    execv(target_bin, argv);
    perror("execv");
    return 127;
}}
"""


def package_macos_gtk(
    target_id: str,
    workspace: Path,
    out_dir: Path,
    build_type: str,
    stage_root: Path,
) -> Path:
    meta = TARGET_METADATA[target_id]
    stem = meta["archiveStem"]["macos"]
    app_name = meta["macAppName"]
    app_slug = meta["appSlug"]
    bundle_id = meta["bundleId"]
    paths = source_binary_paths(workspace, "macos", target_id, build_type)

    src_bin = paths["binary"]
    if not src_bin.is_file():
        raise FileNotFoundError(f"Missing macOS executable for {target_id}: {src_bin}")

    app_dir = stage_root / f"{app_name}.app"
    contents_dir = app_dir / "Contents"
    macos_dir = contents_dir / "MacOS"
    frameworks_dir = contents_dir / "Frameworks"
    plugins_dir = contents_dir / "PlugIns"
    resources_dir = contents_dir / "Resources"
    share_dir = resources_dir / "share"
    loaders_dst = plugins_dir / "gdk-pixbuf-2.0" / "2.10.0" / "loaders"
    pixbuf_res_dir = resources_dir / "gdk-pixbuf-2.0"
    (plugins_dir / "gtk-4.0").mkdir(parents=True, exist_ok=True)
    macos_dir.mkdir(parents=True, exist_ok=True)
    frameworks_dir.mkdir(parents=True, exist_ok=True)
    loaders_dst.mkdir(parents=True, exist_ok=True)
    pixbuf_res_dir.mkdir(parents=True, exist_ok=True)

    real_bin = macos_dir / f"{app_name}-bin"
    shutil.copy2(src_bin, real_bin)
    real_bin.chmod(0o755)

    info_plist = f"""<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleExecutable</key>
  <string>{app_name}</string>
  <key>CFBundleIdentifier</key>
  <string>{bundle_id}</string>
  <key>CFBundleName</key>
  <string>{app_name}</string>
  <key>CFBundlePackageType</key>
  <string>APPL</string>
  <key>CFBundleShortVersionString</key>
  <string>1.0.0</string>
  <key>CFBundleVersion</key>
  <string>1.0.0</string>
  <key>LSMinimumSystemVersion</key>
  <string>12.0</string>
  <key>NSHighResolutionCapable</key>
  <true/>
</dict>
</plist>
"""
    (contents_dir / "Info.plist").write_text(info_plist, encoding="utf-8")

    launcher_src = stage_root / f"{app_name}_launcher.c"
    launcher_src.write_text(build_macos_launcher_source(app_name, app_slug), encoding="utf-8")
    wrapper_bin = macos_dir / app_name
    cc_bin = shutil.which("cc") or shutil.which("clang") or "cc"
    run_cmd([cc_bin, "-std=c11", "-O2", "-Wall", "-Wextra", str(launcher_src), "-o", str(wrapper_bin)], check=True)
    wrapper_bin.chmod(0o755)

    mac_share_root, loaders_dir, loaders_cache, extra_search_dirs = find_macos_gtk_runtime()
    copy_gschemas(mac_share_root, share_dir)
    copy_icon_themes(mac_share_root, share_dir)

    shared_lib = paths.get("sharedLib")
    seed_pairs: list[tuple[Path, Path, bool]] = [(src_bin, real_bin, False)]

    if shared_lib is not None:
        if not shared_lib.is_file():
            raise FileNotFoundError(f"Missing macOS shared library for {target_id}: {shared_lib}")
        extra_search_dirs.insert(0, shared_lib.parent)
        dst_shared = frameworks_dir / shared_lib.name
        shutil.copy2(shared_lib, dst_shared)
        dst_shared.chmod(0o755)
        seed_pairs.append((shared_lib, dst_shared, True))

    loader_bins: list[Path] = []
    if loaders_dir and loaders_dir.is_dir():
        for pat in ("*.so", "*.dylib"):
            for loader in sorted(loaders_dir.glob(pat)):
                dst_loader = loaders_dst / loader.name
                shutil.copy2(loader, dst_loader)
                dst_loader.chmod(0o755)
                seed_pairs.append((loader, dst_loader, True))
                loader_bins.append(dst_loader)

    if loaders_cache and loaders_cache.is_file():
        cache_in_text = normalize_loaders_cache(
            loaders_cache.read_text(encoding="utf-8"),
            "@BUNDLE_ROOT@/PlugIns/gdk-pixbuf-2.0/2.10.0/loaders",
        )
        (pixbuf_res_dir / "loaders.cache.in").write_text(cache_in_text, encoding="utf-8")

    # BFS copying all non-system dylibs into Contents/Frameworks/ and rewriting load paths.
    queue: collections.deque[tuple[Path, Path, bool]] = collections.deque(seed_pairs)
    processed_targets: set[Path] = set()
    bundled_dylibs: dict[str, Path] = {}
    if shared_lib is not None:
        bundled_dylibs[shared_lib.name] = frameworks_dir / shared_lib.name

    while queue:
        orig_src, staged_macho, is_lib = queue.popleft()
        if staged_macho in processed_targets:
            continue
        processed_targets.add(staged_macho)

        res = run_cmd(["otool", "-l", str(orig_src)], check=True)
        deps, orig_rpaths = parse_otool_load_commands(res.stdout)

        # Ensure target is writable for install_name_tool.
        staged_macho.chmod(staged_macho.stat().st_mode | stat.S_IWUSR)

        if is_lib and staged_macho.parent == frameworks_dir:
            run_cmd(["install_name_tool", "-id", f"@rpath/{staged_macho.name}", str(staged_macho)])

        for dep in deps:
            if dep.startswith(("/System/", "/usr/lib/")):
                continue
            dep_basename = os.path.basename(dep)
            resolved = resolve_macos_dep(dep, orig_src.parent, orig_rpaths, extra_search_dirs)
            if resolved is None:
                raise FileNotFoundError(f"Could not resolve macOS dependency {dep!r} from {orig_src}")
            if dep_basename not in bundled_dylibs:
                dst_dylib = frameworks_dir / dep_basename
                shutil.copy2(resolved, dst_dylib)
                dst_dylib.chmod(0o755)
                bundled_dylibs[dep_basename] = dst_dylib
                queue.append((resolved, dst_dylib, True))
            new_ref = f"@rpath/{dep_basename}"
            if dep != new_ref:
                run_cmd(["install_name_tool", "-change", dep, new_ref, str(staged_macho)])

        # Clean up external rpaths and add bundle-relative rpaths.
        staged_info = run_cmd(["otool", "-l", str(staged_macho)], check=True)
        _, current_rpaths = parse_otool_load_commands(staged_info.stdout)
        for rp in current_rpaths:
            if rp.startswith(("/opt/homebrew", "/usr/local", str(workspace))):
                run_cmd(["install_name_tool", "-delete_rpath", rp, str(staged_macho)], check=False)

        desired_rpaths = ["@executable_path/../Frameworks"]
        if staged_macho.parent == frameworks_dir:
            desired_rpaths.append("@loader_path")
        elif staged_macho.parent == loaders_dst:
            desired_rpaths.append("@loader_path/../../../../Frameworks")

        staged_info2 = run_cmd(["otool", "-l", str(staged_macho)], check=True)
        _, after_rpaths = parse_otool_load_commands(staged_info2.stdout)
        for rp in desired_rpaths:
            if rp not in after_rpaths:
                run_cmd(["install_name_tool", "-add_rpath", rp, str(staged_macho)], check=False)

    # Ad-hoc codesign inside-out.
    for loader in loader_bins:
        run_cmd(["codesign", "--force", "--sign", "-", str(loader)])
    for dylib in sorted(frameworks_dir.glob("*.dylib")):
        run_cmd(["codesign", "--force", "--sign", "-", str(dylib)])
    run_cmd(["codesign", "--force", "--sign", "-", str(real_bin)])
    run_cmd(["codesign", "--force", "--sign", "-", str(wrapper_bin)])
    run_cmd(["codesign", "--force", "--sign", "-", str(app_dir)])

    # Strict verification: zero external Homebrew/local paths and valid codesign.
    macho_files = [wrapper_bin, real_bin, *sorted(frameworks_dir.glob("*.dylib")), *loader_bins]
    for mf in macho_files:
        res_l = run_cmd(["otool", "-l", str(mf)], check=True)
        deps, rpaths = parse_otool_load_commands(res_l.stdout)
        for entry in deps + rpaths:
            if entry.startswith(("/opt/homebrew/", "/usr/local/", str(workspace))):
                raise RuntimeError(f"Unrelocated external path {entry!r} remains in {mf}")
    run_cmd(["codesign", "--verify", "--deep", "--strict", str(app_dir)], check=True)

    out_archive = out_dir / f"{stem}.zip"
    out_archive.parent.mkdir(parents=True, exist_ok=True)
    run_cmd(["ditto", "-c", "-k", "--sequesterRsrc", "--keepParent", str(app_dir), str(out_archive)])
    return out_archive


def detect_msys2_root(explicit: str = "") -> Path:
    """Resolve the MSYS2 UCRT64 prefix from CLI flag, environment, or default path."""
    candidates: list[str] = []
    if explicit.strip():
        candidates.append(explicit.strip())
    env_root = os.environ.get("MSYS2_ROOT", "").strip()
    if env_root:
        candidates.append(env_root)

    xdg_raw = os.environ.get("XDG_DATA_DIRS", "").strip()
    if xdg_raw:
        # Windows paths contain drive colons (e.g. D:\...); split on ';' first, or ':' only for POSIX paths.
        parts = xdg_raw.split(";") if ";" in xdg_raw or re.match(r"^[A-Za-z]:[\\/]", xdg_raw) else xdg_raw.split(":")
        for entry in parts:
            entry = entry.strip()
            if not entry:
                continue
            p = Path(entry)
            candidates.append(str(p.parent if p.name.lower() == "share" else p))

    pkg_cfg = os.environ.get("BIRCH_GTK_PKG_CONFIG", "").strip()
    if pkg_cfg:
        candidates.append(str(Path(pkg_cfg).parent.parent))

    candidates.append("C:/msys64/ucrt64")

    checked: list[str] = []
    for raw in candidates:
        cand = Path(raw)
        checked.append(str(cand))
        if (cand / "bin").is_dir():
            return cand

    raise FileNotFoundError(f"Could not locate MSYS2 UCRT64 root (checked: {checked})")


def build_msys2_bin_index(msys2_bin: Path) -> dict[str, Path]:
    index: dict[str, Path] = {}
    if not msys2_bin.is_dir():
        return index
    for entry in msys2_bin.iterdir():
        if entry.is_file() and entry.suffix.lower() == ".dll":
            index[entry.name.lower()] = entry
    return index


def package_windows_gtk(
    target_id: str,
    workspace: Path,
    out_dir: Path,
    build_type: str,
    stage_root: Path,
    msys2_root: Path,
) -> Path:
    meta = TARGET_METADATA[target_id]
    stem = meta["archiveStem"]["windows"]
    app_slug = meta["appSlug"]
    paths = source_binary_paths(workspace, "windows", target_id, build_type)

    src_bin = paths["binary"]
    if not src_bin.is_file():
        raise FileNotFoundError(f"Missing Windows executable for {target_id}: {src_bin}")

    msys2_bin = msys2_root / "bin"
    msys2_share = msys2_root / "share"
    loaders_src = msys2_root / "lib" / "gdk-pixbuf-2.0" / "2.10.0" / "loaders"
    loaders_cache_src = msys2_root / "lib" / "gdk-pixbuf-2.0" / "2.10.0" / "loaders.cache"

    dll_index = build_msys2_bin_index(msys2_bin)
    if not dll_index:
        raise FileNotFoundError(f"No MSYS2 DLLs found under {msys2_bin}")

    bundle_dir = stage_root / stem
    bin_dir = bundle_dir / "bin"
    share_dir = bundle_dir / "share"
    loaders_dst = bundle_dir / "lib" / "gdk-pixbuf-2.0" / "2.10.0" / "loaders"
    bin_dir.mkdir(parents=True, exist_ok=True)
    loaders_dst.mkdir(parents=True, exist_ok=True)

    dst_exe = bin_dir / f"{app_slug}.exe"
    shutil.copy2(src_bin, dst_exe)

    seed_files: list[Path] = [dst_exe]
    shared_lib = paths.get("sharedLib")
    if shared_lib is not None:
        if not shared_lib.is_file():
            raise FileNotFoundError(f"Missing Windows shared library for {target_id}: {shared_lib}")
        dst_shared = bin_dir / shared_lib.name
        shutil.copy2(shared_lib, dst_shared)
        seed_files.append(dst_shared)

    for helper_name in ("gspawn-win64-helper.exe", "gspawn-win64-helper-console.exe"):
        helper_src = msys2_bin / helper_name
        if helper_src.is_file():
            helper_dst = bin_dir / helper_name
            shutil.copy2(helper_src, helper_dst)
            seed_files.append(helper_dst)

    if loaders_src.is_dir():
        for loader in sorted(loaders_src.glob("*.dll")):
            dst_loader = loaders_dst / loader.name
            shutil.copy2(loader, dst_loader)
            seed_files.append(dst_loader)

    copy_gschemas(msys2_share, share_dir)
    copy_icon_themes(msys2_share, share_dir)

    if loaders_cache_src.is_file():
        norm_cache = normalize_loaders_cache(
            loaders_cache_src.read_text(encoding="utf-8"),
            "lib/gdk-pixbuf-2.0/2.10.0/loaders",
        )
        (bundle_dir / "lib" / "gdk-pixbuf-2.0" / "2.10.0" / "loaders.cache").write_text(
            norm_cache, encoding="utf-8"
        )

    preferred_objdump = msys2_bin / "objdump.exe"
    objdump_bin = str(preferred_objdump) if preferred_objdump.is_file() else (shutil.which("objdump") or "")
    if not objdump_bin:
        raise FileNotFoundError("Could not locate `objdump` for Windows PE dependency scanning")

    queue: collections.deque[Path] = collections.deque(seed_files)
    visited: set[Path] = set()
    copied_dlls: set[str] = {shared_lib.name.lower()} if shared_lib else set()

    while queue:
        current = queue.popleft()
        if current in visited:
            continue
        visited.add(current)
        res = run_cmd([objdump_bin, "-p", str(current)], check=True)
        for dll_name in parse_objdump_dlls(res.stdout):
            key = dll_name.lower()
            if key in copied_dlls:
                continue
            src_dll = dll_index.get(key)
            if src_dll is None:
                continue
            dst_dll = bin_dir / src_dll.name
            shutil.copy2(src_dll, dst_dll)
            copied_dlls.add(key)
            queue.append(dst_dll)

    cmd_launcher = (
        "@echo off\r\n"
        "setlocal\r\n"
        'set "ROOT=%~dp0"\r\n'
        'set "PATH=%ROOT%bin;%PATH%"\r\n'
        'set "GSETTINGS_SCHEMA_DIR=%ROOT%share\\glib-2.0\\schemas"\r\n'
        'set "GDK_PIXBUF_MODULE_FILE=%ROOT%lib\\gdk-pixbuf-2.0\\2.10.0\\loaders.cache"\r\n'
        'set "XDG_DATA_DIRS=%ROOT%share"\r\n'
        f'start "" /D "%ROOT%" "%ROOT%bin\\{app_slug}.exe" %*\r\n'
    )
    (bundle_dir / f"{app_slug}.cmd").write_bytes(cmd_launcher.encode("utf-8"))

    # Strict validation of bundled runtime files.
    required_checks = [
        dst_exe,
        bin_dir / "libgtk-4-1.dll",
        share_dir / "glib-2.0" / "schemas" / "gschemas.compiled",
        bundle_dir / "lib" / "gdk-pixbuf-2.0" / "2.10.0" / "loaders.cache",
    ]
    missing = [str(p) for p in required_checks if not p.is_file()]
    if missing:
        raise RuntimeError(f"Incomplete Windows GTK4 bundle for {target_id}, missing: {missing}")

    out_archive = out_dir / f"{stem}.zip"
    make_zip_dir(bundle_dir, out_archive)
    return out_archive


def package_interop_jvm(
    os_name: str,
    workspace: Path,
    out_dir: Path,
    stage_root: Path,
    java_home: str | None,
) -> Path:
    meta = TARGET_METADATA["interop-jvm"]
    stem = meta["archiveStem"][os_name]
    jpackage_input = source_binary_paths(workspace, os_name, "interop-jvm", "release")["jpackageInput"]
    if not jpackage_input.is_dir():
        raise FileNotFoundError(f"Missing jpackage input dir: {jpackage_input}")
    main_jar = find_main_jar(jpackage_input)
    jpackage_bin = find_jpackage_bin(java_home)

    dest_dir = stage_root / "jpackage-out"
    dest_dir.mkdir(parents=True, exist_ok=True)
    cmd = [
        jpackage_bin,
        "--type",
        "app-image",
        "--name",
        "BirchInteropShowcase",
        "--input",
        str(jpackage_input),
        "--main-jar",
        main_jar,
        "--main-class",
        "dev.babananick.birch.showcase.interop.desktop.MainKt",
        "--app-version",
        "1.0.0",
        "--dest",
        str(dest_dir),
    ]
    run_cmd(cmd, cwd=workspace, check=True)

    if os_name == "macos":
        app_bundle = dest_dir / "BirchInteropShowcase.app"
        if not app_bundle.is_dir():
            raise FileNotFoundError(f"jpackage did not produce {app_bundle}")
        run_cmd(["codesign", "--force", "--deep", "--sign", "-", str(app_bundle)], check=True)
        out_archive = out_dir / f"{stem}.zip"
        out_archive.parent.mkdir(parents=True, exist_ok=True)
        run_cmd(["ditto", "-c", "-k", "--sequesterRsrc", "--keepParent", str(app_bundle), str(out_archive)])
        return out_archive

    app_dir = dest_dir / "BirchInteropShowcase"
    if not app_dir.is_dir():
        raise FileNotFoundError(f"jpackage did not produce {app_dir}")
    if os_name == "linux":
        out_archive = out_dir / f"{stem}.tar.gz"
        make_tar_gz(app_dir, out_archive)
        return out_archive

    out_archive = out_dir / f"{stem}.zip"
    make_zip_dir(app_dir, out_archive)
    return out_archive


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--os", required=True, choices=["linux", "macos", "windows"], help="Target host OS")
    parser.add_argument("--workspace", default=os.getcwd(), help="Birch repository root")
    parser.add_argument("--out", required=True, help="Output directory for archives and result.json")
    parser.add_argument(
        "--targets",
        default=",".join(ALL_TARGETS),
        help="Comma-separated desktop targets to package (birch-gtk,views-gtk,interop-gtk,interop-jvm)",
    )
    parser.add_argument(
        "--build-type",
        default="release",
        choices=["release", "debug"],
        help="Kotlin/Native build flavor (default: release)",
    )
    parser.add_argument(
        "--msys2-root",
        default="",
        help="MSYS2 UCRT64 prefix on Windows (auto-detected from MSYS2_ROOT, XDG_DATA_DIRS, BIRCH_GTK_PKG_CONFIG, or C:/msys64/ucrt64)",
    )
    parser.add_argument(
        "--java-home",
        default=os.environ.get("JAVA_HOME", ""),
        help="JAVA_HOME containing jpackage (default: $JAVA_HOME)",
    )
    parser.add_argument("--commit", default="", help="Optional full commit SHA")
    parser.add_argument("--commit-short", default="", help="Optional short commit SHA")
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    workspace = Path(args.workspace).resolve()
    out_dir = Path(args.out).resolve()
    out_dir.mkdir(parents=True, exist_ok=True)

    requested = [t.strip() for t in args.targets.split(",") if t.strip()]
    for t in requested:
        if t not in TARGET_METADATA:
            raise ValueError(f"Unknown desktop target {t!r}; expected one of {list(ALL_TARGETS)}")

    commit = args.commit.strip() or git_value(workspace, ["rev-parse", "HEAD"])
    commit_short = args.commit_short.strip() or (commit[:7] if commit else git_value(workspace, ["rev-parse", "--short", "HEAD"]))

    items: list[dict[str, Any]] = []
    with tempfile.TemporaryDirectory(prefix="birch-pkg-") as tmp_str:
        tmp_dir = Path(tmp_str).resolve()
        for target_id in requested:
            target_stage = tmp_dir / target_id
            target_stage.mkdir(parents=True, exist_ok=True)
            if target_id == "interop-jvm":
                archive_path = package_interop_jvm(
                    args.os,
                    workspace,
                    out_dir,
                    target_stage,
                    args.java_home.strip() or None,
                )
            elif args.os == "linux":
                archive_path = package_linux_gtk(target_id, workspace, out_dir, args.build_type, target_stage)
            elif args.os == "macos":
                archive_path = package_macos_gtk(target_id, workspace, out_dir, args.build_type, target_stage)
            else:
                archive_path = package_windows_gtk(
                    target_id,
                    workspace,
                    out_dir,
                    args.build_type,
                    target_stage,
                    detect_msys2_root(args.msys2_root),
                )

            now = datetime.datetime.now(datetime.timezone.utc)
            stat_res = archive_path.stat()
            items.append(
                {
                    "id": target_id,
                    "title": TARGET_METADATA[target_id]["title"],
                    "filename": archive_path.name,
                    "sizeBytes": stat_res.st_size,
                    "sha256": sha256_file(archive_path),
                    "builtAt": now.strftime("%Y-%m-%d %H:%M:%S UTC"),
                    "builtAtEpoch": int(now.timestamp()),
                    "commit": commit,
                    "commitShort": commit_short,
                }
            )

    now = datetime.datetime.now(datetime.timezone.utc)
    result = {
        "os": args.os,
        "commit": commit,
        "commitShort": commit_short,
        "builtAt": now.strftime("%Y-%m-%d %H:%M:%S UTC"),
        "builtAtEpoch": int(now.timestamp()),
        "items": items,
    }
    (out_dir / "result.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(result, indent=2))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:
        print(f"error: {exc}", file=sys.stderr)
        sys.exit(1)
