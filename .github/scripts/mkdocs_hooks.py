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
                "(README.md)", f"({repo_url}/blob/dev/README.md)"
            ).replace(
                "(PROJECT.md)", f"({repo_url}/blob/dev/PROJECT.md)"
            )
        (site_dir / "llms.txt").write_text(llms_text, encoding="utf-8")
