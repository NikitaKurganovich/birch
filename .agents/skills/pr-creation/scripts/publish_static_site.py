#!/usr/bin/env python3
"""Generate a self-contained static preview site for Birch PR samples (Android APKs,
Web JS/Wasm bundles, and desktop screenshots), serve it from a detached loopback
systemd --user static server, and expose it over Tailscale HTTPS.
"""

import argparse
import datetime
import html
import json
import os
import re
import shutil
import struct
import subprocess
import sys
import time
import urllib.error
import urllib.request

APK_SPECS = [
    {
        "filename": "birch-sample-debug.apk",
        "gradle_path": "samples/birch/android/build/outputs/apk/debug/android-debug.apk",
        "staged_path": "build/apks/birch-sample-debug.apk",
        "title": "Birch Core Android Sample",
        "badge": "Birch Core",
        "badge_class": "badge-birch",
        "package_id": "birch.sample.birchandroid",
        "description": "Pure 4-screen Birch parity gallery (Counter, Animation, Layout, Scroll) on AndroidView with zero Skiko.",
    },
    {
        "filename": "native-sample-debug.apk",
        "gradle_path": "samples/native/android/build/outputs/apk/debug/android-debug.apk",
        "staged_path": "build/apks/native-sample-debug.apk",
        "title": "Native Android Sample",
        "badge": "Jetpack Compose",
        "badge_class": "badge-native",
        "package_id": "birch.sample.nativeandroid",
        "description": "Idiomatic Jetpack Compose 4-screen reference implementation for side-by-side comparison.",
    },
    {
        "filename": "interop-sample-debug.apk",
        "gradle_path": "samples/showcase/interop/android/build/outputs/apk/debug/android-debug.apk",
        "staged_path": "build/apks/interop-sample-debug.apk",
        "title": "Interop Showcase (Native + CMP)",
        "badge": "Native + CMP",
        "badge_class": "badge-interop",
        "package_id": "birch.sample.interop",
        "description": "Unified Native (Compose BirchScreenView + Legacy ViewGroup/BirchAndroidView) and bidirectional Birch \u2194 Compose Multiplatform showcase.",
    },
    {
        "filename": "views-sample-debug.apk",
        "gradle_path": "samples/showcase/views/android/build/outputs/apk/debug/android-debug.apk",
        "staged_path": "build/apks/views-sample-debug.apk",
        "title": "Birch Views Showcase",
        "badge": "Pure Birch",
        "badge_class": "badge-wasm",
        "package_id": "birch.sample.views",
        "description": "Pure-Birch LazyColumn, LazyRow, Grid, custom Paint, and BirchTheme showcase with zero Skiko.",
    },
]

WEB_APP_SPECS = [
    {
        "id": "birch-wasm",
        "group": "core",
        "rel_dir": "samples/birch/app/build/dist/wasmJs/productionExecutable",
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
        "rel_dir": "samples/birch/app/build/dist/js/productionExecutable",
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
        "rel_dir": "samples/native/web",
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
        "rel_dir": "samples/showcase/interop/app/build/dist/wasmJs/productionExecutable",
        "title": "Interop Showcase (Native + CMP \u00b7 WasmJS)",
        "badge": "Native + CMP \u00b7 Wasm",
        "badge_class": "badge-interop",
        "btn_label": "Launch Interop Wasm",
        "btn_class": "btn btn-interop",
        "description": "Unified Native Web (Shadow DOM + Light DOM slots, imperative mountWeb) and Birch \u2194 CMP showcase on Kotlin/Wasm.",
    },
    {
        "id": "interop-js",
        "group": "showcase",
        "rel_dir": "samples/showcase/interop/app/build/dist/js/productionExecutable",
        "title": "Interop Showcase (Native + CMP \u00b7 JS)",
        "badge": "Native + CMP \u00b7 JS",
        "badge_class": "badge-interop",
        "btn_label": "Launch Interop JS",
        "btn_class": "btn btn-interop",
        "description": "Unified Native Web (<birch-user-area> Shadow DOM Web Component + imperative mountWeb) and Birch \u2194 CMP showcase on Kotlin/JS.",
    },
    {
        "id": "views-wasm",
        "group": "showcase",
        "rel_dir": "samples/showcase/views/app/build/dist/wasmJs/productionExecutable",
        "title": "Birch Views Showcase (WasmJS)",
        "badge": "Pure Birch \u00b7 Wasm",
        "badge_class": "badge-wasm",
        "btn_label": "Launch Views Wasm",
        "btn_class": "btn",
        "description": "Pure-Birch LazyColumn, LazyRow, Grid, Paint, and Theme showcase on Kotlin/Wasm.",
    },
    {
        "id": "views-js",
        "group": "showcase",
        "rel_dir": "samples/showcase/views/app/build/dist/js/productionExecutable",
        "title": "Birch Views Showcase (JS)",
        "badge": "Pure Birch \u00b7 JS",
        "badge_class": "badge-birch",
        "btn_label": "Launch Views JS",
        "btn_class": "btn",
        "description": "Pure-Birch LazyColumn, LazyRow, Grid, Paint, and Theme showcase on Kotlin/JS.",
    },
]

SCREENSHOT_SPECS = [
    {
        "filename": "birch-gtk.png",
        "title": "Birch Core (GTK4)",
        "badge": "GTK4 Desktop",
        "badge_class": "badge-wasm",
        "module": ":samples:birch:gtk",
        "optional": False,
        "description": "Linux x64 GTK4 core 4-screen sample rendered via BirchGtk and FlexLiteLayoutEngine.",
    },
    {
        "filename": "birch-raylib.png",
        "title": "Birch Core (raylib)",
        "badge": "raylib Desktop",
        "badge_class": "badge-birch",
        "module": ":samples:birch:raylib",
        "optional": False,
        "description": "Linux x64 raylib core 4-screen sample rendered via BirchRaylib.",
    },
    {
        "filename": "views-gtk.png",
        "title": "Views Showcase (GTK4)",
        "badge": "GTK4 \u00b7 Pure Birch",
        "badge_class": "badge-wasm",
        "module": ":samples:showcase:views:gtk",
        "optional": False,
        "description": "Pure-Birch Lazy, Grid, and Custom Paint views showcase built for Linux x64 GTK4.",
    },
    {
        "filename": "views-raylib.png",
        "title": "Views Showcase (raylib)",
        "badge": "raylib \u00b7 Pure Birch",
        "badge_class": "badge-birch",
        "module": ":samples:showcase:views:raylib",
        "optional": False,
        "description": "Pure-Birch Lazy, Grid, and Custom Paint views showcase built for Linux x64 raylib.",
    },
    {
        "filename": "interop-jvm.png",
        "title": "Interop Showcase (JVM: Native Screen + CMP)",
        "badge": "Desktop JVM \u00b7 Native + CMP",
        "badge_class": "badge-interop",
        "module": ":samples:showcase:interop:app",
        "optional": True,
        "description": "Desktop JVM Compose Multiplatform host embedding BirchScreenView (UserAreaScreen + Material slot) and bidirectional Birch <-> CMP demos.",
    },
    {
        "filename": "native-desktop.png",
        "title": "Native Desktop Sample",
        "badge": "C11 + raylib",
        "badge_class": "badge-native",
        "module": "samples/native/desktop",
        "optional": True,
        "description": "Native C11 + raylib 4-screen desktop reference build for visual parity comparison.",
    },
    {
        "filename": "interop-gtk.png",
        "title": "Interop Showcase C Host (GTK4)",
        "badge": "C11 GTK4 \u2192 Birch \u2192 GTK4",
        "badge_class": "badge-interop",
        "module": "samples/showcase/interop/gtk/c_host",
        "optional": True,
        "description": "Native C11 GTK4 host embedding Birch UserAreaScreen via libbirch_interop_gtk.so with a native C GtkScale + GtkButton slot inside Birch.",
    },
    {
        "filename": "interop-raylib.png",
        "title": "Interop Showcase C Host (raylib)",
        "badge": "C11 raylib \u2192 Birch \u2192 raylib",
        "badge_class": "badge-interop",
        "module": "samples/showcase/interop/raylib/c_host",
        "optional": True,
        "description": "Native C11 raylib game loop embedding Birch UserAreaScreen via libbirch_interop_raylib.so with a native C raylib interactive slot inside Birch.",
    },
]

RESERVED_SLUGS = {"apks", "screenshots", "index.html", "manifest.json"}

SHARED_PORTAL_CSS = """    :root {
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
      max-width: 760px;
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
      padding: 3px 10px; border-radius: 9999px; color: #cbd5e1;
    }
    .pill code { background: none; padding: 0; color: #f3f4f6; }
    .nav-bar { display: flex; justify-content: flex-start; margin-bottom: 14px; }
    .back-link {
      color: #60a5fa; text-decoration: none; font-size: 0.88rem; font-weight: 500;
    }
    .back-link:hover { text-decoration: underline; }
    .badge {
      display: inline-block; font-size: 0.72rem; font-weight: 600;
      padding: 2px 8px; border-radius: 9999px; text-transform: uppercase;
    }
    .badge-birch { background: rgba(59, 130, 246, 0.15); color: #60a5fa; border: 1px solid rgba(59, 130, 246, 0.3); }
    .badge-native { background: rgba(139, 92, 246, 0.15); color: #a78bfa; border: 1px solid rgba(139, 92, 246, 0.3); }
    .badge-wasm { background: rgba(16, 185, 129, 0.15); color: #34d399; border: 1px solid rgba(16, 185, 129, 0.3); }
    .badge-interop { background: rgba(245, 158, 11, 0.15); color: #fbbf24; border: 1px solid rgba(245, 158, 11, 0.3); }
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
      background: var(--accent); color: #000; font-weight: 600; font-size: 0.95rem;
      padding: 12px 18px; border-radius: 8px; text-decoration: none; cursor: pointer;
      margin-top: 4px;
    }
    .btn-secondary { background: #2a2f3b; color: var(--text-main); }
    .btn-download { background: #2563eb; color: #fff; font-size: 1rem; }
    .btn-interop { background: #f59e0b; color: #000; }
    .screenshot-frame { display: block; margin-top: 6px; }
    .screenshot-frame img {
      width: 100%; max-width: 480px; height: auto; display: block;
      border-radius: 8px; border: 1px solid var(--card-border); background: #0b0d11;
    }
    .empty-state {
      background: var(--card-bg); border: 1px dashed var(--card-border);
      border-radius: 12px; padding: 24px; text-align: center; color: var(--text-muted);
    }
    footer { margin-top: 32px; text-align: center; font-size: 0.8rem; color: #6b7280; }
    footer a { color: #60a5fa; text-decoration: none; }
    footer a:hover { text-decoration: underline; }"""

STATIC_SERVER_SCRIPT = """#!/usr/bin/env python3
\"\"\"Standalone loopback static file server for Birch PR previews.

Supports RFC 7233 byte-range requests (206 Partial Content), strict MIME types
for WebAssembly/JS/APKs, trailing-slash directory redirects, and hidden-path blocking.
\"\"\"

import argparse
import http.server
import mimetypes
import os
import re
import socketserver
import urllib.parse

EXPLICIT_MIME_TYPES = {
    ".wasm": "application/wasm",
    ".js": "application/javascript",
    ".mjs": "application/javascript",
    ".css": "text/css",
    ".html": "text/html; charset=utf-8",
    ".json": "application/json; charset=utf-8",
    ".png": "image/png",
    ".svg": "image/svg+xml",
    ".ttf": "font/ttf",
    ".woff2": "font/woff2",
    ".apk": "application/vnd.android.package-archive",
}

mimetypes.init()
for _ext, _ctype in EXPLICIT_MIME_TYPES.items():
    mimetypes.add_type(_ctype.split(";")[0], _ext)


def detect_mime_type(filepath):
    ext = os.path.splitext(filepath)[1].lower()
    if ext in EXPLICIT_MIME_TYPES:
        return EXPLICIT_MIME_TYPES[ext]
    ctype, _ = mimetypes.guess_type(filepath)
    return ctype or "application/octet-stream"


def has_hidden_segment(rel_path):
    if not rel_path or rel_path == ".":
        return False
    for part in rel_path.replace("\\\\", "/").split("/"):
        if part.startswith("."):
            return True
    return False


def send_empty_response(handler, status_code, extra_headers=None):
    handler.send_response(status_code)
    handler.send_header("Content-Length", "0")
    handler.send_header("Access-Control-Allow-Origin", "*")
    handler.send_header("Cache-Control", "no-store, no-cache, must-revalidate")
    if extra_headers:
        for key, value in extra_headers.items():
            handler.send_header(key, value)
    handler.end_headers()


def serve_file_with_range(handler, filepath, head_only=False):
    ctype = detect_mime_type(filepath)
    try:
        file_size = os.path.getsize(filepath)
        range_header = handler.headers.get("Range")

        start = 0
        end = file_size - 1
        status_code = 200

        if range_header and range_header.startswith("bytes="):
            match = re.fullmatch(r"bytes=(\\d*)-(\\d*)", range_header.strip())
            if not match:
                send_empty_response(handler, 416, {"Content-Range": f"bytes */{file_size}"})
                return
            s_str, e_str = match.groups()
            if not s_str and not e_str:
                send_empty_response(handler, 416, {"Content-Range": f"bytes */{file_size}"})
                return
            if file_size == 0:
                send_empty_response(handler, 416, {"Content-Range": "bytes */0"})
                return
            if s_str:
                start = int(s_str)
                end = min(int(e_str), file_size - 1) if e_str else file_size - 1
            else:
                suffix_len = int(e_str)
                if suffix_len <= 0:
                    send_empty_response(handler, 416, {"Content-Range": f"bytes */{file_size}"})
                    return
                start = max(0, file_size - suffix_len)
                end = file_size - 1

            if start >= file_size or end >= file_size or start > end:
                send_empty_response(handler, 416, {"Content-Range": f"bytes */{file_size}"})
                return
            status_code = 206

        content_length = (end - start + 1) if file_size > 0 else 0
        handler.send_response(status_code)
        handler.send_header("Content-Type", ctype)
        handler.send_header("Content-Length", str(content_length))
        handler.send_header("Accept-Ranges", "bytes")
        handler.send_header("Access-Control-Allow-Origin", "*")
        handler.send_header("Cache-Control", "no-store, no-cache, must-revalidate")

        if filepath.lower().endswith(".apk"):
            filename = os.path.basename(filepath)
            handler.send_header("Content-Disposition", f'attachment; filename="{filename}"')

        if status_code == 206:
            handler.send_header("Content-Range", f"bytes {start}-{end}/{file_size}")

        handler.end_headers()

        if not head_only and content_length > 0:
            with open(filepath, "rb") as f:
                f.seek(start)
                remaining = content_length
                bufsize = 64 * 1024
                while remaining > 0:
                    chunk = f.read(min(remaining, bufsize))
                    if not chunk:
                        break
                    handler.wfile.write(chunk)
                    remaining -= len(chunk)
    except Exception as exc:
        if "Broken pipe" not in str(exc) and "Connection reset" not in str(exc):
            handler.send_error(500, f"Error: {exc}")


class StaticPreviewHandler(http.server.BaseHTTPRequestHandler):
    root_dir = "."

    def do_HEAD(self):
        self.handle_request(head_only=True)

    def do_GET(self):
        self.handle_request(head_only=False)

    def handle_request(self, head_only=False):
        parsed = urllib.parse.urlsplit(self.path)
        raw_path = parsed.path or "/"
        url_path = urllib.parse.unquote(raw_path)

        rel = url_path.lstrip("/")
        if has_hidden_segment(rel):
            self.send_error(404, "Not Found")
            return

        root_real = os.path.realpath(self.root_dir)
        target = os.path.realpath(os.path.join(root_real, rel))
        if os.path.commonpath([root_real, target]) != root_real:
            self.send_error(404, "Not Found")
            return
        resolved_rel = os.path.relpath(target, root_real)
        if has_hidden_segment(resolved_rel):
            self.send_error(404, "Not Found")
            return

        if url_path == "/favicon.ico" and not os.path.isfile(target):
            send_empty_response(self, 204)
            return

        if os.path.isdir(target):
            if not url_path.endswith("/"):
                location = f"{raw_path}/"
                if parsed.query:
                    location = f"{location}?{parsed.query}"
                send_empty_response(self, 301, {"Location": location})
                return
            target = os.path.realpath(os.path.join(target, "index.html"))
            if os.path.commonpath([root_real, target]) != root_real or has_hidden_segment(
                os.path.relpath(target, root_real)
            ):
                self.send_error(404, "Not Found")
                return

        if not os.path.isfile(target):
            self.send_error(404, "Not Found")
            return

        serve_file_with_range(self, target, head_only=head_only)


class ReuseAddressServer(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", required=True, help="Static site root directory")
    parser.add_argument("--host", default="127.0.0.1", help="Bind address (default: 127.0.0.1)")
    parser.add_argument("--port", type=int, default=8444, help="Bind port (default: 8444)")
    args = parser.parse_args()

    StaticPreviewHandler.root_dir = os.path.realpath(args.root)
    server = ReuseAddressServer((args.host, args.port), StaticPreviewHandler)
    print(f"Serving {StaticPreviewHandler.root_dir} on http://{args.host}:{args.port}", flush=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
"""


def run_cmd(args, cwd=None, check=True, timeout=15):
    return subprocess.run(
        args,
        cwd=cwd,
        capture_output=True,
        text=True,
        timeout=timeout,
        check=check,
    )


def git_value(workspace, args):
    try:
        res = run_cmd(["git", *args], cwd=workspace, check=False, timeout=5)
        if res.returncode == 0:
            return res.stdout.strip()
    except (OSError, subprocess.SubprocessError):
        pass
    return ""


def sanitize_slug(raw):
    cleaned = re.sub(r"[^a-z0-9-]+", "-", raw.strip().lower())
    cleaned = re.sub(r"-{2,}", "-", cleaned).strip("-")
    return cleaned


def validate_slug(slug):
    if not slug or slug in (".", "..") or slug.startswith("."):
        raise ValueError(f"Invalid preview slug {slug!r}: must be non-empty and not start with '.'")
    if "/" in slug or "\\" in slug or not re.fullmatch(r"[a-z0-9][a-z0-9-]*", slug):
        raise ValueError(f"Invalid preview slug {slug!r}: use lowercase alphanumeric characters and '-' only")
    if slug in RESERVED_SLUGS:
        raise ValueError(f"Invalid preview slug {slug!r}: collides with reserved preview portal path")
    return slug


def normalize_unit_name(name):
    cleaned = name.strip()
    if cleaned.endswith(".service"):
        cleaned = cleaned[:-8]
    if not cleaned:
        raise ValueError("Service unit name cannot be empty")
    return cleaned


def resolve_git_metadata(workspace, explicit_slug, explicit_title):
    branch = git_value(workspace, ["rev-parse", "--abbrev-ref", "HEAD"]) or "HEAD"
    commit_full = git_value(workspace, ["rev-parse", "HEAD"])
    commit_short = git_value(workspace, ["rev-parse", "--short", "HEAD"]) or "unknown"
    commit_subject = git_value(workspace, ["log", "-1", "--pretty=%s"])

    if explicit_slug:
        slug = validate_slug(sanitize_slug(explicit_slug))
    else:
        if branch and branch != "HEAD":
            candidate = sanitize_slug(branch)
        else:
            candidate = sanitize_slug(f"commit-{commit_short}")
        if not candidate or candidate in RESERVED_SLUGS:
            candidate = sanitize_slug(f"preview-{commit_short}") or "preview"
        slug = validate_slug(candidate)

    title = explicit_title.strip() if explicit_title else ""
    if not title:
        title = commit_subject or (branch if branch != "HEAD" else slug)

    return {
        "slug": slug,
        "title": title,
        "branch": branch,
        "commit": commit_short,
        "commitFull": commit_full or commit_short,
    }


def read_png_dimensions(filepath):
    """Parse PNG width and height from the IHDR chunk using stdlib only."""
    try:
        with open(filepath, "rb") as f:
            header = f.read(24)
        if len(header) == 24 and header[:8] == b"\x89PNG\r\n\x1a\n" and header[12:16] == b"IHDR":
            width, height = struct.unpack(">II", header[16:24])
            return width, height
    except OSError:
        pass
    return None, None


def format_bundle_size(size_bytes):
    if size_bytes >= 1024 * 1024:
        return f"{size_bytes / (1024 * 1024):.2f} MiB"
    return f"{size_bytes / 1024:.1f} KiB"


def select_apk_source(workspace, spec):
    """Pick the newest existing APK between the direct Gradle output and staged build/apks/."""
    candidates = []
    for rel in (spec["gradle_path"], spec["staged_path"]):
        path = os.path.join(workspace, rel)
        if os.path.isfile(path):
            stat = os.stat(path)
            candidates.append((stat.st_mtime, path, stat))
    if not candidates:
        return None, None
    candidates.sort(key=lambda item: item[0], reverse=True)
    _, best_path, best_stat = candidates[0]
    return best_path, best_stat


def ensure_tree_permissions(root_path):
    """Ensure preview directories and files have standard readable permissions."""
    os.chmod(root_path, 0o755)
    for dirpath, dirnames, filenames in os.walk(root_path):
        os.chmod(dirpath, 0o755)
        for dirname in dirnames:
            os.chmod(os.path.join(dirpath, dirname), 0o755)
        for filename in filenames:
            filepath = os.path.join(dirpath, filename)
            if not os.path.islink(filepath):
                os.chmod(filepath, 0o644)


def atomic_write_text(dest_path, content, mode=0o644):
    parent = os.path.dirname(dest_path)
    os.makedirs(parent, mode=0o755, exist_ok=True)
    tmp_path = os.path.join(parent, f".{os.path.basename(dest_path)}.{os.getpid()}.tmp")
    with open(tmp_path, "w", encoding="utf-8") as f:
        f.write(content)
    os.chmod(tmp_path, mode)
    os.replace(tmp_path, dest_path)


def collect_and_stage_artifacts(workspace, stage_dir):
    """Copy built APKs, web distributions, and desktop screenshots into stage_dir."""
    apks_out_dir = os.path.join(stage_dir, "apks")
    shots_out_dir = os.path.join(stage_dir, "screenshots")

    apk_meta = {}
    apk_count = 0
    for spec in APK_SPECS:
        filename = spec["filename"]
        src_path, stat = select_apk_source(workspace, spec)
        if src_path and stat is not None:
            os.makedirs(apks_out_dir, mode=0o755, exist_ok=True)
            shutil.copy2(src_path, os.path.join(apks_out_dir, filename))
            mtime = int(stat.st_mtime)
            size_bytes = stat.st_size
            apk_meta[filename] = {
                "exists": True,
                "route": f"apks/{filename}",
                "sizeBytes": size_bytes,
                "sizeMiB": round(size_bytes / (1024 * 1024), 2),
                "mtime": mtime,
                "modifiedAt": datetime.datetime.fromtimestamp(mtime).strftime("%Y-%m-%d %H:%M:%S"),
                "packageId": spec["package_id"],
            }
            apk_count += 1
        else:
            apk_meta[filename] = {
                "exists": False,
                "route": f"apks/{filename}",
                "sizeBytes": 0,
                "sizeMiB": 0.0,
                "mtime": 0,
                "modifiedAt": None,
                "packageId": spec["package_id"],
            }

    web_meta = {}
    web_count = 0
    for spec in WEB_APP_SPECS:
        src_dir = os.path.join(workspace, spec["rel_dir"])
        index_path = os.path.join(src_dir, "index.html")
        if os.path.isfile(index_path):
            dest_dir = os.path.join(stage_dir, spec["id"])
            shutil.copytree(src_dir, dest_dir)
            stat = os.stat(index_path)
            mtime = int(stat.st_mtime)
            total_bytes = 0
            for root, _, files in os.walk(dest_dir):
                for fname in files:
                    try:
                        total_bytes += os.path.getsize(os.path.join(root, fname))
                    except OSError:
                        pass
            web_meta[spec["id"]] = {
                "exists": True,
                "group": spec["group"],
                "route": f"{spec['id']}/",
                "sizeBytes": total_bytes,
                "sizeKiB": round(total_bytes / 1024, 1),
                "sizeMiB": round(total_bytes / (1024 * 1024), 2),
                "mtime": mtime,
                "modifiedAt": datetime.datetime.fromtimestamp(mtime).strftime("%Y-%m-%d %H:%M:%S"),
            }
            web_count += 1
        else:
            web_meta[spec["id"]] = {
                "exists": False,
                "group": spec["group"],
                "route": f"{spec['id']}/",
                "sizeBytes": 0,
                "sizeKiB": 0.0,
                "sizeMiB": 0.0,
                "mtime": 0,
                "modifiedAt": None,
            }

    screenshot_meta = {}
    screenshot_count = 0
    for spec in SCREENSHOT_SPECS:
        filename = spec["filename"]
        src_path = os.path.join(workspace, "build/screenshots", filename)
        if os.path.isfile(src_path):
            os.makedirs(shots_out_dir, mode=0o755, exist_ok=True)
            shutil.copy2(src_path, os.path.join(shots_out_dir, filename))
            stat = os.stat(src_path)
            mtime = int(stat.st_mtime)
            size_bytes = stat.st_size
            width, height = read_png_dimensions(src_path)
            screenshot_meta[filename] = {
                "exists": True,
                "route": f"screenshots/{filename}",
                "sizeBytes": size_bytes,
                "sizeKiB": round(size_bytes / 1024, 1),
                "width": width,
                "height": height,
                "mtime": mtime,
                "modifiedAt": datetime.datetime.fromtimestamp(mtime).strftime("%Y-%m-%d %H:%M:%S"),
                "module": spec["module"],
            }
            screenshot_count += 1
        else:
            screenshot_meta[filename] = {
                "exists": False,
                "route": f"screenshots/{filename}",
                "sizeBytes": 0,
                "sizeKiB": 0.0,
                "width": None,
                "height": None,
                "mtime": 0,
                "modifiedAt": None,
                "module": spec["module"],
            }

    return {
        "counts": {
            "apks": apk_count,
            "webApps": web_count,
            "screenshots": screenshot_count,
        },
        "apks": apk_meta,
        "webApps": web_meta,
        "screenshots": screenshot_meta,
    }


def render_web_cards(specs, web_meta):
    cards = []
    for spec in specs:
        meta = web_meta[spec["id"]]
        if meta["exists"]:
            meta_line = (
                f"Bundle {format_bundle_size(meta['sizeBytes'])} &bull; "
                f"Built {html.escape(meta['modifiedAt'])}"
            )
            action_html = (
                f'<a href="{html.escape(meta["route"], quote=True)}" '
                f'class="{html.escape(spec["btn_class"], quote=True)}">'
                f'{html.escape(spec["btn_label"])}</a>'
            )
        else:
            meta_line = "Web bundle not built yet"
            action_html = '<span class="btn btn-secondary">Web bundle not built yet</span>'

        cards.append(
            f"""    <div class="card">
      <div class="card-header">
        <span class="card-title">{html.escape(spec['title'])}</span>
        <span class="badge {spec['badge_class']}">{html.escape(spec['badge'])}</span>
      </div>
      <p class="card-desc">{html.escape(spec['description'])}</p>
      <p class="card-meta">{meta_line}</p>
      {action_html}
    </div>"""
        )
    return "\n\n".join(cards)


def render_preview_html(manifest):
    apk_meta = manifest["apks"]
    web_meta = manifest["webApps"]
    screenshot_meta = manifest["screenshots"]

    apk_cards = []
    for spec in APK_SPECS:
        filename = spec["filename"]
        meta = apk_meta[filename]
        if meta["exists"]:
            meta_line = (
                f"Package: <code>{html.escape(spec['package_id'])}</code> &bull; "
                f"{meta['sizeMiB']:.2f} MiB &bull; Built {html.escape(meta['modifiedAt'])}"
            )
            action_html = (
                f'<a href="apks/{html.escape(filename, quote=True)}?v={meta["mtime"]}" '
                f'download="{html.escape(filename, quote=True)}" class="btn btn-download">'
                f"Download {html.escape(filename)}</a>"
            )
        else:
            meta_line = f"Package: <code>{html.escape(spec['package_id'])}</code> &bull; APK not built yet"
            action_html = '<span class="btn btn-secondary">APK not built yet</span>'

        apk_cards.append(
            f"""    <div class="card">
      <div class="card-header">
        <span class="card-title">{html.escape(spec['title'])}</span>
        <span class="badge {spec['badge_class']}">{html.escape(spec['badge'])}</span>
      </div>
      <p class="card-desc">{html.escape(spec['description'])}</p>
      <p class="card-meta">{meta_line}</p>
      {action_html}
    </div>"""
        )

    screenshot_cards = []
    for spec in SCREENSHOT_SPECS:
        filename = spec["filename"]
        meta = screenshot_meta[filename]
        if spec.get("optional") and not meta["exists"]:
            continue
        if meta["exists"]:
            dims = (
                f"{meta['width']}x{meta['height']} &bull; "
                if meta["width"] and meta["height"]
                else ""
            )
            meta_line = (
                f"Module: <code>{html.escape(spec['module'])}</code> &bull; "
                f"{dims}{meta['sizeKiB']:.1f} KiB &bull; Captured {html.escape(meta['modifiedAt'])}"
            )
            img_url = f"screenshots/{html.escape(filename, quote=True)}?v={meta['mtime']}"
            preview_html = (
                f'<a href="{img_url}" target="_blank" class="screenshot-frame">'
                f'<img src="{img_url}" alt="{html.escape(spec["title"], quote=True)}" loading="lazy">'
                f"</a>"
            )
        else:
            meta_line = f"Module: <code>{html.escape(spec['module'])}</code> &bull; Screenshot not captured yet"
            preview_html = '<span class="btn btn-secondary">Screenshot not captured yet</span>'

        screenshot_cards.append(
            f"""    <div class="card">
      <div class="card-header">
        <span class="card-title">{html.escape(spec['title'])}</span>
        <span class="badge {spec['badge_class']}">{html.escape(spec['badge'])}</span>
      </div>
      <p class="card-desc">{html.escape(spec['description'])}</p>
      <p class="card-meta">{meta_line}</p>
      {preview_html}
    </div>"""
        )

    summary_html = (
        f'<p class="subtitle">{html.escape(manifest["summary"])}</p>'
        if manifest.get("summary")
        else '<p class="subtitle">Static PR sample build &amp; visual review portal</p>'
    )
    core_web_joined = render_web_cards([s for s in WEB_APP_SPECS if s["group"] == "core"], web_meta)
    showcase_web_joined = render_web_cards([s for s in WEB_APP_SPECS if s["group"] == "showcase"], web_meta)
    apk_joined = "\n\n".join(apk_cards)
    shots_joined = "\n\n".join(screenshot_cards)

    return f"""<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
  <title>{html.escape(manifest['title'])} &mdash; Birch PR Preview</title>
  <style>
{SHARED_PORTAL_CSS}
  </style>
</head>
<body>
  <nav class="nav-bar">
    <a href="../" class="back-link">&larr; All PR Previews</a>
  </nav>

  <header>
    <h1>{html.escape(manifest['title'])}</h1>
    {summary_html}
    <div class="meta-pills">
      <span class="pill">Branch: <code>{html.escape(manifest['branch'])}</code></span>
      <span class="pill">Commit: <code>{html.escape(manifest['commit'])}</code></span>
      <span class="pill">Built: {html.escape(manifest['builtAt'])}</span>
    </div>
  </header>

  <div class="section-title">Android APK Downloads (Direct Install)</div>
  <div class="grid">
{apk_joined}
  </div>

  <div class="section-title">Core Parity Web Samples (4-Screen Gallery)</div>
  <div class="grid">
{core_web_joined}
  </div>

  <div class="section-title">Feature Showcase Web Apps (Interop &amp; Views)</div>
  <div class="grid">
{showcase_web_joined}
  </div>

  <div class="section-title">Desktop Sample Screenshots (Linux x64 Builds)</div>
  <div class="grid">
{shots_joined}
  </div>

  <footer>
    Birch Framework &bull; Static Tailscale Preview &bull;
    <a href="manifest.json">manifest.json</a>
  </footer>
</body>
</html>
"""


def scan_published_previews(site_root):
    """Collect published preview manifests from immediate non-hidden subdirectories."""
    previews = []
    if not os.path.isdir(site_root):
        return previews

    for entry in os.scandir(site_root):
        if entry.name.startswith(".") or not entry.is_dir(follow_symlinks=False):
            continue
        manifest_path = os.path.join(entry.path, "manifest.json")
        if not os.path.isfile(manifest_path):
            continue
        try:
            with open(manifest_path, "r", encoding="utf-8") as f:
                data = json.load(f)
        except (OSError, json.JSONDecodeError):
            continue
        previews.append(
            {
                "slug": data.get("slug") or entry.name,
                "title": data.get("title") or entry.name,
                "summary": data.get("summary") or "",
                "branch": data.get("branch") or "",
                "commit": data.get("commit") or "",
                "builtAt": data.get("builtAt") or "",
                "builtAtEpoch": int(data.get("builtAtEpoch") or 0),
                "counts": data.get("counts") or {"apks": 0, "webApps": 0, "screenshots": 0},
                "route": f"{entry.name}/",
            }
        )

    previews.sort(key=lambda item: (item["builtAtEpoch"], item["slug"]), reverse=True)
    return previews


def regenerate_root_index(site_root):
    os.makedirs(site_root, mode=0o755, exist_ok=True)
    os.chmod(site_root, 0o755)
    previews = scan_published_previews(site_root)
    now_str = datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S")

    root_manifest = {
        "status": "ok",
        "generatedAt": now_str,
        "count": len(previews),
        "previews": previews,
    }
    atomic_write_text(
        os.path.join(site_root, "manifest.json"),
        json.dumps(root_manifest, indent=2) + "\n",
    )

    if previews:
        cards = []
        for item in previews:
            counts = item["counts"]
            summary_line = (
                f'<p class="card-desc">{html.escape(item["summary"])}</p>'
                if item.get("summary")
                else ""
            )
            route = html.escape(item["route"], quote=True)
            cards.append(
                f"""    <div class="card">
      <div class="card-header">
        <span class="card-title">{html.escape(item['title'])}</span>
        <span class="badge badge-birch">{html.escape(item['branch'] or item['slug'])}</span>
      </div>
      {summary_line}
      <p class="card-meta">
        Slug: <code>{html.escape(item['slug'])}</code> &bull;
        Commit: <code>{html.escape(item['commit'])}</code> &bull;
        Built {html.escape(item['builtAt'])}
      </p>
      <p class="card-meta">
        {int(counts.get('apks', 0))} APKs &bull;
        {int(counts.get('webApps', 0))} Web Apps &bull;
        {int(counts.get('screenshots', 0))} Screenshots
      </p>
      <a href="{route}" class="btn">Open Preview</a>
    </div>"""
            )
        content_html = f'<div class="grid">\n{chr(10).join(cards)}\n  </div>'
    else:
        content_html = '<div class="empty-state">No PR previews published yet.</div>'

    root_html = f"""<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
  <title>Birch PR Previews</title>
  <style>
{SHARED_PORTAL_CSS}
  </style>
</head>
<body>
  <header>
    <h1>Birch PR Previews</h1>
    <p class="subtitle">Static sample builds, Android APKs &amp; desktop screenshots hosted on Tailscale</p>
    <div class="meta-pills">
      <span class="pill">{len(previews)} Preview(s)</span>
      <span class="pill">Updated: {html.escape(now_str)}</span>
    </div>
  </header>

  <div class="section-title">Published Branch Previews</div>
  {content_html}

  <footer>
    Birch Framework &bull; Static Tailscale Hosting &bull;
    <a href="manifest.json">manifest.json</a>
  </footer>
</body>
</html>
"""
    atomic_write_text(os.path.join(site_root, "index.html"), root_html)
    return previews


def swap_staged_preview(site_root, slug, stage_dir):
    dest_dir = os.path.join(site_root, slug)
    backup_dir = None
    if os.path.lexists(dest_dir):
        backup_dir = os.path.join(site_root, f".old-{slug}-{os.getpid()}")
        if os.path.exists(backup_dir):
            shutil.rmtree(backup_dir)
        os.replace(dest_dir, backup_dir)
    try:
        os.replace(stage_dir, dest_dir)
    except Exception:
        if backup_dir and os.path.exists(backup_dir) and not os.path.exists(dest_dir):
            os.replace(backup_dir, dest_dir)
        raise
    if backup_dir and os.path.exists(backup_dir):
        shutil.rmtree(backup_dir, ignore_errors=True)
    return dest_dir


def probe_local_manifest(local_port):
    url = f"http://127.0.0.1:{local_port}/manifest.json"
    req = urllib.request.Request(url, method="GET")
    try:
        with urllib.request.urlopen(req, timeout=2) as resp:
            return resp.status == 200
    except (urllib.error.URLError, OSError):
        return False


def read_unit_properties(unit_name):
    res = run_cmd(
        [
            "systemctl",
            "--user",
            "show",
            f"{unit_name}.service",
            "-p",
            "ActiveState",
            "-p",
            "WorkingDirectory",
            "-p",
            "ExecStart",
        ],
        check=False,
        timeout=5,
    )
    props = {}
    if res.returncode != 0:
        return props
    for line in res.stdout.splitlines():
        if "=" in line:
            key, val = line.split("=", 1)
            props[key.strip()] = val.strip()
    return props


def ensure_local_static_server(site_root, local_port, service_unit):
    """Install standalone server script in <site-root>/.server and run it via systemd --user."""
    abs_root = os.path.realpath(site_root)
    server_dir = os.path.join(abs_root, ".server")
    server_script = os.path.join(server_dir, "static_server.py")

    os.makedirs(server_dir, mode=0o755, exist_ok=True)
    os.chmod(server_dir, 0o755)

    script_changed = True
    if os.path.isfile(server_script):
        try:
            with open(server_script, "r", encoding="utf-8") as f:
                if f.read() == STATIC_SERVER_SCRIPT:
                    script_changed = False
        except OSError:
            pass

    if script_changed:
        atomic_write_text(server_script, STATIC_SERVER_SCRIPT, mode=0o755)
    else:
        os.chmod(server_script, 0o755)

    unit_name = normalize_unit_name(service_unit)
    props = read_unit_properties(unit_name)
    exec_start = props.get("ExecStart", "")
    working_dir = props.get("WorkingDirectory", "")
    already_matching = (
        not script_changed
        and props.get("ActiveState") == "active"
        and (os.path.realpath(working_dir) == abs_root if working_dir else False)
        and server_script in exec_start
        and f"--port {local_port}" in exec_start
        and probe_local_manifest(local_port)
    )
    if already_matching:
        return False

    run_cmd(["systemctl", "--user", "stop", f"{unit_name}.service"], check=False, timeout=10)
    run_cmd(["systemctl", "--user", "reset-failed", f"{unit_name}.service"], check=False, timeout=5)

    start_res = run_cmd(
        [
            "systemd-run",
            "--user",
            f"--unit={unit_name}",
            "--description=Birch PR Previews Static HTTP Server",
            f"--working-directory={abs_root}",
            "--property=Restart=on-failure",
            "--property=RestartSec=2",
            "/usr/bin/python3",
            server_script,
            "--root",
            abs_root,
            "--host",
            "127.0.0.1",
            "--port",
            str(local_port),
        ],
        check=False,
        timeout=15,
    )
    if start_res.returncode != 0:
        err = (start_res.stderr or start_res.stdout or "").strip()
        raise RuntimeError(f"`systemd-run --user --unit={unit_name}` failed: {err}")

    deadline = time.monotonic() + 5.0
    while time.monotonic() < deadline:
        if probe_local_manifest(local_port):
            return True
        time.sleep(0.1)

    logs_res = run_cmd(
        ["journalctl", "--user", "-u", f"{unit_name}.service", "-n", "20", "--no-pager"],
        check=False,
        timeout=5,
    )
    logs = (logs_res.stdout or logs_res.stderr or "").strip()
    raise RuntimeError(
        f"Static HTTP server `{unit_name}.service` did not become ready on 127.0.0.1:{local_port}.\n{logs}"
    )


def detect_tailscale_host():
    """Return the host's MagicDNS name (preferred for Tailscale HTTPS) or IPv4 address."""
    try:
        res = run_cmd(["tailscale", "status", "--json"], check=False, timeout=5)
        if res.returncode == 0 and res.stdout.strip():
            status = json.loads(res.stdout)
            dns_name = (status.get("Self") or {}).get("DNSName") or ""
            dns_name = dns_name.strip().rstrip(".")
            if dns_name:
                return dns_name, True
    except (OSError, subprocess.SubprocessError, json.JSONDecodeError):
        pass

    try:
        res = run_cmd(["tailscale", "ip", "-4"], check=False, timeout=5)
        if res.returncode == 0:
            for line in res.stdout.splitlines():
                ip = line.strip()
                if ip:
                    return ip, False
    except (OSError, subprocess.SubprocessError):
        pass

    env_host = os.environ.get("BIRCH_TAILSCALE_HOST", "").strip()
    if env_host:
        return env_host, False
    return "127.0.0.1", False


def read_tailscale_serve_status():
    res = run_cmd(["tailscale", "serve", "status", "--json"], check=False, timeout=5)
    if res.returncode != 0:
        err = (res.stderr or res.stdout or "").strip()
        raise RuntimeError(f"`tailscale serve status --json` failed: {err}")
    if not res.stdout.strip():
        return {}
    return json.loads(res.stdout)


def ensure_tailscale_serve(https_port, local_port):
    target_url = f"http://127.0.0.1:{local_port}"
    status = read_tailscale_serve_status()
    web = status.get("Web") or {}

    port_suffix = f":{https_port}"
    matching_entries = [(k, v) for k, v in web.items() if k.endswith(port_suffix)]

    if https_port == 443:
        for host_port, entry in matching_entries:
            handlers = (entry or {}).get("Handlers") or {}
            root_handler = handlers.get("/") or {}
            existing_proxy = (root_handler.get("Proxy") or "").rstrip("/")
            if existing_proxy != target_url or len(handlers) > 1:
                raise RuntimeError(
                    f"Refusing to modify Tailscale Serve port 443 ({host_port} already serves "
                    f"{json.dumps(handlers)}). Use a dedicated port such as --https-port 8443."
                )

    for _, entry in matching_entries:
        handlers = (entry or {}).get("Handlers") or {}
        root_handler = handlers.get("/") or {}
        existing_proxy = (root_handler.get("Proxy") or "").rstrip("/")
        if existing_proxy == target_url and len(handlers) == 1:
            return False

    res = run_cmd(
        ["tailscale", "serve", "--bg", f"--https={https_port}", target_url],
        check=False,
        timeout=20,
    )
    if res.returncode != 0:
        err = (res.stderr or res.stdout or "").strip()
        raise RuntimeError(f"`tailscale serve --bg --https={https_port} {target_url}` failed: {err}")
    return True


def build_urls(host_name, https_port, slug):
    port_part = "" if https_port == 443 else f":{https_port}"
    index_url = f"https://{host_name}{port_part}/"
    preview_url = f"{index_url}{slug}/" if slug else index_url
    manifest_url = f"{preview_url}manifest.json"
    return index_url, preview_url, manifest_url


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--workspace",
        default=os.environ.get("BIRCH_WORKSPACE_DIR", os.getcwd()),
        help="Birch repository root path (default: $BIRCH_WORKSPACE_DIR or cwd)",
    )
    parser.add_argument(
        "--site-root",
        default=os.environ.get("BIRCH_PREVIEWS_DIR", os.path.expanduser("~/.local/share/birch-previews")),
        help="Static preview root directory (default: $BIRCH_PREVIEWS_DIR or ~/.local/share/birch-previews)",
    )
    parser.add_argument(
        "--slug",
        default=None,
        help="Subdirectory slug under --site-root (default: sanitized current git branch)",
    )
    parser.add_argument("--title", default=None, help="Display title (default: latest git commit subject)")
    parser.add_argument("--summary", default="", help="Optional summary shown in the preview header")
    parser.add_argument(
        "--https-port",
        type=int,
        default=8443,
        help="Tailscale HTTPS serve port (default: 8443; port 443 is guarded against clobbering)",
    )
    parser.add_argument(
        "--local-port",
        type=int,
        default=8444,
        help="Loopback port on 127.0.0.1 for the static file server (default: 8444)",
    )
    parser.add_argument(
        "--service-unit",
        default="birch-pr-previews",
        help="systemd --user unit name for the loopback static file server (default: birch-pr-previews)",
    )
    parser.add_argument(
        "--no-serve",
        action="store_true",
        help="Generate static site files without starting systemd service or calling `tailscale serve`",
    )
    parser.add_argument(
        "--list",
        action="store_true",
        help="List published previews under --site-root as JSON and exit",
    )
    parser.add_argument(
        "--prune",
        default=None,
        metavar="SLUG",
        help="Delete <site-root>/<SLUG>, regenerate the root index, and exit",
    )
    return parser.parse_args()


def main():
    args = parse_args()
    workspace = os.path.abspath(args.workspace)
    site_root = os.path.abspath(os.path.expanduser(args.site_root))

    if args.list:
        previews = scan_published_previews(site_root)
        print(json.dumps({"siteRoot": site_root, "count": len(previews), "previews": previews}, indent=2))
        return 0

    if args.prune is not None:
        slug = validate_slug(args.prune.strip())
        target = os.path.join(site_root, slug)
        removed = False
        if os.path.lexists(target):
            shutil.rmtree(target)
            removed = True
        remaining = regenerate_root_index(site_root)
        print(
            json.dumps(
                {
                    "siteRoot": site_root,
                    "pruned": slug,
                    "removed": removed,
                    "remainingCount": len(remaining),
                },
                indent=2,
            )
        )
        return 0

    git_meta = resolve_git_metadata(workspace, args.slug, args.title)
    slug = git_meta["slug"]

    os.makedirs(site_root, mode=0o755, exist_ok=True)
    os.chmod(site_root, 0o755)
    stage_dir = os.path.join(site_root, f".tmp-{slug}-{os.getpid()}")
    if os.path.exists(stage_dir):
        shutil.rmtree(stage_dir)
    os.makedirs(stage_dir, mode=0o755, exist_ok=True)

    try:
        artifacts = collect_and_stage_artifacts(workspace, stage_dir)
        now = datetime.datetime.now()
        manifest = {
            "status": "ok",
            "slug": slug,
            "title": git_meta["title"],
            "summary": args.summary.strip(),
            "branch": git_meta["branch"],
            "commit": git_meta["commit"],
            "commitFull": git_meta["commitFull"],
            "builtAt": now.strftime("%Y-%m-%d %H:%M:%S"),
            "builtAtEpoch": int(now.timestamp()),
            "counts": artifacts["counts"],
            "apks": artifacts["apks"],
            "webApps": artifacts["webApps"],
            "screenshots": artifacts["screenshots"],
        }
        atomic_write_text(
            os.path.join(stage_dir, "manifest.json"),
            json.dumps(manifest, indent=2) + "\n",
        )
        atomic_write_text(
            os.path.join(stage_dir, "index.html"),
            render_preview_html(manifest),
        )
        ensure_tree_permissions(stage_dir)
        preview_dir = swap_staged_preview(site_root, slug, stage_dir)
    except Exception:
        shutil.rmtree(stage_dir, ignore_errors=True)
        raise

    regenerate_root_index(site_root)

    host_name, _ = detect_tailscale_host()
    served = False
    unit_name = normalize_unit_name(args.service_unit)
    if not args.no_serve:
        ensure_local_static_server(site_root, args.local_port, unit_name)
        ensure_tailscale_serve(args.https_port, args.local_port)
        served = True

    index_url, preview_url, manifest_url = build_urls(host_name, args.https_port, slug)
    result = {
        "previewUrl": preview_url,
        "indexUrl": index_url,
        "manifestUrl": manifest_url,
        "localUrl": f"http://127.0.0.1:{args.local_port}/{slug}/",
        "serviceUnit": f"{unit_name}.service" if served else None,
        "siteRoot": site_root,
        "previewDir": preview_dir,
        "slug": slug,
        "branch": git_meta["branch"],
        "commit": git_meta["commit"],
        "counts": manifest["counts"],
        "served": served,
    }
    print(json.dumps(result, indent=2))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:
        print(f"error: {exc}", file=sys.stderr)
        sys.exit(1)
