#!/usr/bin/env python3
"""Package built Birch desktop sample apps into single-file self-contained binaries
for Linux x64 (ELF executable), macOS arm64 (.dmg), and Windows x64 (.exe).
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
import struct
import subprocess
import sys
import tarfile
import tempfile
import time
import zipfile
import zlib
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
        "ext": {"linux": "", "macos": ".dmg", "windows": ".exe"},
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
        "ext": {"linux": "", "macos": ".dmg", "windows": ".exe"},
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
        "ext": {"linux": "", "macos": ".dmg", "windows": ".exe"},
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
        "ext": {"linux": "", "macos": ".dmg", "windows": ".exe"},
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


SFX_MAGIC = b"BIRCHSFX"
SFX_TRAILER_FMT = "<8sQQ"


def _c_escape(text: str) -> str:
    return text.replace("\\", "\\\\").replace('"', '\\"')


def pack_sfx_payload(source_dir: Path, payload_path: Path) -> tuple[int, str]:
    """Serialize `source_dir` into a zlib-compressed SFX payload stream.

    Returns (payload_size_bytes, cache_key_16_hex).
    """
    payload_path.parent.mkdir(parents=True, exist_ok=True)
    comp = zlib.compressobj(level=6, method=zlib.DEFLATED, wbits=zlib.MAX_WBITS)
    hasher = hashlib.sha256()
    total_written = 0

    with payload_path.open("wb") as out_fh:
        def write_compressed(raw: bytes) -> None:
            nonlocal total_written
            if not raw:
                return
            chunk = comp.compress(raw)
            if chunk:
                out_fh.write(chunk)
                hasher.update(chunk)
                total_written += len(chunk)

        for root_str, dirnames, filenames in os.walk(source_dir, followlinks=False):
            root_path = Path(root_str)
            real_dirs: list[str] = []
            symlinks: list[str] = []
            for dname in sorted(dirnames):
                if (root_path / dname).is_symlink():
                    symlinks.append(dname)
                else:
                    real_dirs.append(dname)
            dirnames[:] = real_dirs

            rel_root = root_path.relative_to(source_dir)
            if rel_root != Path("."):
                rel_bytes = rel_root.as_posix().encode("utf-8")
                mode = stat.S_IMODE(root_path.lstat().st_mode) or 0o755
                write_compressed(struct.pack("<BII", ord("D"), mode, len(rel_bytes)))
                write_compressed(rel_bytes)

            entries: list[str] = sorted({*symlinks, *filenames})
            for name in entries:
                entry = root_path / name
                rel_bytes = entry.relative_to(source_dir).as_posix().encode("utf-8")
                if entry.is_symlink():
                    target_bytes = os.readlink(entry).encode("utf-8")
                    write_compressed(
                        struct.pack("<BII", ord("L"), len(rel_bytes), len(target_bytes))
                    )
                    write_compressed(rel_bytes)
                    write_compressed(target_bytes)
                elif entry.is_file():
                    st = entry.lstat()
                    mode = stat.S_IMODE(st.st_mode) or 0o644
                    write_compressed(
                        struct.pack("<BIIQ", ord("F"), mode, len(rel_bytes), st.st_size)
                    )
                    write_compressed(rel_bytes)
                    remaining = st.st_size
                    with entry.open("rb") as in_fh:
                        while True:
                            buf = in_fh.read(65536)
                            if not buf:
                                break
                            remaining -= len(buf)
                            write_compressed(buf)
                    if remaining != 0:
                        raise RuntimeError(f"Size changed while packing {entry}: delta={remaining}")

        write_compressed(b"E")
        tail = comp.flush(zlib.Z_FINISH)
        if tail:
            out_fh.write(tail)
            hasher.update(tail)
            total_written += len(tail)

    return total_written, hasher.hexdigest()[:16]


def assemble_sfx_binary(stub_exe: Path, payload_path: Path, out_exe: Path) -> None:
    """Append `payload_path` and 24-byte BIRCHSFX trailer to `stub_exe`."""
    out_exe.parent.mkdir(parents=True, exist_ok=True)
    tmp_out = out_exe.parent / f".tmp-{out_exe.name}-{os.getpid()}"
    payload_offset = stub_exe.stat().st_size
    payload_size = payload_path.stat().st_size
    trailer = struct.pack(SFX_TRAILER_FMT, SFX_MAGIC, payload_offset, payload_size)

    try:
        with tmp_out.open("wb") as out_fh:
            with stub_exe.open("rb") as stub_fh:
                shutil.copyfileobj(stub_fh, out_fh, length=1024 * 1024)
            with payload_path.open("rb") as pay_fh:
                shutil.copyfileobj(pay_fh, out_fh, length=1024 * 1024)
            out_fh.write(trailer)
        os.replace(tmp_out, out_exe)
    except Exception:
        tmp_out.unlink(missing_ok=True)
        raise


def find_linux_static_zlib(cc_bin: str) -> str:
    """Return path to `libz.a` when installed (Ubuntu zlib1g-dev), else `-lz`."""
    candidates: list[Path] = []
    res = run_cmd([cc_bin, "-print-file-name=libz.a"], check=False)
    printed = res.stdout.strip()
    if printed and printed != "libz.a":
        candidates.append(Path(printed))
    candidates.extend(
        [
            Path("/usr/lib/x86_64-linux-gnu/libz.a"),
            Path("/usr/lib64/libz.a"),
            Path("/usr/lib/libz.a"),
            Path("/usr/local/lib/libz.a"),
        ]
    )
    for cand in candidates:
        if cand.is_file():
            return str(cand.resolve())
    return "-lz"


def build_linux_sfx_source(cache_subdir: str, entry_rel: str) -> str:
    esc_subdir = _c_escape(cache_subdir)
    esc_entry = _c_escape(entry_rel)
    return f"""#define _FILE_OFFSET_BITS 64
#ifndef _XOPEN_SOURCE
#define _XOPEN_SOURCE 700
#endif
#include <dirent.h>
#include <errno.h>
#include <limits.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <unistd.h>
#include <zlib.h>

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif

#define BIRCH_CACHE_SUBDIR "{esc_subdir}"
#define BIRCH_ENTRY_REL "{esc_entry}"

typedef struct {{
    FILE *fp;
    uint64_t remaining;
    z_stream zs;
    uint8_t in_buf[65536];
    uint8_t out_buf[65536];
    size_t out_pos;
    size_t out_len;
    int stream_ended;
}} ZReader;

static uint32_t read_le32(const uint8_t *b) {{
    return ((uint32_t)b[0]) |
           ((uint32_t)b[1] << 8) |
           ((uint32_t)b[2] << 16) |
           ((uint32_t)b[3] << 24);
}}

static uint64_t read_le64(const uint8_t *b) {{
    return ((uint64_t)read_le32(b)) | ((uint64_t)read_le32(b + 4) << 32);
}}

static int valid_rel_path(const char *rel) {{
    if (!rel || !rel[0] || rel[0] == '/') return 0;
    const char *p = rel;
    while (*p) {{
        if (p[0] == '.' && p[1] == '.' && (p[2] == '\\0' || p[2] == '/')) return 0;
        const char *slash = strchr(p, '/');
        if (!slash) break;
        p = slash + 1;
    }}
    return 1;
}}

static int mkdir_p(const char *path, mode_t mode) {{
    char buf[PATH_MAX * 2];
    size_t len = strlen(path);
    if (len == 0 || len >= sizeof(buf)) return -1;
    memcpy(buf, path, len + 1);
    for (size_t i = 1; i < len; ++i) {{
        if (buf[i] == '/') {{
            buf[i] = '\\0';
            if (mkdir(buf, 0755) != 0 && errno != EEXIST) return -1;
            buf[i] = '/';
        }}
    }}
    if (mkdir(buf, mode) != 0 && errno != EEXIST) return -1;
    return 0;
}}

static int mkdir_parent(const char *file_path) {{
    char buf[PATH_MAX * 2];
    size_t len = strlen(file_path);
    if (len >= sizeof(buf)) return -1;
    memcpy(buf, file_path, len + 1);
    char *slash = strrchr(buf, '/');
    if (!slash || slash == buf) return 0;
    *slash = '\\0';
    return mkdir_p(buf, 0755);
}}

static void rm_rf(const char *path) {{
    struct stat st;
    if (lstat(path, &st) != 0) return;
    if (S_ISDIR(st.st_mode)) {{
        DIR *dir = opendir(path);
        if (dir) {{
            struct dirent *ent;
            while ((ent = readdir(dir)) != NULL) {{
                if (strcmp(ent->d_name, ".") == 0 || strcmp(ent->d_name, "..") == 0) continue;
                char child[PATH_MAX * 2];
                if (snprintf(child, sizeof(child), "%s/%s", path, ent->d_name) < (int)sizeof(child)) {{
                    rm_rf(child);
                }}
            }}
            closedir(dir);
        }}
        rmdir(path);
    }} else {{
        unlink(path);
    }}
}}

static int zreader_init(ZReader *zr, FILE *fp, uint64_t payload_size) {{
    memset(zr, 0, sizeof(*zr));
    zr->fp = fp;
    zr->remaining = payload_size;
    return inflateInit(&zr->zs) == Z_OK ? 0 : -1;
}}

static int zreader_read(ZReader *zr, void *dst, size_t n) {{
    uint8_t *out = (uint8_t *)dst;
    size_t left = n;
    while (left > 0) {{
        while (zr->out_pos == zr->out_len) {{
            if (zr->stream_ended) return -1;
            if (zr->zs.avail_in == 0 && zr->remaining > 0) {{
                size_t want = zr->remaining < sizeof(zr->in_buf)
                    ? (size_t)zr->remaining
                    : sizeof(zr->in_buf);
                size_t got = fread(zr->in_buf, 1, want, zr->fp);
                if (got == 0) return -1;
                zr->remaining -= got;
                zr->zs.next_in = zr->in_buf;
                zr->zs.avail_in = (uInt)got;
            }}
            zr->zs.next_out = zr->out_buf;
            zr->zs.avail_out = sizeof(zr->out_buf);
            int ret = inflate(&zr->zs, Z_NO_FLUSH);
            zr->out_pos = 0;
            zr->out_len = sizeof(zr->out_buf) - zr->zs.avail_out;
            if (ret == Z_STREAM_END) {{
                zr->stream_ended = 1;
                if (zr->out_len == 0) return -1;
            }} else if (ret != Z_OK) {{
                return -1;
            }} else if (zr->out_len == 0 && zr->zs.avail_in == 0 && zr->remaining == 0) {{
                return -1;
            }}
        }}
        size_t avail = zr->out_len - zr->out_pos;
        size_t take = left < avail ? left : avail;
        memcpy(out, zr->out_buf + zr->out_pos, take);
        zr->out_pos += take;
        out += take;
        left -= take;
    }}
    return 0;
}}

static int extract_payload(const char *self_exe, const char *dest_dir) {{
    FILE *fp = fopen(self_exe, "rb");
    if (!fp) {{
        perror("fopen(self)");
        return -1;
    }}
    if (fseeko(fp, 0, SEEK_END) != 0) {{
        fclose(fp);
        return -1;
    }}
    off_t end_off = ftello(fp);
    if (end_off < 24) {{
        fprintf(stderr, "Birch SFX: invalid binary size\\n");
        fclose(fp);
        return -1;
    }}
    uint64_t total_size = (uint64_t)end_off;
    if (fseeko(fp, (off_t)(total_size - 24), SEEK_SET) != 0) {{
        fclose(fp);
        return -1;
    }}
    uint8_t trailer[24];
    if (fread(trailer, 1, sizeof(trailer), fp) != sizeof(trailer) ||
        memcmp(trailer, "BIRCHSFX", 8) != 0) {{
        fprintf(stderr, "Birch SFX: missing payload trailer\\n");
        fclose(fp);
        return -1;
    }}
    uint64_t payload_offset = read_le64(trailer + 8);
    uint64_t payload_size = read_le64(trailer + 16);
    if (payload_offset > total_size || payload_size > total_size - payload_offset ||
        payload_offset + payload_size + 24 != total_size) {{
        fprintf(stderr, "Birch SFX: corrupt payload bounds\\n");
        fclose(fp);
        return -1;
    }}
    if (fseeko(fp, (off_t)payload_offset, SEEK_SET) != 0) {{
        fclose(fp);
        return -1;
    }}

    ZReader zr;
    if (zreader_init(&zr, fp, payload_size) != 0) {{
        fprintf(stderr, "Birch SFX: inflateInit failed\\n");
        fclose(fp);
        return -1;
    }}

    if (mkdir_p(dest_dir, 0755) != 0) {{
        perror("mkdir(dest)");
        inflateEnd(&zr.zs);
        fclose(fp);
        return -1;
    }}

    int ok = 0;
    for (;;) {{
        uint8_t kind = 0;
        if (zreader_read(&zr, &kind, 1) != 0) goto cleanup;
        if (kind == 'E') {{
            ok = 1;
            break;
        }}
        if (kind == 'D') {{
            uint8_t hdr[8];
            char rel[4096];
            char full[PATH_MAX * 2];
            if (zreader_read(&zr, hdr, sizeof(hdr)) != 0) goto cleanup;
            uint32_t mode = read_le32(hdr);
            uint32_t path_len = read_le32(hdr + 4);
            if (path_len == 0 || path_len >= sizeof(rel)) goto cleanup;
            if (zreader_read(&zr, rel, path_len) != 0) goto cleanup;
            rel[path_len] = '\\0';
            if (!valid_rel_path(rel)) goto cleanup;
            if (snprintf(full, sizeof(full), "%s/%s", dest_dir, rel) >= (int)sizeof(full)) goto cleanup;
            if (mkdir_p(full, (mode_t)(mode ? mode : 0755)) != 0) goto cleanup;
        }} else if (kind == 'L') {{
            uint8_t hdr[8];
            char rel[4096];
            char target[4096];
            char full[PATH_MAX * 2];
            if (zreader_read(&zr, hdr, sizeof(hdr)) != 0) goto cleanup;
            uint32_t path_len = read_le32(hdr);
            uint32_t target_len = read_le32(hdr + 4);
            if (path_len == 0 || path_len >= sizeof(rel) || target_len == 0 || target_len >= sizeof(target)) goto cleanup;
            if (zreader_read(&zr, rel, path_len) != 0) goto cleanup;
            rel[path_len] = '\\0';
            if (zreader_read(&zr, target, target_len) != 0) goto cleanup;
            target[target_len] = '\\0';
            if (!valid_rel_path(rel)) goto cleanup;
            if (snprintf(full, sizeof(full), "%s/%s", dest_dir, rel) >= (int)sizeof(full)) goto cleanup;
            if (mkdir_parent(full) != 0) goto cleanup;
            unlink(full);
            if (symlink(target, full) != 0) goto cleanup;
        }} else if (kind == 'F') {{
            uint8_t hdr[16];
            char rel[4096];
            char full[PATH_MAX * 2];
            if (zreader_read(&zr, hdr, sizeof(hdr)) != 0) goto cleanup;
            uint32_t mode = read_le32(hdr);
            uint32_t path_len = read_le32(hdr + 4);
            uint64_t fsize = read_le64(hdr + 8);
            if (path_len == 0 || path_len >= sizeof(rel)) goto cleanup;
            if (zreader_read(&zr, rel, path_len) != 0) goto cleanup;
            rel[path_len] = '\\0';
            if (!valid_rel_path(rel)) goto cleanup;
            if (snprintf(full, sizeof(full), "%s/%s", dest_dir, rel) >= (int)sizeof(full)) goto cleanup;
            if (mkdir_parent(full) != 0) goto cleanup;
            FILE *out = fopen(full, "wb");
            if (!out) goto cleanup;
            uint8_t chunk[65536];
            uint64_t rem = fsize;
            while (rem > 0) {{
                size_t want = rem < sizeof(chunk) ? (size_t)rem : sizeof(chunk);
                if (zreader_read(&zr, chunk, want) != 0) {{
                    fclose(out);
                    goto cleanup;
                }}
                if (fwrite(chunk, 1, want, out) != want) {{
                    fclose(out);
                    goto cleanup;
                }}
                rem -= want;
            }}
            fclose(out);
            chmod(full, (mode_t)(mode ? mode : 0644));
        }} else {{
            goto cleanup;
        }}
    }}

cleanup:
    inflateEnd(&zr.zs);
    fclose(fp);
    return ok ? 0 : -1;
}}

int main(int argc, char **argv) {{
    (void)argc;
    char self_exe[PATH_MAX];
    ssize_t slen = readlink("/proc/self/exe", self_exe, sizeof(self_exe) - 1);
    if (slen <= 0) {{
        perror("readlink(/proc/self/exe)");
        return 1;
    }}
    self_exe[slen] = '\\0';

    char cache_base[PATH_MAX];
    const char *xdg_cache = getenv("XDG_CACHE_HOME");
    if (xdg_cache && xdg_cache[0]) {{
        if (snprintf(cache_base, sizeof(cache_base), "%s/birch-samples", xdg_cache) >= (int)sizeof(cache_base)) return 1;
    }} else {{
        const char *home = getenv("HOME");
        const char *base_home = (home && home[0]) ? home : "/tmp";
        if (snprintf(cache_base, sizeof(cache_base), "%s/.cache/birch-samples", base_home) >= (int)sizeof(cache_base)) return 1;
    }}

    char cache_dir[PATH_MAX + 128];
    char ready_file[PATH_MAX + 192];
    if (snprintf(cache_dir, sizeof(cache_dir), "%s/%s", cache_base, BIRCH_CACHE_SUBDIR) >= (int)sizeof(cache_dir) ||
        snprintf(ready_file, sizeof(ready_file), "%s/.ready", cache_dir) >= (int)sizeof(ready_file)) {{
        return 1;
    }}

    if (access(ready_file, F_OK) != 0) {{
        if (mkdir_p(cache_base, 0755) != 0) {{
            perror("mkdir(cache_base)");
            return 1;
        }}
        char tmp_dir[PATH_MAX + 192];
        char tmp_ready[PATH_MAX + 256];
        if (snprintf(tmp_dir, sizeof(tmp_dir), "%s.tmp-%ld", cache_dir, (long)getpid()) >= (int)sizeof(tmp_dir) ||
            snprintf(tmp_ready, sizeof(tmp_ready), "%s/.ready", tmp_dir) >= (int)sizeof(tmp_ready)) {{
            return 1;
        }}
        rm_rf(tmp_dir);
        if (extract_payload(self_exe, tmp_dir) != 0) {{
            rm_rf(tmp_dir);
            fprintf(stderr, "Birch SFX: failed to extract bundle\\n");
            return 1;
        }}
        FILE *rf = fopen(tmp_ready, "wb");
        if (!rf) {{
            rm_rf(tmp_dir);
            return 1;
        }}
        fputs("ok\\n", rf);
        fclose(rf);

        if (rename(tmp_dir, cache_dir) != 0) {{
            if (access(ready_file, F_OK) == 0) {{
                rm_rf(tmp_dir);
            }} else {{
                rm_rf(cache_dir);
                if (rename(tmp_dir, cache_dir) != 0) {{
                    if (access(ready_file, F_OK) != 0) {{
                        rm_rf(tmp_dir);
                        perror("rename(cache_dir)");
                        return 1;
                    }}
                    rm_rf(tmp_dir);
                }}
            }}
        }}
    }}

    char target_exec[PATH_MAX + 256];
    if (snprintf(target_exec, sizeof(target_exec), "%s/%s", cache_dir, BIRCH_ENTRY_REL) >= (int)sizeof(target_exec)) {{
        return 1;
    }}
    argv[0] = target_exec;
    execv(target_exec, argv);
    perror("execv");
    return 127;
}}
"""


def build_windows_sfx_source(cache_subdir: str, entry_rel: str, *, is_gtk_bundle: bool) -> str:
    esc_subdir = _c_escape(cache_subdir)
    esc_entry = _c_escape(entry_rel.replace("/", "\\"))
    gtk_flag = 1 if is_gtk_bundle else 0
    return f"""#define WIN32_LEAN_AND_MEAN
#define UNICODE
#define _UNICODE
#include <windows.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <wchar.h>
#include <zlib.h>

#define BIRCH_CACHE_SUBDIR "{esc_subdir}"
#define BIRCH_ENTRY_REL "{esc_entry}"
#define BIRCH_GTK_BUNDLE {gtk_flag}
#define WBUF_CAP 4096

typedef struct {{
    FILE *fp;
    uint64_t remaining;
    z_stream zs;
    uint8_t in_buf[65536];
    uint8_t out_buf[65536];
    size_t out_pos;
    size_t out_len;
    int stream_ended;
}} ZReader;

static uint32_t read_le32(const uint8_t *b) {{
    return ((uint32_t)b[0]) |
           ((uint32_t)b[1] << 8) |
           ((uint32_t)b[2] << 16) |
           ((uint32_t)b[3] << 24);
}}

static uint64_t read_le64(const uint8_t *b) {{
    return ((uint64_t)read_le32(b)) | ((uint64_t)read_le32(b + 4) << 32);
}}

static void show_error(const wchar_t *msg) {{
    MessageBoxW(NULL, msg, L"Birch Sample Launcher", MB_OK | MB_ICONERROR);
}}

static int utf8_to_wide_rel(const char *rel, wchar_t *out, int cap) {{
    int n = MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, rel, -1, out, cap);
    if (n <= 0) return -1;
    for (int i = 0; i < n && out[i] != L'\\0'; ++i) {{
        if (out[i] == L'/') out[i] = L'\\\\';
    }}
    return 0;
}}

static int valid_rel_path(const char *rel) {{
    if (!rel || !rel[0] || rel[0] == '/' || rel[0] == '\\\\') return 0;
    const char *p = rel;
    while (*p) {{
        if (p[0] == '.' && p[1] == '.' && (p[2] == '\\0' || p[2] == '/' || p[2] == '\\\\')) return 0;
        const char *slash = strchr(p, '/');
        if (!slash) break;
        p = slash + 1;
    }}
    return 1;
}}

static int mkdir_p_win(const wchar_t *path) {{
    wchar_t buf[WBUF_CAP];
    size_t len = wcslen(path);
    if (len == 0 || len >= WBUF_CAP) return -1;
    wmemcpy(buf, path, len + 1);
    for (size_t i = 0; i < len; ++i) {{
        if (buf[i] == L'\\\\') {{
            if (i == 0 || (i == 2 && buf[1] == L':') || (i == 1 && buf[0] == L'\\\\')) {{
                continue;
            }}
            buf[i] = L'\\0';
            CreateDirectoryW(buf, NULL);
            buf[i] = L'\\\\';
        }}
    }}
    if (!CreateDirectoryW(buf, NULL)) {{
        DWORD err = GetLastError();
        if (err != ERROR_ALREADY_EXISTS) return -1;
    }}
    return 0;
}}

static int mkdir_parent_win(const wchar_t *file_path) {{
    wchar_t buf[WBUF_CAP];
    size_t len = wcslen(file_path);
    if (len >= WBUF_CAP) return -1;
    wmemcpy(buf, file_path, len + 1);
    wchar_t *slash = wcsrchr(buf, L'\\\\');
    if (!slash) return 0;
    *slash = L'\\0';
    return mkdir_p_win(buf);
}}

static int join_wpath(wchar_t *out, size_t cap, const wchar_t *a, const wchar_t *b) {{
    size_t alen = wcslen(a);
    size_t blen = wcslen(b);
    int need_sep = (alen > 0 && a[alen - 1] != L'\\\\' && blen > 0 && b[0] != L'\\\\') ? 1 : 0;
    if (alen + (size_t)need_sep + blen + 1 > cap) return -1;
    wmemcpy(out, a, alen);
    size_t pos = alen;
    if (need_sep) out[pos++] = L'\\\\';
    wmemcpy(out + pos, b, blen);
    out[pos + blen] = L'\\0';
    return 0;
}}

static int append_wstr(wchar_t *out, size_t cap, const wchar_t *a, const wchar_t *b) {{
    size_t alen = wcslen(a);
    size_t blen = wcslen(b);
    if (alen + blen + 1 > cap) return -1;
    wmemcpy(out, a, alen);
    wmemcpy(out + alen, b, blen);
    out[alen + blen] = L'\\0';
    return 0;
}}

static void rm_rf_win(const wchar_t *path) {{
    wchar_t pattern[WBUF_CAP];
    if (join_wpath(pattern, WBUF_CAP, path, L"*") != 0) return;
    WIN32_FIND_DATAW ffd;
    HANDLE hFind = FindFirstFileW(pattern, &ffd);
    if (hFind != INVALID_HANDLE_VALUE) {{
        do {{
            if (wcscmp(ffd.cFileName, L".") == 0 || wcscmp(ffd.cFileName, L"..") == 0) continue;
            wchar_t child[WBUF_CAP];
            if (join_wpath(child, WBUF_CAP, path, ffd.cFileName) != 0) continue;
            if (ffd.dwFileAttributes & FILE_ATTRIBUTE_DIRECTORY) {{
                rm_rf_win(child);
            }} else {{
                SetFileAttributesW(child, FILE_ATTRIBUTE_NORMAL);
                DeleteFileW(child);
            }}
        }} while (FindNextFileW(hFind, &ffd));
        FindClose(hFind);
    }}
    RemoveDirectoryW(path);
}}

static int zreader_init(ZReader *zr, FILE *fp, uint64_t payload_size) {{
    memset(zr, 0, sizeof(*zr));
    zr->fp = fp;
    zr->remaining = payload_size;
    return inflateInit(&zr->zs) == Z_OK ? 0 : -1;
}}

static int zreader_read(ZReader *zr, void *dst, size_t n) {{
    uint8_t *out = (uint8_t *)dst;
    size_t left = n;
    while (left > 0) {{
        while (zr->out_pos == zr->out_len) {{
            if (zr->stream_ended) return -1;
            if (zr->zs.avail_in == 0 && zr->remaining > 0) {{
                size_t want = zr->remaining < sizeof(zr->in_buf)
                    ? (size_t)zr->remaining
                    : sizeof(zr->in_buf);
                size_t got = fread(zr->in_buf, 1, want, zr->fp);
                if (got == 0) return -1;
                zr->remaining -= got;
                zr->zs.next_in = zr->in_buf;
                zr->zs.avail_in = (uInt)got;
            }}
            zr->zs.next_out = zr->out_buf;
            zr->zs.avail_out = sizeof(zr->out_buf);
            int ret = inflate(&zr->zs, Z_NO_FLUSH);
            zr->out_pos = 0;
            zr->out_len = sizeof(zr->out_buf) - zr->zs.avail_out;
            if (ret == Z_STREAM_END) {{
                zr->stream_ended = 1;
                if (zr->out_len == 0) return -1;
            }} else if (ret != Z_OK) {{
                return -1;
            }} else if (zr->out_len == 0 && zr->zs.avail_in == 0 && zr->remaining == 0) {{
                return -1;
            }}
        }}
        size_t avail = zr->out_len - zr->out_pos;
        size_t take = left < avail ? left : avail;
        memcpy(out, zr->out_buf + zr->out_pos, take);
        zr->out_pos += take;
        out += take;
        left -= take;
    }}
    return 0;
}}

static int extract_payload(const wchar_t *self_exe, const wchar_t *dest_dir) {{
    FILE *fp = _wfopen(self_exe, L"rb");
    if (!fp) return -1;
    if (_fseeki64(fp, 0, SEEK_END) != 0) {{
        fclose(fp);
        return -1;
    }}
    int64_t end_off = _ftelli64(fp);
    if (end_off < 24) {{
        fclose(fp);
        return -1;
    }}
    uint64_t total_size = (uint64_t)end_off;
    if (_fseeki64(fp, (int64_t)(total_size - 24), SEEK_SET) != 0) {{
        fclose(fp);
        return -1;
    }}
    uint8_t trailer[24];
    if (fread(trailer, 1, sizeof(trailer), fp) != sizeof(trailer) ||
        memcmp(trailer, "BIRCHSFX", 8) != 0) {{
        fclose(fp);
        return -1;
    }}
    uint64_t payload_offset = read_le64(trailer + 8);
    uint64_t payload_size = read_le64(trailer + 16);
    if (payload_offset > total_size || payload_size > total_size - payload_offset ||
        payload_offset + payload_size + 24 != total_size) {{
        fclose(fp);
        return -1;
    }}
    if (_fseeki64(fp, (int64_t)payload_offset, SEEK_SET) != 0) {{
        fclose(fp);
        return -1;
    }}

    ZReader zr;
    if (zreader_init(&zr, fp, payload_size) != 0) {{
        fclose(fp);
        return -1;
    }}
    if (mkdir_p_win(dest_dir) != 0) {{
        inflateEnd(&zr.zs);
        fclose(fp);
        return -1;
    }}

    int ok = 0;
    for (;;) {{
        uint8_t kind = 0;
        if (zreader_read(&zr, &kind, 1) != 0) goto cleanup;
        if (kind == 'E') {{
            ok = 1;
            break;
        }}
        if (kind == 'D') {{
            uint8_t hdr[8];
            char rel[4096];
            wchar_t wrel[WBUF_CAP];
            wchar_t full[WBUF_CAP];
            if (zreader_read(&zr, hdr, sizeof(hdr)) != 0) goto cleanup;
            uint32_t path_len = read_le32(hdr + 4);
            if (path_len == 0 || path_len >= sizeof(rel)) goto cleanup;
            if (zreader_read(&zr, rel, path_len) != 0) goto cleanup;
            rel[path_len] = '\\0';
            if (!valid_rel_path(rel)) goto cleanup;
            if (utf8_to_wide_rel(rel, wrel, WBUF_CAP) != 0) goto cleanup;
            if (join_wpath(full, WBUF_CAP, dest_dir, wrel) != 0) goto cleanup;
            if (mkdir_p_win(full) != 0) goto cleanup;
        }} else if (kind == 'L') {{
            uint8_t hdr[8];
            char discard[4096];
            if (zreader_read(&zr, hdr, sizeof(hdr)) != 0) goto cleanup;
            uint32_t path_len = read_le32(hdr);
            uint32_t target_len = read_le32(hdr + 4);
            if (path_len == 0 || path_len >= sizeof(discard) || target_len == 0 || target_len >= sizeof(discard)) goto cleanup;
            if (zreader_read(&zr, discard, path_len) != 0) goto cleanup;
            if (zreader_read(&zr, discard, target_len) != 0) goto cleanup;
        }} else if (kind == 'F') {{
            uint8_t hdr[16];
            char rel[4096];
            wchar_t wrel[WBUF_CAP];
            wchar_t full[WBUF_CAP];
            if (zreader_read(&zr, hdr, sizeof(hdr)) != 0) goto cleanup;
            uint32_t path_len = read_le32(hdr + 4);
            uint64_t fsize = read_le64(hdr + 8);
            if (path_len == 0 || path_len >= sizeof(rel)) goto cleanup;
            if (zreader_read(&zr, rel, path_len) != 0) goto cleanup;
            rel[path_len] = '\\0';
            if (!valid_rel_path(rel)) goto cleanup;
            if (utf8_to_wide_rel(rel, wrel, WBUF_CAP) != 0) goto cleanup;
            if (join_wpath(full, WBUF_CAP, dest_dir, wrel) != 0) goto cleanup;
            if (mkdir_parent_win(full) != 0) goto cleanup;
            FILE *out = _wfopen(full, L"wb");
            if (!out) goto cleanup;
            uint8_t chunk[65536];
            uint64_t rem = fsize;
            while (rem > 0) {{
                size_t want = rem < sizeof(chunk) ? (size_t)rem : sizeof(chunk);
                if (zreader_read(&zr, chunk, want) != 0) {{
                    fclose(out);
                    goto cleanup;
                }}
                if (fwrite(chunk, 1, want, out) != want) {{
                    fclose(out);
                    goto cleanup;
                }}
                rem -= want;
            }}
            fclose(out);
        }} else {{
            goto cleanup;
        }}
    }}

cleanup:
    inflateEnd(&zr.zs);
    fclose(fp);
    return ok ? 0 : -1;
}}

static const wchar_t *skip_exe_token(const wchar_t *cmd) {{
    const wchar_t *p = cmd;
    while (*p == L' ' || *p == L'\\t') ++p;
    if (*p == L'"') {{
        ++p;
        while (*p && *p != L'"') ++p;
        if (*p == L'"') ++p;
    }} else {{
        while (*p && *p != L' ' && *p != L'\\t') ++p;
    }}
    while (*p == L' ' || *p == L'\\t') ++p;
    return p;
}}

int WINAPI WinMain(HINSTANCE hInstance, HINSTANCE hPrevInstance, LPSTR lpCmdLine, int nCmdShow) {{
    (void)hInstance;
    (void)hPrevInstance;
    (void)lpCmdLine;
    (void)nCmdShow;

    wchar_t self_exe[WBUF_CAP];
    DWORD slen = GetModuleFileNameW(NULL, self_exe, WBUF_CAP);
    if (slen == 0 || slen >= WBUF_CAP) {{
        show_error(L"Failed to resolve launcher path.");
        return 1;
    }}

    wchar_t local_app[WBUF_CAP];
    DWORD glen = GetEnvironmentVariableW(L"LOCALAPPDATA", local_app, WBUF_CAP);
    if (glen == 0 || glen >= WBUF_CAP) {{
        glen = GetEnvironmentVariableW(L"TEMP", local_app, WBUF_CAP);
    }}
    if (glen == 0 || glen >= WBUF_CAP) {{
        wcscpy(local_app, L".");
    }}

    wchar_t wsubdir[512];
    wchar_t wentry[512];
    if (utf8_to_wide_rel(BIRCH_CACHE_SUBDIR, wsubdir, 512) != 0 ||
        utf8_to_wide_rel(BIRCH_ENTRY_REL, wentry, 512) != 0) {{
        show_error(L"Invalid bundle configuration.");
        return 1;
    }}

    wchar_t cache_base[WBUF_CAP];
    wchar_t cache_dir[WBUF_CAP];
    wchar_t ready_file[WBUF_CAP];
    if (join_wpath(cache_base, WBUF_CAP, local_app, L"BirchSamples") != 0 ||
        join_wpath(cache_dir, WBUF_CAP, cache_base, wsubdir) != 0 ||
        join_wpath(ready_file, WBUF_CAP, cache_dir, L".ready") != 0) {{
        show_error(L"Cache path exceeds buffer limit.");
        return 1;
    }}

    if (GetFileAttributesW(ready_file) == INVALID_FILE_ATTRIBUTES) {{
        if (mkdir_p_win(cache_base) != 0) {{
            show_error(L"Failed to create BirchSamples cache directory.");
            return 1;
        }}
        wchar_t pid_suffix[48];
        wchar_t tmp_dir[WBUF_CAP];
        wchar_t tmp_ready[WBUF_CAP];
        DWORD pid = GetCurrentProcessId();
        swprintf(pid_suffix, sizeof(pid_suffix) / sizeof(pid_suffix[0]), L".tmp-%lu", (unsigned long)pid);
        if (append_wstr(tmp_dir, WBUF_CAP, cache_dir, pid_suffix) != 0 ||
            join_wpath(tmp_ready, WBUF_CAP, tmp_dir, L".ready") != 0) {{
            show_error(L"Staging path exceeds buffer limit.");
            return 1;
        }}
        rm_rf_win(tmp_dir);
        if (extract_payload(self_exe, tmp_dir) != 0) {{
            rm_rf_win(tmp_dir);
            show_error(L"Failed to extract embedded Birch sample payload.");
            return 1;
        }}
        FILE *rf = _wfopen(tmp_ready, L"wb");
        if (!rf) {{
            rm_rf_win(tmp_dir);
            show_error(L"Failed to finalize extracted Birch cache.");
            return 1;
        }}
        fputs("ok\\n", rf);
        fclose(rf);

        if (!MoveFileW(tmp_dir, cache_dir)) {{
            if (GetFileAttributesW(ready_file) != INVALID_FILE_ATTRIBUTES) {{
                rm_rf_win(tmp_dir);
            }} else {{
                rm_rf_win(cache_dir);
                if (!MoveFileW(tmp_dir, cache_dir)) {{
                    if (GetFileAttributesW(ready_file) == INVALID_FILE_ATTRIBUTES) {{
                        rm_rf_win(tmp_dir);
                        show_error(L"Failed to activate extracted Birch sample cache.");
                        return 1;
                    }}
                    rm_rf_win(tmp_dir);
                }}
            }}
        }}
    }}

#if BIRCH_GTK_BUNDLE
    wchar_t bin_dir[WBUF_CAP];
    wchar_t schema_dir[WBUF_CAP];
    wchar_t loaders_file[WBUF_CAP];
    wchar_t xdg_dir[WBUF_CAP];
    if (join_wpath(bin_dir, WBUF_CAP, cache_dir, L"bin") != 0 ||
        join_wpath(schema_dir, WBUF_CAP, cache_dir, L"share\\\\glib-2.0\\\\schemas") != 0 ||
        join_wpath(loaders_file, WBUF_CAP, cache_dir, L"lib\\\\gdk-pixbuf-2.0\\\\2.10.0\\\\loaders.cache") != 0 ||
        join_wpath(xdg_dir, WBUF_CAP, cache_dir, L"share") != 0) {{
        return 1;
    }}
    SetEnvironmentVariableW(L"GSETTINGS_SCHEMA_DIR", schema_dir);
    SetEnvironmentVariableW(L"GDK_PIXBUF_MODULE_FILE", loaders_file);
    SetEnvironmentVariableW(L"XDG_DATA_DIRS", xdg_dir);

    DWORD old_plen = GetEnvironmentVariableW(L"PATH", NULL, 0);
    size_t bin_len = wcslen(bin_dir);
    wchar_t *new_path = (wchar_t *)malloc((bin_len + old_plen + 4) * sizeof(wchar_t));
    if (new_path) {{
        wmemcpy(new_path, bin_dir, bin_len);
        if (old_plen > 1) {{
            new_path[bin_len] = L';';
            GetEnvironmentVariableW(L"PATH", new_path + bin_len + 1, old_plen);
        }} else {{
            new_path[bin_len] = L'\\0';
        }}
        SetEnvironmentVariableW(L"PATH", new_path);
        free(new_path);
    }}
#endif

    wchar_t target_exe[WBUF_CAP];
    if (join_wpath(target_exe, WBUF_CAP, cache_dir, wentry) != 0) {{
        return 1;
    }}

    const wchar_t *args = skip_exe_token(GetCommandLineW());
    size_t tlen = wcslen(target_exe);
    size_t alen = wcslen(args);
    wchar_t *cmd_buf = (wchar_t *)malloc((tlen + alen + 8) * sizeof(wchar_t));
    if (!cmd_buf) return 1;
    size_t pos = 0;
    cmd_buf[pos++] = L'"';
    wmemcpy(cmd_buf + pos, target_exe, tlen);
    pos += tlen;
    cmd_buf[pos++] = L'"';
    if (alen > 0) {{
        cmd_buf[pos++] = L' ';
        wmemcpy(cmd_buf + pos, args, alen);
        pos += alen;
    }}
    cmd_buf[pos] = L'\\0';

    /* CREATE_NO_WINDOW suppresses a blank console window for console-subsystem children
       without setting STARTF_USESHOWWINDOW, leaving GUI windows unaffected. */
    STARTUPINFOW si;
    PROCESS_INFORMATION pi;
    ZeroMemory(&si, sizeof(si));
    si.cb = sizeof(si);
    ZeroMemory(&pi, sizeof(pi));
    BOOL created = CreateProcessW(
        target_exe,
        cmd_buf,
        NULL,
        NULL,
        FALSE,
        CREATE_NO_WINDOW,
        NULL,
        cache_dir,
        &si,
        &pi
    );
    free(cmd_buf);
    if (!created) {{
        show_error(L"Failed to launch extracted Birch executable.");
        return 1;
    }}
    WaitForSingleObject(pi.hProcess, INFINITE);
    DWORD exit_code = 0;
    GetExitCodeProcess(pi.hProcess, &exit_code);
    CloseHandle(pi.hProcess);
    CloseHandle(pi.hThread);
    return (int)exit_code;
}}
"""


def compile_and_assemble_linux_sfx(
    source_dir: Path,
    out_exe: Path,
    *,
    app_slug: str,
    entry_rel: str,
    stage_root: Path,
) -> Path:
    payload_path = stage_root / f"{app_slug}.sfx.zlib"
    _, cache_key = pack_sfx_payload(source_dir, payload_path)

    stub_src = stage_root / f"{app_slug}_sfx.c"
    stub_src.write_text(
        build_linux_sfx_source(f"{app_slug}-{cache_key}", entry_rel),
        encoding="utf-8",
    )
    stub_bin = stage_root / f"{app_slug}_sfx_stub"
    cc_bin = shutil.which("cc") or shutil.which("gcc") or "cc"
    zlib_arg = find_linux_static_zlib(cc_bin)
    run_cmd(
        [cc_bin, "-std=c11", "-O2", "-Wall", "-Wextra", "-Werror", str(stub_src), zlib_arg, "-o", str(stub_bin)],
        check=True,
    )

    assemble_sfx_binary(stub_bin, payload_path, out_exe)
    out_exe.chmod(0o755)

    ldd_res = run_cmd(["ldd", str(out_exe)], check=True)
    _, missing_stub = parse_ldd_output(ldd_res.stdout)
    if missing_stub:
        raise RuntimeError(f"Linux SFX wrapper has missing libs: {missing_stub}")
    for forbidden in ("libgtk-4", "libbirch_interop_gtk"):
        if forbidden in ldd_res.stdout:
            raise RuntimeError(f"Linux SFX wrapper unexpectedly links {forbidden}: {out_exe}")
    return out_exe


def compile_and_assemble_windows_sfx(
    source_dir: Path,
    out_exe: Path,
    *,
    app_slug: str,
    entry_rel: str,
    is_gtk_bundle: bool,
    msys2_root: Path,
    stage_root: Path,
    objdump_bin: str,
) -> Path:
    msys2_bin = msys2_root / "bin"
    preferred_gcc = msys2_bin / "gcc.exe"
    gcc_bin = str(preferred_gcc) if preferred_gcc.is_file() else (shutil.which("gcc") or "")
    if not gcc_bin:
        raise FileNotFoundError("Could not locate `gcc` for Windows SFX wrapper compilation")

    libz_a = msys2_root / "lib" / "libz.a"
    if not libz_a.is_file():
        raise FileNotFoundError(
            f"Missing static zlib archive {libz_a} (install mingw-w64-ucrt-x86_64-zlib)"
        )
    msys2_include = msys2_root / "include"

    payload_path = stage_root / f"{app_slug}.sfx.zlib"
    _, cache_key = pack_sfx_payload(source_dir, payload_path)

    stub_src = stage_root / f"{app_slug}_sfx.c"
    stub_src.write_text(
        build_windows_sfx_source(f"{app_slug}-{cache_key}", entry_rel, is_gtk_bundle=is_gtk_bundle),
        encoding="utf-8",
    )
    stub_exe = stage_root / f"{app_slug}_sfx_stub.exe"
    run_cmd(
        [
            gcc_bin,
            "-std=gnu11",
            "-O2",
            "-Wall",
            "-Wextra",
            "-Werror",
            "-mwindows",
            f"-I{msys2_include}",
            str(stub_src),
            str(libz_a),
            "-static-libgcc",
            "-luser32",
            "-o",
            str(stub_exe),
        ],
        check=True,
    )

    dll_res = run_cmd([objdump_bin, "-p", str(stub_exe)], check=True)
    stub_dlls = [d.lower() for d in parse_objdump_dlls(dll_res.stdout)]
    forbidden_prefixes = ("libgcc", "libwinpthread", "libstdc++", "zlib1", "libgtk-4", "birch_interop_gtk")
    bad_imports = [d for d in stub_dlls if d.startswith(forbidden_prefixes)]
    if bad_imports:
        raise RuntimeError(f"Windows SFX stub has non-system DLL imports {bad_imports}: {stub_exe}")

    assemble_sfx_binary(stub_exe, payload_path, out_exe)
    return out_exe


def detect_optional_shared_lib(
    os_name: str,
    src_bin: Path,
    shared_lib: Path | None,
    *,
    objdump_bin: str | None = None,
) -> Path | None:
    """Return `shared_lib` only if `src_bin` actually dynamically imports it."""
    if shared_lib is None:
        return None
    if os_name == "linux":
        res = run_cmd(["ldd", str(src_bin)], check=False)
        needed = shared_lib.name in (res.stdout + "\n" + res.stderr)
    elif os_name == "macos":
        res = run_cmd(["otool", "-l", str(src_bin)], check=True)
        deps, _ = parse_otool_load_commands(res.stdout)
        needed = any(shared_lib.name in d for d in deps)
    elif os_name == "windows":
        if not objdump_bin:
            raise FileNotFoundError("objdump_bin is required for Windows sharedLib detection")
        res = run_cmd([objdump_bin, "-p", str(src_bin)], check=True)
        needed = shared_lib.name.lower() in {d.lower() for d in parse_objdump_dlls(res.stdout)}
    else:
        needed = False

    if not needed:
        return None
    if not shared_lib.is_file():
        raise FileNotFoundError(f"Missing {os_name} shared library imported by {src_bin}: {shared_lib}")
    return shared_lib


def create_macos_dmg(
    app_bundle: Path,
    dest_dmg: Path,
    volume_name: str,
    stage_root: Path,
) -> Path:
    dmg_src = stage_root / "dmg-staging"
    if dmg_src.exists():
        shutil.rmtree(dmg_src)
    dmg_src.mkdir(parents=True, exist_ok=True)
    run_cmd(["ditto", str(app_bundle), str(dmg_src / app_bundle.name)], check=True)
    apps_link = dmg_src / "Applications"
    apps_link.symlink_to("/Applications")

    dest_dmg.parent.mkdir(parents=True, exist_ok=True)
    if dest_dmg.exists():
        dest_dmg.unlink()

    last_exc: Exception | None = None
    for attempt in range(3):
        try:
            run_cmd(
                [
                    "hdiutil",
                    "create",
                    "-volname",
                    volume_name,
                    "-srcfolder",
                    str(dmg_src),
                    "-ov",
                    "-format",
                    "UDZO",
                    str(dest_dmg),
                ],
                check=True,
            )
            return dest_dmg
        except Exception as exc:
            last_exc = exc
            if attempt < 2:
                time.sleep(2.0)
    raise RuntimeError(f"hdiutil failed after 3 attempts: {last_exc}")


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


def copy_birch_resources(src_bin: Path, *dst_dirs: Path) -> list[Path]:
    """Copy sibling `birch-resources/` data resources alongside packaged files if present.

    The returned paths are data assets (CSS, images, fonts, GResource bundles),
    not executables or shared libraries to scan with `ldd` or `objdump`.
    """
    src_res = src_bin.parent / "birch-resources"
    if not src_res.is_dir():
        return []
    copied: list[Path] = []
    for dst_dir in dst_dirs:
        dst_res = dst_dir / "birch-resources"
        shutil.copytree(src_res, dst_res, dirs_exist_ok=True)
        copied.extend(p for p in dst_res.rglob("*") if p.is_file())
    return sorted(copied)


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
    copy_birch_resources(src_bin, bin_dir)

    seed_files: list[Path] = [src_bin]
    shared_lib = detect_optional_shared_lib("linux", src_bin, paths.get("sharedLib"))
    if shared_lib is not None:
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
    if shared_lib is None and "libbirch_interop_gtk.so" in verify.stdout:
        raise RuntimeError(f"Expected static linkage for {target_id}, but {dst_bin} still references libbirch_interop_gtk.so")
    gtk_path = resolved_after.get("libgtk-4.so.1", "")
    if not gtk_path.startswith(str(lib_dir)):
        raise RuntimeError(
            f"Expected libgtk-4.so.1 to resolve inside {lib_dir}, got {gtk_path!r}"
        )

    out_exe = out_dir / f"{stem}{meta['ext']['linux']}"
    return compile_and_assemble_linux_sfx(
        bundle_dir,
        out_exe,
        app_slug=app_slug,
        entry_rel="run.sh",
        stage_root=stage_root,
    )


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
    char birch_res_dir[PATH_MAX + 128];
    char schemas_dir[PATH_MAX + 128];
    char share_dir[PATH_MAX + 96];
    char tmpl_path[PATH_MAX + 128];
    char target_bin[PATH_MAX + 128];

    if (snprintf(resources_dir, sizeof(resources_dir), "%s/Resources", contents_dir) >= (int)sizeof(resources_dir) ||
        snprintf(birch_res_dir, sizeof(birch_res_dir), "%s/birch-resources", resources_dir) >= (int)sizeof(birch_res_dir) ||
        snprintf(schemas_dir, sizeof(schemas_dir), "%s/share/glib-2.0/schemas", resources_dir) >= (int)sizeof(schemas_dir) ||
        snprintf(share_dir, sizeof(share_dir), "%s/share", resources_dir) >= (int)sizeof(share_dir) ||
        snprintf(tmpl_path, sizeof(tmpl_path), "%s/loaders.cache.in", resources_dir) >= (int)sizeof(tmpl_path) ||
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
    if (access(birch_res_dir, F_OK) == 0) {{
        setenv("BIRCH_RESOURCES_DIR", birch_res_dir, 0);
    }}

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
    resources_dir = contents_dir / "Resources"
    share_dir = resources_dir / "share"
    macos_dir.mkdir(parents=True, exist_ok=True)
    frameworks_dir.mkdir(parents=True, exist_ok=True)
    resources_dir.mkdir(parents=True, exist_ok=True)

    real_bin = macos_dir / f"{app_name}-bin"
    shutil.copy2(src_bin, real_bin)
    real_bin.chmod(0o755)
    copy_birch_resources(src_bin, resources_dir)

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

    shared_lib = detect_optional_shared_lib("macos", src_bin, paths.get("sharedLib"))
    seed_pairs: list[tuple[Path, Path, bool]] = [(src_bin, real_bin, False)]

    if shared_lib is not None:
        extra_search_dirs.insert(0, shared_lib.parent)
        dst_shared = frameworks_dir / shared_lib.name
        shutil.copy2(shared_lib, dst_shared)
        dst_shared.chmod(0o755)
        seed_pairs.append((shared_lib, dst_shared, True))

    bundled_dylibs: dict[str, Path] = {}
    if shared_lib is not None:
        bundled_dylibs[shared_lib.name] = frameworks_dir / shared_lib.name

    loader_bins: list[Path] = []
    if loaders_dir and loaders_dir.is_dir():
        for pat in ("*.so", "*.dylib"):
            for loader in sorted(loaders_dir.glob(pat)):
                if loader.name in bundled_dylibs:
                    continue
                dst_loader = frameworks_dir / loader.name
                shutil.copy2(loader, dst_loader)
                dst_loader.chmod(0o755)
                bundled_dylibs[loader.name] = dst_loader
                seed_pairs.append((loader, dst_loader, True))
                loader_bins.append(dst_loader)

    if loaders_cache and loaders_cache.is_file():
        cache_in_text = normalize_loaders_cache(
            loaders_cache.read_text(encoding="utf-8"),
            "@BUNDLE_ROOT@/Frameworks",
        )
        (resources_dir / "loaders.cache.in").write_text(cache_in_text, encoding="utf-8")

    # BFS copying all non-system dylibs into Contents/Frameworks/ and rewriting load paths.
    queue: collections.deque[tuple[Path, Path, bool]] = collections.deque(seed_pairs)
    processed_targets: set[Path] = set()

    while queue:
        orig_src, staged_macho, is_lib = queue.popleft()
        if staged_macho in processed_targets:
            continue
        processed_targets.add(staged_macho)

        res = run_cmd(["otool", "-l", str(orig_src)], check=True)
        deps, orig_rpaths = parse_otool_load_commands(res.stdout)

        # Ensure target is writable for install_name_tool.
        staged_macho.chmod(staged_macho.stat().st_mode | stat.S_IWUSR)

        if is_lib and staged_macho.parent == frameworks_dir and staged_macho.suffix == ".dylib":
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

        staged_info2 = run_cmd(["otool", "-l", str(staged_macho)], check=True)
        _, after_rpaths = parse_otool_load_commands(staged_info2.stdout)
        for rp in desired_rpaths:
            if rp not in after_rpaths:
                run_cmd(["install_name_tool", "-add_rpath", rp, str(staged_macho)], check=False)

    # Ad-hoc codesign inside-out.
    framework_machos = sorted({*frameworks_dir.glob("*.so"), *frameworks_dir.glob("*.dylib")})
    for fm in framework_machos:
        run_cmd(["codesign", "--force", "--sign", "-", str(fm)])
    run_cmd(["codesign", "--force", "--sign", "-", str(real_bin)])
    run_cmd(["codesign", "--force", "--sign", "-", str(app_dir)])

    # Strict verification: zero external Homebrew/local paths and valid codesign.
    macho_files = [wrapper_bin, real_bin, *framework_machos]
    for mf in macho_files:
        res_l = run_cmd(["otool", "-l", str(mf)], check=True)
        deps, rpaths = parse_otool_load_commands(res_l.stdout)
        if shared_lib is None and any("libbirch_interop_gtk.dylib" in d for d in deps):
            raise RuntimeError(f"Expected static linkage for {target_id}, but {mf} still imports libbirch_interop_gtk.dylib")
        for entry in deps + rpaths:
            if entry.startswith(("/opt/homebrew/", "/usr/local/", str(workspace))):
                raise RuntimeError(f"Unrelocated external path {entry!r} remains in {mf}")
    run_cmd(["codesign", "--verify", "--deep", "--strict", str(app_dir)], check=True)

    out_dmg = out_dir / f"{stem}{meta['ext']['macos']}"
    return create_macos_dmg(app_dir, out_dmg, app_name, stage_root)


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

    preferred_objdump = msys2_bin / "objdump.exe"
    objdump_bin = str(preferred_objdump) if preferred_objdump.is_file() else (shutil.which("objdump") or "")
    if not objdump_bin:
        raise FileNotFoundError("Could not locate `objdump` for Windows PE dependency scanning")

    bundle_dir = stage_root / stem
    bin_dir = bundle_dir / "bin"
    share_dir = bundle_dir / "share"
    loaders_dst = bundle_dir / "lib" / "gdk-pixbuf-2.0" / "2.10.0" / "loaders"
    bin_dir.mkdir(parents=True, exist_ok=True)
    loaders_dst.mkdir(parents=True, exist_ok=True)

    dst_exe = bin_dir / f"{app_slug}.exe"
    shutil.copy2(src_bin, dst_exe)
    copy_birch_resources(src_bin, bin_dir)

    seed_files: list[Path] = [dst_exe]
    shared_lib = detect_optional_shared_lib(
        "windows",
        src_bin,
        paths.get("sharedLib"),
        objdump_bin=objdump_bin,
    )
    if shared_lib is not None:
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

    if shared_lib is None:
        exe_imports = {d.lower() for d in parse_objdump_dlls(run_cmd([objdump_bin, "-p", str(dst_exe)], check=True).stdout)}
        if "birch_interop_gtk.dll" in exe_imports:
            raise RuntimeError(f"Expected static linkage for {target_id}, but {dst_exe} still imports birch_interop_gtk.dll")

    out_exe = out_dir / f"{stem}{meta['ext']['windows']}"
    return compile_and_assemble_windows_sfx(
        bundle_dir,
        out_exe,
        app_slug=app_slug,
        entry_rel=f"bin/{app_slug}.exe",
        is_gtk_bundle=True,
        msys2_root=msys2_root,
        stage_root=stage_root,
        objdump_bin=objdump_bin,
    )


def package_interop_jvm(
    os_name: str,
    workspace: Path,
    out_dir: Path,
    stage_root: Path,
    java_home: str | None,
    msys2_root_arg: str = "",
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
        out_dmg = out_dir / f"{stem}{meta['ext']['macos']}"
        return create_macos_dmg(app_bundle, out_dmg, "BirchInteropShowcase", stage_root)

    app_dir = dest_dir / "BirchInteropShowcase"
    if not app_dir.is_dir():
        raise FileNotFoundError(f"jpackage did not produce {app_dir}")
    if os_name == "linux":
        entry_bin = app_dir / "bin" / "BirchInteropShowcase"
        if not entry_bin.is_file():
            raise FileNotFoundError(f"Missing Linux jpackage launcher binary: {entry_bin}")
        out_exe = out_dir / f"{stem}{meta['ext']['linux']}"
        return compile_and_assemble_linux_sfx(
            app_dir,
            out_exe,
            app_slug=meta["appSlug"],
            entry_rel="bin/BirchInteropShowcase",
            stage_root=stage_root,
        )

    entry_rel = "BirchInteropShowcase.exe"
    if not (app_dir / entry_rel).is_file():
        alt_rel = "bin/BirchInteropShowcase.exe"
        if not (app_dir / alt_rel).is_file():
            raise FileNotFoundError(f"Missing Windows jpackage launcher binary under {app_dir}")
        entry_rel = alt_rel

    msys2_root = detect_msys2_root(msys2_root_arg)
    msys2_bin = msys2_root / "bin"
    preferred_objdump = msys2_bin / "objdump.exe"
    objdump_bin = str(preferred_objdump) if preferred_objdump.is_file() else (shutil.which("objdump") or "")
    if not objdump_bin:
        raise FileNotFoundError("Could not locate `objdump` for Windows PE dependency scanning")

    out_exe = out_dir / f"{stem}{meta['ext']['windows']}"
    return compile_and_assemble_windows_sfx(
        app_dir,
        out_exe,
        app_slug=meta["appSlug"],
        entry_rel=entry_rel,
        is_gtk_bundle=False,
        msys2_root=msys2_root,
        stage_root=stage_root,
        objdump_bin=objdump_bin,
    )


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
                    msys2_root_arg=args.msys2_root,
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
