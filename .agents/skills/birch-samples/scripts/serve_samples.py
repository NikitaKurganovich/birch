import datetime
import html
import http.server
import json
import mimetypes
import os
import re
import socketserver
import struct
import subprocess
import threading
import urllib.parse

# Workspace root can be overridden when launched via systemd --user
WORKSPACE_DIR = os.path.abspath(os.environ.get("BIRCH_WORKSPACE_DIR", os.getcwd()))
NATIVE_WEB_DIR = os.path.join(WORKSPACE_DIR, "samples/native/web")
BIRCH_JS_DIR = os.path.join(WORKSPACE_DIR, "samples/birch/app/build/dist/js/productionExecutable")
BIRCH_WASM_DIR = os.path.join(WORKSPACE_DIR, "samples/birch/app/build/dist/wasmJs/productionExecutable")
APKS_DIR = os.path.join(WORKSPACE_DIR, "build/apks")
SCREENSHOTS_DIR = os.path.join(WORKSPACE_DIR, "build/screenshots")


def detect_tailscale_host():
    """Resolve this host's IPv4 Tailscale address via the tailscale CLI, with env fallback."""
    try:
        res = subprocess.run(
            ["tailscale", "ip", "-4"],
            capture_output=True,
            text=True,
            timeout=3,
            check=False,
        )
        if res.returncode == 0:
            for line in res.stdout.splitlines():
                ip = line.strip()
                if ip:
                    return ip
    except (OSError, subprocess.SubprocessError):
        pass
    env_host = os.environ.get("BIRCH_TAILSCALE_HOST", "").strip()
    if env_host:
        return env_host
    return "127.0.0.1"


DEFAULT_TAILSCALE_HOST = detect_tailscale_host()

mimetypes.init()
mimetypes.add_type("application/wasm", ".wasm")
mimetypes.add_type("application/javascript", ".js")
mimetypes.add_type("text/css", ".css")
mimetypes.add_type("image/png", ".png")
mimetypes.add_type("application/vnd.android.package-archive", ".apk")

APK_SPECS = [
    {
        "filename": "birch-sample-debug.apk",
        "title": "Birch Android Sample",
        "badge": "Birch View",
        "badge_class": "badge-birch",
        "package_id": "birch.sample.birchandroid",
        "description": "Birch Custom View on Android rendering reactive nodes and animations.",
    },
    {
        "filename": "native-sample-debug.apk",
        "title": "Native Android Sample",
        "badge": "Jetpack Compose",
        "badge_class": "badge-native",
        "package_id": "birch.sample.nativeandroid",
        "description": "Idiomatic Jetpack Compose equivalent implementation for side-by-side comparison.",
    },
]

SCREENSHOT_SPECS = [
    {
        "filename": "birch-gtk.png",
        "title": "Birch GTK4 Sample",
        "badge": "GTK4 Desktop",
        "badge_class": "badge-wasm",
        "module": ":samples:birch:gtk",
        "optional": False,
        "description": "Built Linux x64 GTK4 native widget sample rendered via BirchGtk and FlexLiteLayoutEngine.",
    },
    {
        "filename": "birch-raylib.png",
        "title": "Birch raylib Sample",
        "badge": "raylib Desktop",
        "badge_class": "badge-birch",
        "module": ":samples:birch:raylib",
        "optional": False,
        "description": "Built Linux x64 raylib immediate-mode sample rendered via BirchRaylib.",
    },
    {
        "filename": "native-desktop.png",
        "title": "Native Desktop Sample",
        "badge": "C11 + raylib",
        "badge_class": "badge-native",
        "module": "samples/native/desktop",
        "optional": True,
        "description": "Native C11 + raylib desktop reference build for visual parity comparison.",
    },
]


def extract_hostname(host_header):
    """Extract hostname without port from an HTTP Host header."""
    if not host_header:
        return DEFAULT_TAILSCALE_HOST
    value = host_header.strip()
    if value.startswith("["):
        end_bracket = value.find("]")
        if end_bracket != -1:
            return value[: end_bracket + 1]
    if ":" in value:
        return value.rsplit(":", 1)[0] or DEFAULT_TAILSCALE_HOST
    return value or DEFAULT_TAILSCALE_HOST


def get_apk_metadata():
    """Collect live file size, mtime, and existence metadata for staged APKs."""
    items = {}
    for spec in APK_SPECS:
        filename = spec["filename"]
        filepath = os.path.join(APKS_DIR, filename)
        if os.path.isfile(filepath):
            stat = os.stat(filepath)
            mtime = int(stat.st_mtime)
            size_bytes = stat.st_size
            items[filename] = {
                "exists": True,
                "sizeBytes": size_bytes,
                "sizeMiB": round(size_bytes / (1024 * 1024), 2),
                "mtime": mtime,
                "modifiedAt": datetime.datetime.fromtimestamp(mtime).strftime("%Y-%m-%d %H:%M:%S"),
                "packageId": spec["package_id"],
            }
        else:
            items[filename] = {
                "exists": False,
                "sizeBytes": 0,
                "sizeMiB": 0.0,
                "mtime": 0,
                "modifiedAt": None,
                "packageId": spec["package_id"],
            }
    return items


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


def get_screenshot_metadata():
    """Collect live size, PNG dimensions, mtime, and existence metadata for desktop screenshots."""
    items = {}
    for spec in SCREENSHOT_SPECS:
        filename = spec["filename"]
        filepath = os.path.join(SCREENSHOTS_DIR, filename)
        if os.path.isfile(filepath):
            stat = os.stat(filepath)
            mtime = int(stat.st_mtime)
            size_bytes = stat.st_size
            width, height = read_png_dimensions(filepath)
            items[filename] = {
                "exists": True,
                "sizeBytes": size_bytes,
                "sizeKiB": round(size_bytes / 1024, 1),
                "width": width,
                "height": height,
                "mtime": mtime,
                "modifiedAt": datetime.datetime.fromtimestamp(mtime).strftime("%Y-%m-%d %H:%M:%S"),
                "module": spec["module"],
            }
        else:
            items[filename] = {
                "exists": False,
                "sizeBytes": 0,
                "sizeKiB": 0.0,
                "width": None,
                "height": None,
                "mtime": 0,
                "modifiedAt": None,
                "module": spec["module"],
            }
    return items


def render_portal_html(host_header):
    """Render the Tailscale mobile showcase portal with live APK metadata and host-aware links."""
    hostname = extract_hostname(host_header)
    safe_host = html.escape(hostname, quote=True)
    apk_meta = get_apk_metadata()
    screenshot_meta = get_screenshot_metadata()

    apk_cards_html = []
    for spec in APK_SPECS:
        filename = spec["filename"]
        meta = apk_meta[filename]
        if meta["exists"]:
            meta_line = (
                f"Package: <code>{html.escape(spec['package_id'])}</code> &bull; "
                f"{meta['sizeMiB']:.2f} MiB &bull; Built {html.escape(meta['modifiedAt'])}"
            )
            action_html = (
                f'<a href="/apks/{html.escape(filename, quote=True)}?v={meta["mtime"]}" '
                f'download="{html.escape(filename, quote=True)}" class="btn btn-download">'
                f"Download {html.escape(filename)}</a>"
            )
        else:
            meta_line = f"Package: <code>{html.escape(spec['package_id'])}</code> &bull; Missing from build/apks/"
            action_html = '<span class="btn btn-secondary">APK not built yet</span>'

        apk_cards_html.append(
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

    cards_joined = "\n\n".join(apk_cards_html)
    screenshot_cards_html = []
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
            img_url = f"/screenshots/{html.escape(filename, quote=True)}?v={meta['mtime']}"
            preview_html = (
                f'<a href="{img_url}" target="_blank" class="screenshot-frame">'
                f'<img src="{img_url}" alt="{html.escape(spec["title"], quote=True)}" loading="lazy">'
                f"</a>"
            )
        else:
            meta_line = f"Module: <code>{html.escape(spec['module'])}</code> &bull; Missing from build/screenshots/"
            preview_html = '<span class="btn btn-secondary">Screenshot not captured yet</span>'

        screenshot_cards_html.append(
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

    screenshots_joined = "\n\n".join(screenshot_cards_html)
    url_8080 = f"http://{safe_host}:8080/"
    url_8081 = f"http://{safe_host}:8081/"
    url_8082 = f"http://{safe_host}:8082/"
    url_8083 = f"http://{safe_host}:8083/"

    return f"""<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
  <title>Birch vs Native Showcase</title>
  <style>
    :root {{
      --bg: #0f1115;
      --card-bg: #181b21;
      --card-border: #262a33;
      --accent: #10b981;
      --text-main: #f3f4f6;
      --text-muted: #9ca3af;
    }}
    * {{ box-sizing: border-box; margin: 0; padding: 0; }}
    body {{
      background: var(--bg);
      color: var(--text-main);
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      line-height: 1.5;
      padding: 20px 16px;
      max-width: 680px;
      margin: 0 auto;
    }}
    header {{ margin-bottom: 24px; text-align: center; }}
    h1 {{ font-size: 1.75rem; font-weight: 700; margin-bottom: 6px; }}
    .subtitle {{ color: var(--text-muted); font-size: 0.95rem; }}
    .badge {{
      display: inline-block; font-size: 0.72rem; font-weight: 600;
      padding: 2px 8px; border-radius: 9999px; text-transform: uppercase;
    }}
    .badge-birch {{ background: rgba(59, 130, 246, 0.15); color: #60a5fa; border: 1px solid rgba(59, 130, 246, 0.3); }}
    .badge-native {{ background: rgba(139, 92, 246, 0.15); color: #a78bfa; border: 1px solid rgba(139, 92, 246, 0.3); }}
    .badge-wasm {{ background: rgba(16, 185, 129, 0.15); color: #34d399; border: 1px solid rgba(16, 185, 129, 0.3); }}
    .section-title {{
      font-size: 0.8rem; font-weight: 600; margin: 24px 0 12px;
      color: var(--text-muted); text-transform: uppercase; letter-spacing: 0.05em;
    }}
    .grid {{ display: flex; flex-direction: column; gap: 12px; }}
    .card {{
      background: var(--card-bg); border: 1px solid var(--card-border);
      border-radius: 12px; padding: 16px; display: flex; flex-direction: column; gap: 8px;
    }}
    .card-header {{ display: flex; align-items: center; justify-content: space-between; }}
    .card-title {{ font-size: 1.1rem; font-weight: 600; }}
    .card-desc {{ font-size: 0.88rem; color: var(--text-muted); }}
    .card-meta {{ font-size: 0.8rem; color: #cbd5e1; }}
    .card-meta code {{ background: rgba(255, 255, 255, 0.08); padding: 1px 5px; border-radius: 4px; }}
    .btn {{
      display: inline-flex; align-items: center; justify-content: center; gap: 8px;
      background: var(--accent); color: #000; font-weight: 600; font-size: 0.95rem;
      padding: 12px 18px; border-radius: 8px; text-decoration: none; cursor: pointer;
      margin-top: 4px;
    }}
    .btn-secondary {{ background: #2a2f3b; color: var(--text-main); }}
    .btn-download {{ background: #2563eb; color: #fff; font-size: 1rem; }}
    .screenshot-frame {{ display: block; margin-top: 6px; }}
    .screenshot-frame img {{
      width: 100%; max-width: 420px; height: auto; display: block;
      border-radius: 8px; border: 1px solid var(--card-border); background: #0b0d11;
    }}
    .ports-list {{
      margin-top: 24px; padding: 16px; background: rgba(255, 255, 255, 0.03);
      border-radius: 10px; border: 1px solid var(--card-border); font-size: 0.88rem;
      color: var(--text-muted); display: flex; flex-direction: column; gap: 8px;
    }}
    .ports-list a {{ color: #60a5fa; text-decoration: underline; word-break: break-all; }}
    footer {{ margin-top: 32px; text-align: center; font-size: 0.8rem; color: #6b7280; }}
  </style>
</head>
<body>
  <header>
    <h1>Birch vs Native Showcase</h1>
    <p class="subtitle">Tailscale Local Test Portal &amp; Downloads</p>
  </header>

  <div class="section-title">Android APK Downloads (Direct Install)</div>
  <div class="grid">
{cards_joined}
  </div>

  <div class="section-title">Web Sample Apps (Run in Mobile Browser)</div>
  <div class="grid">
    <div class="card">
      <div class="card-header">
        <span class="card-title">Birch WasmJS</span>
        <span class="badge badge-wasm">Kotlin / Wasm</span>
      </div>
      <p class="card-desc">Kotlin/Wasm compiled web bundle running Canvas-free DOM Birch tree with WebAssembly.</p>
      <a href="/birch-wasm/" class="btn">Launch Birch Wasm</a>
    </div>

    <div class="card">
      <div class="card-header">
        <span class="card-title">Birch JS</span>
        <span class="badge badge-birch">Kotlin / JS</span>
      </div>
      <p class="card-desc">Kotlin/JS production bundle using identical Birch reactive tree and animation engine.</p>
      <a href="/birch-js/" class="btn">Launch Birch JS</a>
    </div>

    <div class="card">
      <div class="card-header">
        <span class="card-title">Native Web</span>
        <span class="badge badge-native">Vanilla ES6 + CSS</span>
      </div>
      <p class="card-desc">Zero-dependency vanilla JavaScript and CSS reference benchmark implementation.</p>
      <a href="/native/" class="btn btn-secondary">Launch Native Web</a>
    </div>
  </div>

  <div class="section-title">Desktop Sample Screenshots (Linux x64 Builds)</div>
  <div class="grid">
{screenshots_joined}
  </div>

  <div class="ports-list">
    <strong>Direct Port Mappings:</strong>
    <div>&bull; Unified Portal: <a href="{url_8080}">{url_8080}</a></div>
    <div>&bull; Native Web (Root): <a href="{url_8081}">{url_8081}</a></div>
    <div>&bull; Birch JS (Root): <a href="{url_8082}">{url_8082}</a></div>
    <div>&bull; Birch Wasm (Root): <a href="{url_8083}">{url_8083}</a></div>
  </div>

  <footer>Birch Framework &copy; 2026 &bull; Connected via Tailscale</footer>
</body>
</html>
"""


def is_within_directory(base_dir, target_path):
    base_real = os.path.realpath(base_dir)
    target_real = os.path.realpath(target_path)
    return os.path.commonpath([base_real, target_real]) == base_real


def send_empty_response(handler, status_code, extra_headers=None):
    handler.send_response(status_code)
    handler.send_header("Content-Length", "0")
    handler.send_header("Access-Control-Allow-Origin", "*")
    handler.send_header("Cache-Control", "no-store, no-cache, must-revalidate")
    if extra_headers:
        for key, value in extra_headers.items():
            handler.send_header(key, value)
    handler.end_headers()


def serve_file_with_range(handler, base_dir, filepath, head_only=False):
    if not is_within_directory(base_dir, filepath) or not os.path.isfile(filepath):
        handler.send_error(404, "File Not Found")
        return

    ctype, _ = mimetypes.guess_type(filepath)
    if not ctype:
        if filepath.endswith(".wasm"):
            ctype = "application/wasm"
        elif filepath.endswith(".apk"):
            ctype = "application/vnd.android.package-archive"
        else:
            ctype = "application/octet-stream"

    try:
        file_size = os.path.getsize(filepath)
        range_header = handler.headers.get("Range")

        start = 0
        end = file_size - 1
        status_code = 200

        if range_header and range_header.startswith("bytes="):
            match = re.match(r"bytes=(\d*)-(\d*)", range_header)
            if match:
                s_str, e_str = match.groups()
                if s_str:
                    start = int(s_str)
                    end = int(e_str) if e_str else file_size - 1
                elif e_str:
                    # Suffix byte range: last N bytes
                    suffix_len = int(e_str)
                    start = max(0, file_size - suffix_len)
                    end = file_size - 1
                if start >= file_size or end >= file_size or start > end:
                    send_empty_response(
                        handler,
                        416,
                        {"Content-Range": f"bytes */{file_size}"},
                    )
                    return
                status_code = 206

        content_length = end - start + 1
        handler.send_response(status_code)
        handler.send_header("Content-Type", ctype)
        handler.send_header("Content-Length", str(content_length))
        handler.send_header("Accept-Ranges", "bytes")
        handler.send_header("Access-Control-Allow-Origin", "*")
        handler.send_header("Cache-Control", "no-store, no-cache, must-revalidate")

        if filepath.endswith(".apk"):
            filename = os.path.basename(filepath)
            handler.send_header("Content-Disposition", f'attachment; filename="{filename}"')

        if status_code == 206:
            handler.send_header("Content-Range", f"bytes {start}-{end}/{file_size}")

        handler.end_headers()

        if not head_only:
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
    except Exception as e:
        if "Broken pipe" not in str(e) and "Connection reset" not in str(e):
            handler.send_error(500, f"Error: {e}")


class PortalHandler(http.server.SimpleHTTPRequestHandler):
    def do_HEAD(self):
        self.handle_request(head_only=True)

    def do_GET(self):
        self.handle_request(head_only=False)

    def handle_request(self, head_only=False):
        raw_path = self.path.split("?")[0]
        url_path = urllib.parse.unquote(raw_path)

        if url_path == "/favicon.ico":
            send_empty_response(self, 204)
            return

        if url_path == "/health":
            payload = json.dumps(
                {
                    "status": "ok",
                    "apks": get_apk_metadata(),
                    "screenshots": get_screenshot_metadata(),
                }
            ).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(payload)))
            self.send_header("Access-Control-Allow-Origin", "*")
            self.send_header("Cache-Control", "no-store, no-cache, must-revalidate")
            self.end_headers()
            if not head_only:
                self.wfile.write(payload)
            return

        if url_path == "/" or url_path == "/index.html":
            encoded = render_portal_html(self.headers.get("Host")).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(encoded)))
            self.send_header("Access-Control-Allow-Origin", "*")
            self.send_header("Cache-Control", "no-store, no-cache, must-revalidate")
            self.end_headers()
            if not head_only:
                self.wfile.write(encoded)
            return

        if url_path.startswith("/apks/"):
            filename = os.path.basename(url_path)
            target = os.path.join(APKS_DIR, filename)
            return serve_file_with_range(self, APKS_DIR, target, head_only)

        if url_path.startswith("/screenshots/"):
            filename = os.path.basename(url_path)
            target = os.path.join(SCREENSHOTS_DIR, filename)
            return serve_file_with_range(self, SCREENSHOTS_DIR, target, head_only)

        routes = [
            ("/native", NATIVE_WEB_DIR),
            ("/birch-js", BIRCH_JS_DIR),
            ("/birch-wasm", BIRCH_WASM_DIR),
        ]
        for prefix, base_dir in routes:
            if url_path == prefix:
                send_empty_response(self, 301, {"Location": f"{prefix}/"})
                return
            if url_path.startswith(f"{prefix}/"):
                rel = url_path[len(f"{prefix}/"):]
                if not rel or rel.endswith("/"):
                    rel = os.path.join(rel, "index.html")
                target = os.path.normpath(os.path.join(base_dir, rel))
                return serve_file_with_range(self, base_dir, target, head_only)

        self.send_error(404, "Not Found")


class DirectDirHandler(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *args, directory=None, **kwargs):
        self.target_dir = directory
        super().__init__(*args, directory=directory, **kwargs)

    def do_HEAD(self):
        self.handle_direct(head_only=True)

    def do_GET(self):
        self.handle_direct(head_only=False)

    def handle_direct(self, head_only=False):
        raw_path = self.path.split("?")[0]
        url_path = urllib.parse.unquote(raw_path).lstrip("/")
        if url_path == "favicon.ico":
            send_empty_response(self, 204)
            return
        if not url_path or url_path.endswith("/"):
            url_path = os.path.join(url_path, "index.html")
        filepath = os.path.normpath(os.path.join(self.target_dir, url_path))
        serve_file_with_range(self, self.target_dir, filepath, head_only)


def make_direct_handler(directory):
    return lambda *args, **kwargs: DirectDirHandler(*args, directory=directory, **kwargs)


class ReuseAddressServer(socketserver.ThreadingTCPServer):
    allow_reuse_address = True


def start_server(port, handler_class, name):
    try:
        server = ReuseAddressServer(("0.0.0.0", port), handler_class)
        print(f"[{name}] Listening on 0.0.0.0:{port}...", flush=True)
        server.serve_forever()
    except Exception as e:
        print(f"[{name}] Failed to start on {port}: {e}", flush=True)


if __name__ == "__main__":
    t0 = threading.Thread(target=start_server, args=(8080, PortalHandler, "Portal-Hub"), daemon=True)
    t1 = threading.Thread(target=start_server, args=(8081, make_direct_handler(NATIVE_WEB_DIR), "Native-Web"), daemon=True)
    t2 = threading.Thread(target=start_server, args=(8082, make_direct_handler(BIRCH_JS_DIR), "Birch-JS"), daemon=True)
    t3 = threading.Thread(target=start_server, args=(8083, make_direct_handler(BIRCH_WASM_DIR), "Birch-Wasm"), daemon=True)

    t0.start()
    t1.start()
    t2.start()
    t3.start()

    print("All servers started on ports 8080, 8081, 8082, 8083.", flush=True)
    t0.join()
