"""MkDocs hooks keeping docs/toc.md as the single root file and single source of truth.

1. on_config: parses docs/toc.md into MkDocs's `nav` sidebar automatically.
2. on_files: turns docs/toc.md into a virtual `index.md` homepage so `docs/` needs no index.md.
3. on_post_build: publishes raw `llms.txt`, `toc.md`, and `**/*.md` into `site/` alongside the
   directory-URL HTML pages so LLMs and humans can both consume the hosted docs directly.
"""

from __future__ import annotations

import re
import shutil
from pathlib import Path

from mkdocs.structure.files import File

LINK_RE = re.compile(r"^\s*-\s+\[([^\]]+)\]\(([^)#]+)\)")
FENCE_RE = re.compile(r"^\s{0,3}(`{3,}|~{3,})")
SCHEME_RE = re.compile(r"^[a-zA-Z][a-zA-Z0-9+.-]*:")


def _parse_toc(toc_path: Path) -> list:
    nav: list = [{"Overview": "index.md"}]
    current_section: str | None = None
    current_items: list[dict[str, str]] = []

    def flush() -> None:
        nonlocal current_section, current_items
        if current_section is not None and current_items:
            nav.append({current_section: current_items})
        current_section = None
        current_items = []

    for line in toc_path.read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            flush()
            current_section = line[3:].strip()
            continue
        match = LINK_RE.match(line)
        if match:
            title, target = match.group(1).strip(), match.group(2).strip()
            if current_section is None:
                nav.append({title: target})
            else:
                current_items.append({title: target})

    flush()
    return nav


def on_config(config):
    toc_path = Path(config["docs_dir"]) / "toc.md"
    if toc_path.is_file():
        config["nav"] = _parse_toc(toc_path)
    return config


def on_files(files, config):
    toc_file = files.get_file_from_path("toc.md")
    if toc_file is not None:
        content = Path(toc_file.abs_src_path).read_text(encoding="utf-8")
        files.remove(toc_file)
        files.append(File.generated(config, "index.md", content=content))
    return files


def _find_matching_backticks(line: str, tick_pos: int) -> int:
    n = len(line)
    end_tick = tick_pos
    while end_tick < n and line[end_tick] == "`":
        end_tick += 1
    fence = line[tick_pos:end_tick]
    search_from = end_tick
    while search_from < n:
        candidate = line.find(fence, search_from)
        if candidate == -1:
            return -1
        after = candidate + len(fence)
        if (candidate == 0 or line[candidate - 1] != "`") and (after == n or line[after] != "`"):
            return after
        search_from = candidate + 1
    return -1


def _find_link_span(line: str, open_bracket: int) -> tuple[int, int] | None:
    n = len(line)
    i = open_bracket + 1
    depth = 1
    close_bracket = -1
    while i < n:
        ch = line[i]
        if ch == "\\" and i + 1 < n:
            i += 2
            continue
        if ch == "`":
            close_code = _find_matching_backticks(line, i)
            if close_code != -1:
                i = close_code
                continue
        if ch == "[":
            depth += 1
        elif ch == "]":
            depth -= 1
            if depth == 0:
                close_bracket = i
                break
        i += 1
    if close_bracket == -1 or close_bracket + 1 >= n or line[close_bracket + 1] != "(":
        return None
    p = close_bracket + 2
    paren_depth = 1
    while p < n:
        ch = line[p]
        if ch == "\\" and p + 1 < n:
            p += 2
            continue
        if ch == "(":
            paren_depth += 1
        elif ch == ")":
            paren_depth -= 1
            if paren_depth == 0:
                return close_bracket, p
        p += 1
    return None


def _rewrite_link(
    label: str,
    raw_dest: str,
    page_dir: Path,
    docs_dir: Path,
    repo_root: Path,
    repo_url: str,
) -> str:
    unchanged = f"[{label}]({raw_dest})"
    dest_stripped = raw_dest.strip()
    if not dest_stripped:
        return unchanged
    if dest_stripped.startswith("<"):
        close = dest_stripped.find(">")
        if close == -1:
            return unchanged
        raw_target = dest_stripped[1:close]
        suffix = dest_stripped[close + 1 :]
    else:
        parts = dest_stripped.split(None, 1)
        raw_target = parts[0]
        suffix = f" {parts[1]}" if len(parts) > 1 else ""
    if (
        not raw_target
        or raw_target.startswith(("#", "/", "//"))
        or SCHEME_RE.match(raw_target)
    ):
        return unchanged
    path_part, sep, frag_part = raw_target.partition("#")
    if not path_part:
        return unchanged
    try:
        target_path = (page_dir / path_part).resolve()
    except (OSError, ValueError):
        return unchanged
    if not target_path.exists() or target_path.is_relative_to(docs_dir):
        return unchanged
    try:
        rel_repo = target_path.relative_to(repo_root)
    except ValueError:
        return unchanged
    kind = "tree" if target_path.is_dir() else "blob"
    fragment = f"#{frag_part}" if sep else ""
    return f"[{label}]({repo_url}/{kind}/main/{rel_repo.as_posix()}{fragment}{suffix})"


def _rewrite_line_links(
    line: str,
    page_dir: Path,
    docs_dir: Path,
    repo_root: Path,
    repo_url: str,
) -> str:
    out: list[str] = []
    i = 0
    n = len(line)
    while i < n:
        ch = line[i]
        if ch == "\\" and i + 1 < n:
            out.append(line[i : i + 2])
            i += 2
            continue
        if ch == "`":
            close = _find_matching_backticks(line, i)
            if close != -1:
                out.append(line[i:close])
                i = close
                continue
        if ch == "!" and i + 1 < n and line[i + 1] == "[":
            out.append("![")
            i += 2
            continue
        if ch == "[":
            span = _find_link_span(line, i)
            if span is not None:
                close_bracket, close_paren = span
                label = line[i + 1 : close_bracket]
                raw_dest = line[close_bracket + 2 : close_paren]
                out.append(
                    _rewrite_link(label, raw_dest, page_dir, docs_dir, repo_root, repo_url)
                )
                i = close_paren + 1
                continue
        out.append(ch)
        i += 1
    return "".join(out)


def on_page_markdown(markdown: str, page, config, files) -> str:
    repo_url = (config.get("repo_url") or "").rstrip("/")
    if not repo_url:
        return markdown
    docs_dir = Path(config["docs_dir"]).resolve()
    repo_root = docs_dir.parent.resolve()
    page_dir = (docs_dir / page.file.src_path).parent.resolve()

    out_lines: list[str] = []
    fence_char: str | None = None
    fence_len = 0

    for line in markdown.splitlines(keepends=True):
        fence_match = FENCE_RE.match(line)
        if fence_char is None:
            if fence_match:
                marker = fence_match.group(1)
                fence_char, fence_len = marker[0], len(marker)
                out_lines.append(line)
                continue
        else:
            stripped = line.strip()
            if stripped and set(stripped) == {fence_char} and len(stripped) >= fence_len:
                fence_char, fence_len = None, 0
            out_lines.append(line)
            continue

        out_lines.append(
            _rewrite_line_links(line, page_dir, docs_dir, repo_root, repo_url)
        )

    return "".join(out_lines)


def on_post_build(config):
    docs_dir = Path(config["docs_dir"])
    site_dir = Path(config["site_dir"])
    repo_root = docs_dir.parent

    # Copy raw markdown files alongside directory-URL HTML pages for LLM consumption.
    for md_file in docs_dir.rglob("*.md"):
        rel = md_file.relative_to(docs_dir)
        dst = site_dir / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(md_file, dst)

    # Publish llms.txt at the site root with hosted URLs/paths.
    llms_src = repo_root / "llms.txt"
    if llms_src.is_file():
        repo_url = (config.get("repo_url") or "").rstrip("/")
        llms_text = (
            llms_src.read_text(encoding="utf-8")
            .replace("[docs/toc.md](docs/toc.md)", "[toc.md](toc.md)")
            .replace("(docs/toc.md)", "(toc.md)")
        )
        if repo_url:
            llms_text = llms_text.replace(
                "(README.md)", f"({repo_url}/blob/main/README.md)"
            ).replace(
                "(PROJECT.md)", f"({repo_url}/blob/main/PROJECT.md)"
            )
        (site_dir / "llms.txt").write_text(llms_text, encoding="utf-8")
