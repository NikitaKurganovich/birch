#!/usr/bin/env python3
"""Unit tests for PR sample planning, portable packaging helpers, and Pages/Release publishing."""

from __future__ import annotations

import json
import os
import stat
import subprocess
import sys
import tempfile
import time
import unittest
from pathlib import Path
from unittest import mock

SCRIPTS_DIR = Path(__file__).resolve().parent.parent
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

import package_desktop  # noqa: E402
import pr_samples_plan  # noqa: E402
import pr_samples_publish  # noqa: E402


class TestPrSamplesPlan(unittest.TestCase):
    def test_parse_skip_flags_case_and_boundaries(self) -> None:
        msg = (
            "feat: polish widgets\n\n"
            "Skip android --no-android and --NO-MacOS.\n"
            "Ignore foo--no-web and --no-linux-extra and --no-verify.\n"
            "Keep --NO-JVM and --NO-NATIVE-ANDROID!"
        )
        flags = pr_samples_plan.parse_skip_flags(msg)
        self.assertEqual(
            flags,
            ["--NO-ANDROID", "--NO-JVM", "--NO-MACOS", "--NO-NATIVE-ANDROID"],
        )

    def test_no_host_and_no_samples_aliases(self) -> None:
        for flag in ("--NO-HOST", "--NO-SAMPLES", "--no-host"):
            outputs, meta = pr_samples_plan.compute_plan(
                commit_message=f"docs: update readme\n\n{flag}",
                pr_number=12,
                pr_title="Docs update",
                pr_url="https://github.com/o/r/pull/12",
                branch="docs/readme",
                head_sha="abcdef1234567",
            )
            self.assertEqual(outputs["should_publish"], "false")
            self.assertEqual(outputs["skip_reason"], "no-host")
            self.assertEqual(outputs["build_web"], "false")
            self.assertEqual(outputs["build_android"], "false")
            self.assertEqual(outputs["build_linux"], "false")
            self.assertEqual(outputs["build_macos"], "false")
            self.assertEqual(outputs["build_windows"], "false")
            self.assertFalse(meta["shouldPublish"])

    def test_no_desktop_and_no_screenshots(self) -> None:
        outputs, meta = pr_samples_plan.compute_plan(
            commit_message="chore: web & android only --NO-DESKTOP",
            pr_number=5,
            pr_title="Web + Android",
            pr_url="",
            branch="feat/web",
            head_sha="1111111222222",
        )
        self.assertEqual(outputs["should_publish"], "true")
        self.assertEqual(outputs["build_web"], "true")
        self.assertEqual(outputs["build_android"], "true")
        self.assertEqual(outputs["build_linux"], "false")
        self.assertEqual(outputs["build_macos"], "false")
        self.assertEqual(outputs["build_windows"], "false")
        self.assertEqual(outputs["capture_screenshots"], "false")
        self.assertEqual(meta["skippedTargets"]["linux"]["birch-gtk"], "--NO-DESKTOP")

        outputs2, _ = pr_samples_plan.compute_plan(
            commit_message="chore: linux binary only --NO-SCREENSHOTS",
            pr_number=5,
            pr_title="Linux no shots",
            pr_url="",
            branch="feat/linux",
            head_sha="1111111222222",
        )
        self.assertEqual(outputs2["build_linux"], "true")
        self.assertEqual(outputs2["capture_screenshots"], "false")

    def test_sample_level_flags_and_all_skipped(self) -> None:
        outputs, meta = pr_samples_plan.compute_plan(
            commit_message="test --NO-CORE --NO-VIEWS --NO-INTEROP --NO-NATIVE-ANDROID",
            pr_number=9,
            pr_title="Native web only",
            pr_url="",
            branch="feat/native-web",
            head_sha="9999999",
        )
        self.assertEqual(outputs["should_publish"], "true")
        self.assertEqual(outputs["build_web"], "true")
        self.assertEqual(outputs["web_targets"], "native")
        self.assertEqual(outputs["build_android"], "false")
        self.assertEqual(outputs["build_linux"], "false")
        self.assertEqual(outputs["build_macos"], "false")
        self.assertEqual(outputs["build_windows"], "false")
        self.assertEqual(meta["skippedTargets"]["android"]["native"], "--NO-NATIVE-ANDROID")

        outputs_all, _ = pr_samples_plan.compute_plan(
            commit_message="--NO-CORE --NO-VIEWS --NO-INTEROP --NO-NATIVE-ANDROID --NO-NATIVE-WEB",
            pr_number=9,
            pr_title="All skipped",
            pr_url="",
            branch="feat/none",
            head_sha="9999999",
        )
        self.assertEqual(outputs_all["should_publish"], "false")
        self.assertEqual(outputs_all["skip_reason"], "all-targets-skipped")

    def test_draft_and_fork_guards_and_cli(self) -> None:
        out_draft, _ = pr_samples_plan.compute_plan(
            commit_message="wip",
            pr_number=7,
            pr_title="Draft",
            pr_url="",
            branch="wip",
            head_sha="aaaaaaa",
            is_draft=True,
        )
        self.assertEqual(out_draft["should_publish"], "false")
        self.assertEqual(out_draft["skip_reason"], "draft")

        out_fork, _ = pr_samples_plan.compute_plan(
            commit_message="contrib",
            pr_number=8,
            pr_title="Fork",
            pr_url="",
            branch="fork-branch",
            head_sha="bbbbbbb",
            is_fork=True,
        )
        self.assertEqual(out_fork["should_publish"], "false")
        self.assertEqual(out_fork["skip_reason"], "fork")

        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            msg_file = tmp_path / "msg.txt"
            msg_file.write_text("fix: button\n\n--NO-WINDOWS --NO-JVM\n", encoding="utf-8")
            meta_file = tmp_path / "meta.json"
            gh_out = tmp_path / "gh_out.txt"
            rc = pr_samples_plan.main(
                [
                    "--commit-message-file",
                    str(msg_file),
                    "--pr-number",
                    "42",
                    "--pr-title",
                    "Fix button",
                    "--branch",
                    "fix/button",
                    "--head-sha",
                    "1234567890abcdef",
                    "--meta-out",
                    str(meta_file),
                    "--github-output",
                    str(gh_out),
                ]
            )
            self.assertEqual(rc, 0)
            meta = json.loads(meta_file.read_text(encoding="utf-8"))
            self.assertEqual(meta["prNumber"], 42)
            self.assertEqual(meta["flags"], ["--NO-JVM", "--NO-WINDOWS"])
            gh_text = gh_out.read_text(encoding="utf-8")
            self.assertIn("build_windows=false\n", gh_text)
            self.assertIn("linux_targets=birch-gtk,views-gtk,interop-gtk\n", gh_text)


class TestPackageDesktopHelpers(unittest.TestCase):
    def test_linux_excludelist_and_ldd_parser(self) -> None:
        sample_ldd = """\
        linux-vdso.so.1 (0x00007fff12345000)
        libbirch_interop_gtk.so => /work/build/libbirch_interop_gtk.so (0x00007f0001000000)
        libgtk-4.so.1 => /usr/lib/x86_64-linux-gnu/libgtk-4.so.1 (0x00007f0002000000)
        libGL.so.1 => /usr/lib/x86_64-linux-gnu/libGL.so.1 (0x00007f0003000000)
        libc.so.6 => /lib/x86_64-linux-gnu/libc.so.6 (0x00007f0004000000)
        libmissing.so.2 => not found
        """
        resolved, missing = package_desktop.parse_ldd_output(sample_ldd)
        self.assertEqual(missing, ["libmissing.so.2"])
        self.assertIn("libgtk-4.so.1", resolved)
        self.assertFalse(package_desktop.is_excluded_linux_lib("libgtk-4.so.1"))
        self.assertFalse(package_desktop.is_excluded_linux_lib("libbirch_interop_gtk.so"))
        self.assertTrue(package_desktop.is_excluded_linux_lib("libc.so.6"))
        self.assertTrue(package_desktop.is_excluded_linux_lib("libGL.so.1"))
        self.assertTrue(package_desktop.is_excluded_linux_lib("libwayland-client.so.0"))
        self.assertTrue(package_desktop.is_excluded_linux_lib("libfontconfig.so.1"))

    def test_windows_objdump_and_loaders_cache_normalization(self) -> None:
        sample_objdump = """
        The Import Tables (interpreted .idata section contents)
            DLL Name: KERNEL32.dll
            DLL Name: libgtk-4-1.dll
            DLL Name: libgio-2.0-0.dll
            DLL Name: KERNEL32.dll
        """
        dlls = package_desktop.parse_objdump_dlls(sample_objdump)
        self.assertEqual(dlls, ["KERNEL32.dll", "libgtk-4-1.dll", "libgio-2.0-0.dll"])

        raw_cache = (
            "# GdkPixbuf Image Loader Modules file\n"
            '"C:/msys64/ucrt64/lib/gdk-pixbuf-2.0/2.10.0/loaders/libpixbufloader-png.dll"\n'
            '"png" 5 "gdk-pixbuf" "PNG" "LGPL"\n'
            '"/usr/lib/x86_64-linux-gnu/gdk-pixbuf-2.0/2.10.0/loaders/libpixbufloader_svg.so"\n'
            '"/opt/homebrew/lib/gdk-pixbuf-2.0/2.10.0/loaders/libpixbufloader-webp.dylib"\n'
        )
        win_norm = package_desktop.normalize_loaders_cache(raw_cache, "lib/gdk-pixbuf-2.0/2.10.0/loaders")
        self.assertIn('"lib/gdk-pixbuf-2.0/2.10.0/loaders/libpixbufloader-png.dll"', win_norm)

        linux_norm = package_desktop.normalize_loaders_cache(
            raw_cache, "@BUNDLE_ROOT@/lib/gdk-pixbuf-2.0/2.10.0/loaders"
        )
        self.assertIn('"@BUNDLE_ROOT@/lib/gdk-pixbuf-2.0/2.10.0/loaders/libpixbufloader_svg.so"', linux_norm)

        mac_norm = package_desktop.normalize_loaders_cache(
            raw_cache, "@BUNDLE_ROOT@/Frameworks"
        )
        self.assertIn('"@BUNDLE_ROOT@/Frameworks/libpixbufloader-webp.dylib"', mac_norm)

    def test_macos_otool_parsers(self) -> None:
        sample_otool_l = """
        Load command 12
                  cmd LC_LOAD_DYLIB
              cmdsize 56
                 name /opt/homebrew/opt/gtk4/lib/libgtk-4.1.dylib (offset 24)
        Load command 13
                  cmd LC_LOAD_DYLIB
              cmdsize 48
                 name /usr/lib/libSystem.B.dylib (offset 24)
        Load command 20
                  cmd LC_RPATH
              cmdsize 40
                 path /opt/homebrew/lib (offset 12)
        """
        dylibs, rpaths = package_desktop.parse_otool_load_commands(sample_otool_l)
        self.assertEqual(
            dylibs,
            ["/opt/homebrew/opt/gtk4/lib/libgtk-4.1.dylib", "/usr/lib/libSystem.B.dylib"],
        )
        self.assertEqual(rpaths, ["/opt/homebrew/lib"])

        sample_L = (
            "/tmp/libfoo.dylib:\n"
            "\t/opt/homebrew/lib/libfoo.dylib (compatibility version 1.0.0)\n"
            "\t@rpath/libbar.dylib (compatibility version 1.0.0)\n"
        )
        self.assertEqual(package_desktop.parse_otool_l_deps(sample_L, is_dylib=True), ["@rpath/libbar.dylib"])

    def test_resolve_macos_dep_and_launcher_source(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            owner_dir = root / "owner"
            extra_dir = root / "extra"
            rpath_dir = root / "rpath"
            for d in (owner_dir, extra_dir, rpath_dir):
                d.mkdir(parents=True)

            bare_lib = extra_dir / "libbirch_interop_gtk.dylib"
            bare_lib.write_bytes(b"dylib")
            rpath_lib = rpath_dir / "libgtk-4.1.dylib"
            rpath_lib.write_bytes(b"dylib")
            loader_lib = owner_dir / "libpix.dylib"
            loader_lib.write_bytes(b"dylib")

            self.assertEqual(
                package_desktop.resolve_macos_dep("libbirch_interop_gtk.dylib", owner_dir, [], [extra_dir]),
                bare_lib.resolve(),
            )
            self.assertEqual(
                package_desktop.resolve_macos_dep("@rpath/libgtk-4.1.dylib", owner_dir, [str(rpath_dir)], []),
                rpath_lib.resolve(),
            )
            self.assertEqual(
                package_desktop.resolve_macos_dep("@loader_path/libpix.dylib", owner_dir, [], []),
                loader_lib.resolve(),
            )
            self.assertIsNone(package_desktop.resolve_macos_dep("/usr/lib/libSystem.B.dylib", owner_dir, [], []))

        src = package_desktop.build_macos_launcher_source("BirchCore", "birch-core")
        self.assertEqual(src.count("{"), src.count("}"))
        self.assertIn("_NSGetExecutablePath", src)
        self.assertIn("GDK_PIXBUF_MODULE_FILE", src)
        self.assertIn("BirchCore-bin", src)
        self.assertIn("%s/loaders.cache.in", src)
        self.assertNotIn("GTK_PATH", src)
        self.assertIn("BIRCH_RESOURCES_DIR", src)
        self.assertIn("%s/birch-resources", src)
        self.assertIn("birch-samples-birch-core-loaders.cache", src)
        self.assertIn("execv(target_bin, argv);", src)

    def test_detect_msys2_root(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            msys = root / "ucrt64"
            (msys / "bin").mkdir(parents=True)
            (msys / "share").mkdir(parents=True)
            pkg_cfg = msys / "bin" / "pkg-config.exe"
            pkg_cfg.write_bytes(b"exe")

            orig_env = {k: os.environ.get(k) for k in ("MSYS2_ROOT", "XDG_DATA_DIRS", "BIRCH_GTK_PKG_CONFIG")}
            try:
                os.environ["MSYS2_ROOT"] = str(msys)
                os.environ.pop("XDG_DATA_DIRS", None)
                os.environ.pop("BIRCH_GTK_PKG_CONFIG", None)
                self.assertEqual(package_desktop.detect_msys2_root(""), msys)

                os.environ.pop("MSYS2_ROOT", None)
                os.environ["XDG_DATA_DIRS"] = f"{root / 'missing'};{msys / 'share'}"
                self.assertEqual(package_desktop.detect_msys2_root(""), msys)

                os.environ.pop("XDG_DATA_DIRS", None)
                os.environ["BIRCH_GTK_PKG_CONFIG"] = str(pkg_cfg)
                self.assertEqual(package_desktop.detect_msys2_root(""), msys)

                self.assertEqual(package_desktop.detect_msys2_root(str(msys)), msys)
            finally:
                for k, v in orig_env.items():
                    if v is None:
                        os.environ.pop(k, None)
                    else:
                        os.environ[k] = v

    def test_desktop_targets_single_file_extensions(self) -> None:
        self.assertEqual(
            package_desktop.TARGET_METADATA["birch-gtk"]["ext"],
            {"linux": "", "macos": ".dmg", "windows": ".exe"},
        )
        self.assertEqual(
            package_desktop.TARGET_METADATA["interop-gtk"]["ext"],
            {"linux": "", "macos": ".dmg", "windows": ".exe"},
        )
        by_id = {spec["id"]: spec["filenames"] for spec in pr_samples_publish.DESKTOP_SPECS}
        self.assertEqual(
            by_id["birch-gtk"],
            {
                "linux": "birch-core-linux-x64",
                "macos": "birch-core-macos-arm64.dmg",
                "windows": "birch-core-windows-x64.exe",
            },
        )
        self.assertEqual(
            by_id["interop-jvm"],
            {
                "linux": "birch-interop-jvm-linux-x64",
                "macos": "birch-interop-jvm-macos-arm64.dmg",
                "windows": "birch-interop-jvm-windows-x64.exe",
            },
        )

    def test_detect_optional_shared_lib_skips_unneeded_lib(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            src = root / "tiny.c"
            exe = root / "tiny"
            src.write_text("int main(void) { return 0; }\n", encoding="utf-8")
            subprocess.run(["cc", str(src), "-o", str(exe)], check=True)
            res = package_desktop.detect_optional_shared_lib(
                "linux",
                exe,
                root / "missing" / "libbirch_interop_gtk.so",
            )
            self.assertIsNone(res)

    def test_build_windows_sfx_source_structure(self) -> None:
        gtk_src = package_desktop.build_windows_sfx_source(
            "birch-core-0123456789abcdef",
            "bin/birch-core.exe",
            is_gtk_bundle=True,
        )
        self.assertIn('#define BIRCH_GTK_BUNDLE 1', gtk_src)
        self.assertIn('#define BIRCH_ENTRY_REL "bin\\\\birch-core.exe"', gtk_src)
        self.assertIn("GSETTINGS_SCHEMA_DIR", gtk_src)
        self.assertIn("GDK_PIXBUF_MODULE_FILE", gtk_src)
        self.assertIn("CreateProcessW", gtk_src)
        self.assertIn("CREATE_NO_WINDOW", gtk_src)
        self.assertIn("MoveFileW", gtk_src)
        self.assertIn("join_wpath", gtk_src)
        self.assertNotIn("_snwprintf", gtk_src)
        self.assertIn("BIRCHSFX", gtk_src)

        jvm_src = package_desktop.build_windows_sfx_source(
            "BirchInteropShowcase-0123456789abcdef",
            "BirchInteropShowcase.exe",
            is_gtk_bundle=False,
        )
        self.assertIn('#define BIRCH_GTK_BUNDLE 0', jvm_src)

    def test_linux_sfx_pack_extract_roundtrip_and_cache_reuse(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            bundle = root / "bundle"
            (bundle / "share").mkdir(parents=True)
            (bundle / "lib" / "gtk-4.0").mkdir(parents=True)

            (bundle / "share" / "data.txt").write_text("hello-birch-sfx", encoding="utf-8")
            (bundle / "lib" / "libdemo.so.1").write_text("soname-target", encoding="utf-8")
            (bundle / "lib" / "libdemo.so").symlink_to("libdemo.so.1")

            run_sh = bundle / "run.sh"
            run_sh.write_text(
                "#!/bin/sh\n"
                'set -eu\n'
                'DIR="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"\n'
                'printf "DIR=%s\\n" "$DIR"\n'
                'printf "DATA=%s\\n" "$(cat "$DIR/share/data.txt")"\n'
                'printf "LINK=%s\\n" "$(readlink "$DIR/lib/libdemo.so")"\n'
                'printf "ARGS=%s\\n" "$*"\n',
                encoding="utf-8",
            )
            run_sh.chmod(0o755)

            out_exe = root / "dist" / "test-app-linux-x64"
            stage = root / "stage"
            stage.mkdir()
            built = package_desktop.compile_and_assemble_linux_sfx(
                bundle,
                out_exe,
                app_slug="test-app",
                entry_rel="run.sh",
                stage_root=stage,
            )
            self.assertEqual(built, out_exe)
            self.assertTrue(out_exe.is_file())
            self.assertTrue(os.access(out_exe, os.X_OK))

            xdg_cache = root / "xdg-cache"
            env = os.environ.copy()
            env["XDG_CACHE_HOME"] = str(xdg_cache)

            res1 = subprocess.run(
                [str(out_exe), "--first", "42"],
                env=env,
                capture_output=True,
                text=True,
                check=True,
            )
            self.assertIn("DATA=hello-birch-sfx\n", res1.stdout)
            self.assertIn("LINK=libdemo.so.1\n", res1.stdout)
            self.assertIn("ARGS=--first 42\n", res1.stdout)

            cached_dirs = list((xdg_cache / "birch-samples").glob("test-app-*"))
            self.assertEqual(len(cached_dirs), 1)
            cache_dir = cached_dirs[0]
            self.assertTrue((cache_dir / ".ready").is_file())
            self.assertTrue((cache_dir / "lib" / "gtk-4.0").is_dir())
            self.assertTrue(stat.S_ISDIR((cache_dir / "lib" / "gtk-4.0").stat().st_mode))

            # Modify cached data file to prove second run reuses warm cache rather than re-extracting.
            (cache_dir / "share" / "data.txt").write_text("warm-cache-hit", encoding="utf-8")
            res2 = subprocess.run(
                [str(out_exe), "--second"],
                env=env,
                capture_output=True,
                text=True,
                check=True,
            )
            self.assertIn("DATA=warm-cache-hit\n", res2.stdout)
            self.assertIn("ARGS=--second\n", res2.stdout)

    def test_package_windows_gtk_stages_birch_resources_without_objdump_scan(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            workspace = root / "ws"
            out_dir = root / "out"
            stage_root = root / "stage"
            stage_root.mkdir(parents=True)

            src_bin = (
                workspace
                / "samples/showcase/views/gtk/build/bin/mingwX64/releaseExecutable/gtk.exe"
            )
            src_bin.parent.mkdir(parents=True)
            src_bin.write_bytes(b"MZ")
            src_res = src_bin.parent / "birch-resources"
            src_res.mkdir()
            (src_res / "birch-resources-gtk-dark.css").write_text("window {}", encoding="utf-8")
            (src_res / "birch-resources.gresource").write_bytes(b"GVariant")

            msys = root / "msys"
            (msys / "bin").mkdir(parents=True)
            (msys / "bin" / "objdump.exe").write_bytes(b"PE")
            (msys / "bin" / "libgtk-4-1.dll").write_bytes(b"DLL")
            (msys / "share" / "glib-2.0" / "schemas").mkdir(parents=True)
            (msys / "share" / "glib-2.0" / "schemas" / "gschemas.compiled").write_bytes(b"SCH")
            (msys / "lib" / "gdk-pixbuf-2.0" / "2.10.0").mkdir(parents=True)
            (msys / "lib" / "gdk-pixbuf-2.0" / "2.10.0" / "loaders.cache").write_text("", encoding="utf-8")

            objdump_targets: list[str] = []
            captured_source_dirs: list[Path] = []

            def fake_run_cmd(args: list[str], **_kwargs: object) -> subprocess.CompletedProcess[str]:
                if Path(args[0]).name == "objdump.exe":
                    target = str(args[-1])
                    objdump_targets.append(target)
                    if "birch-resources" in target:
                        raise RuntimeError(f"objdump called on resource file: {target}")
                    if Path(target).name == "birch-views.exe":
                        return subprocess.CompletedProcess(
                            args, 0, stdout="DLL Name: libgtk-4-1.dll\nDLL Name: KERNEL32.dll\n", stderr=""
                        )
                    return subprocess.CompletedProcess(args, 0, stdout="DLL Name: KERNEL32.dll\n", stderr="")
                raise AssertionError(f"Unexpected command: {args}")

            def fake_sfx(source_dir: Path, out_exe: Path, **_kwargs: object) -> Path:
                captured_source_dirs.append(source_dir)
                out_exe.parent.mkdir(parents=True, exist_ok=True)
                out_exe.write_bytes(b"SFX")
                return out_exe

            with (
                mock.patch.object(package_desktop, "run_cmd", side_effect=fake_run_cmd),
                mock.patch.object(package_desktop, "compile_and_assemble_windows_sfx", side_effect=fake_sfx),
            ):
                result = package_desktop.package_windows_gtk(
                    "views-gtk", workspace, out_dir, "release", stage_root, msys
                )

            self.assertEqual(result, out_dir / "birch-views-windows-x64.exe")
            self.assertTrue(objdump_targets)
            self.assertFalse(any("birch-resources" in p for p in objdump_targets))
            self.assertEqual(len(captured_source_dirs), 1)
            staged_res = captured_source_dirs[0] / "bin" / "birch-resources"
            self.assertTrue((staged_res / "birch-resources-gtk-dark.css").is_file())
            self.assertTrue((staged_res / "birch-resources.gresource").is_file())

    def test_package_macos_gtk_places_birch_resources_only_in_bundle_resources(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            workspace = root / "ws"
            out_dir = root / "out"
            stage_root = root / "stage"
            stage_root.mkdir(parents=True)

            src_bin = (
                workspace
                / "samples/showcase/views/gtk/build/bin/macosArm64/releaseExecutable/gtk.kexe"
            )
            src_bin.parent.mkdir(parents=True)
            src_bin.write_bytes(b"MACHO")
            src_res = src_bin.parent / "birch-resources"
            src_res.mkdir()
            (src_res / "birch-resources.gresource").write_bytes(b"GVariant")
            (src_res / "birch-resources-gtk-dark.css").write_text("window {}", encoding="utf-8")

            mac_share = root / "mac-share"
            (mac_share / "glib-2.0" / "schemas").mkdir(parents=True)
            (mac_share / "glib-2.0" / "schemas" / "gschemas.compiled").write_bytes(b"SCH")

            captured_bundles: list[Path] = []

            def fake_run_cmd(args: list[str], **_kwargs: object) -> subprocess.CompletedProcess[str]:
                cmd = Path(args[0]).name
                if cmd in {"cc", "clang"}:
                    out_path = Path(args[args.index("-o") + 1])
                    out_path.write_bytes(b"MACHO_LAUNCHER")
                    return subprocess.CompletedProcess(args, 0, stdout="", stderr="")
                if cmd == "otool":
                    return subprocess.CompletedProcess(
                        args,
                        0,
                        stdout="Load command 0\n  cmd LC_LOAD_DYLIB\n  name /usr/lib/libSystem.B.dylib (offset 24)\n",
                        stderr="",
                    )
                if cmd == "codesign":
                    bundle = Path(args[-1])
                    if bundle.name.endswith(".app"):
                        macos_sub = bundle / "Contents" / "MacOS" / "birch-resources"
                        if macos_sub.exists():
                            raise RuntimeError(f"Non-Mach-O resources in Contents/MacOS: {macos_sub}")
                    return subprocess.CompletedProcess(args, 0, stdout="", stderr="")
                if cmd == "install_name_tool":
                    return subprocess.CompletedProcess(args, 0, stdout="", stderr="")
                raise AssertionError(f"Unexpected command: {args}")

            def fake_dmg(app_bundle: Path, dest_dmg: Path, _vol: str, _stage: Path) -> Path:
                captured_bundles.append(app_bundle)
                dest_dmg.parent.mkdir(parents=True, exist_ok=True)
                dest_dmg.write_bytes(b"DMG")
                return dest_dmg

            with (
                mock.patch.object(
                    package_desktop, "find_macos_gtk_runtime", return_value=(mac_share, None, None, [])
                ),
                mock.patch.object(package_desktop, "run_cmd", side_effect=fake_run_cmd),
                mock.patch.object(package_desktop, "create_macos_dmg", side_effect=fake_dmg),
            ):
                result = package_desktop.package_macos_gtk(
                    "views-gtk", workspace, out_dir, "release", stage_root
                )

            self.assertEqual(result, out_dir / "birch-views-macos-arm64.dmg")
            self.assertEqual(len(captured_bundles), 1)
            app_dir = captured_bundles[0]
            self.assertFalse((app_dir / "Contents" / "MacOS" / "birch-resources").exists())
            res_dir = app_dir / "Contents" / "Resources" / "birch-resources"
            self.assertTrue((res_dir / "birch-resources.gresource").is_file())
            self.assertTrue((res_dir / "birch-resources-gtk-dark.css").is_file())

    def test_package_linux_gtk_stages_birch_resources_without_ldd_scan(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            workspace = root / "ws"
            out_dir = root / "out"
            stage_root = root / "stage"
            stage_root.mkdir(parents=True)

            src_bin = (
                workspace
                / "samples/showcase/views/gtk/build/bin/linuxX64/releaseExecutable/gtk.kexe"
            )
            src_bin.parent.mkdir(parents=True)
            src_bin.write_bytes(b"ELF")
            src_res = src_bin.parent / "birch-resources"
            src_res.mkdir()
            (src_res / "birch-resources-gtk-dark.css").write_text("window {}", encoding="utf-8")

            linux_share = root / "linux-share"
            (linux_share / "glib-2.0" / "schemas").mkdir(parents=True)
            (linux_share / "glib-2.0" / "schemas" / "gschemas.compiled").write_bytes(b"SCH")
            fake_gtk_so = root / "syslib" / "libgtk-4.so.1"
            fake_gtk_so.parent.mkdir(parents=True)
            fake_gtk_so.write_bytes(b"SO")

            ldd_targets: list[str] = []
            captured_source_dirs: list[Path] = []

            def fake_run_cmd(args: list[str], env: dict[str, str] | None = None, **_kwargs: object) -> subprocess.CompletedProcess[str]:
                cmd = Path(args[0]).name
                if cmd == "ldd":
                    target = str(args[1])
                    ldd_targets.append(target)
                    if "birch-resources" in target:
                        raise RuntimeError(f"ldd called on resource file: {target}")
                    if env and "LD_LIBRARY_PATH" in env:
                        bundled_gtk = Path(env["LD_LIBRARY_PATH"]) / "libgtk-4.so.1"
                        return subprocess.CompletedProcess(
                            args, 0, stdout=f"\tlibgtk-4.so.1 => {bundled_gtk} (0x00007f0002000000)\n", stderr=""
                        )
                    if Path(target) == src_bin:
                        return subprocess.CompletedProcess(
                            args, 0, stdout=f"\tlibgtk-4.so.1 => {fake_gtk_so} (0x00007f0002000000)\n", stderr=""
                        )
                    return subprocess.CompletedProcess(args, 0, stdout="", stderr="")
                if cmd == "patchelf":
                    return subprocess.CompletedProcess(args, 0, stdout="", stderr="")
                raise AssertionError(f"Unexpected command: {args}")

            def fake_sfx(source_dir: Path, out_exe: Path, **_kwargs: object) -> Path:
                captured_source_dirs.append(source_dir)
                out_exe.parent.mkdir(parents=True, exist_ok=True)
                out_exe.write_bytes(b"SFX")
                return out_exe

            with (
                mock.patch.object(
                    package_desktop, "find_linux_gtk_runtime", return_value=(linux_share, None, None)
                ),
                mock.patch.object(package_desktop, "run_cmd", side_effect=fake_run_cmd),
                mock.patch.object(package_desktop, "compile_and_assemble_linux_sfx", side_effect=fake_sfx),
            ):
                result = package_desktop.package_linux_gtk(
                    "views-gtk", workspace, out_dir, "release", stage_root
                )

            self.assertEqual(result, out_dir / "birch-views-linux-x64")
            self.assertTrue(ldd_targets)
            self.assertFalse(any("birch-resources" in p for p in ldd_targets))
            self.assertEqual(len(captured_source_dirs), 1)
            self.assertTrue((captured_source_dirs[0] / "bin" / "birch-resources" / "birch-resources-gtk-dark.css").is_file())


class TestPrSamplesPublishAndCleanup(unittest.TestCase):
    def _create_fake_artifacts(
        self,
        art_dir: Path,
        *,
        commit: str,
        include_web: bool = True,
        include_android: bool = True,
        include_linux: bool = True,
        include_macos: bool = True,
        include_windows: bool = True,
        include_shots: bool = True,
    ) -> None:
        short = commit[:7]
        now_str = "2026-12-14 01:00:00 UTC"
        now_epoch = int(time.time())

        if include_web:
            web_dir = art_dir / "web"
            web_items = []
            for spec in pr_samples_publish.WEB_APP_SPECS:
                wid = spec["id"]
                bdir = web_dir / wid
                bdir.mkdir(parents=True, exist_ok=True)
                (bdir / "index.html").write_text(f"<html><body>{wid}-{short}</body></html>", encoding="utf-8")
                web_items.append(
                    {
                        "id": wid,
                        "route": f"{wid}/",
                        "sizeBytes": 2048,
                        "builtAt": now_str,
                        "builtAtEpoch": now_epoch,
                        "commit": commit,
                        "commitShort": short,
                    }
                )
            (web_dir / "result.json").write_text(json.dumps({"items": web_items}), encoding="utf-8")

        if include_android:
            and_dir = art_dir / "android"
            and_dir.mkdir(parents=True, exist_ok=True)
            and_items = []
            for spec in pr_samples_publish.APK_SPECS:
                fpath = and_dir / spec["filename"]
                fpath.write_bytes(b"APK" * 512)
                and_items.append(
                    {
                        "id": spec["id"],
                        "filename": spec["filename"],
                        "sizeBytes": fpath.stat().st_size,
                        "sha256": "deadbeef",
                        "builtAt": now_str,
                        "builtAtEpoch": now_epoch,
                        "commit": commit,
                        "commitShort": short,
                    }
                )
            (and_dir / "result.json").write_text(json.dumps({"items": and_items}), encoding="utf-8")

        for os_name, enabled in (("linux", include_linux), ("macos", include_macos), ("windows", include_windows)):
            if not enabled:
                continue
            os_dir = art_dir / os_name
            os_dir.mkdir(parents=True, exist_ok=True)
            os_items = []
            for spec in pr_samples_publish.DESKTOP_SPECS:
                fname = spec["filenames"][os_name]
                fpath = os_dir / fname
                fpath.write_bytes(b"ARCHIVE" * 256)
                os_items.append(
                    {
                        "id": spec["id"],
                        "filename": fname,
                        "sizeBytes": fpath.stat().st_size,
                        "sha256": "cafebabe",
                        "builtAt": now_str,
                        "builtAtEpoch": now_epoch,
                        "commit": commit,
                        "commitShort": short,
                    }
                )
            (os_dir / "result.json").write_text(json.dumps({"items": os_items}), encoding="utf-8")

        if include_shots:
            shots_dir = art_dir / "screenshots"
            shots_dir.mkdir(parents=True, exist_ok=True)
            shot_items = []
            for spec in pr_samples_publish.SCREENSHOT_SPECS:
                fpath = shots_dir / spec["filename"]
                fpath.write_bytes(b"\x89PNG\r\n\x1a\n" + b"\x00" * 64)
                shot_items.append(
                    {
                        "targetId": spec["targetId"],
                        "filename": spec["filename"],
                        "sizeBytes": fpath.stat().st_size,
                        "width": 800,
                        "height": 600,
                        "builtAt": now_str,
                        "builtAtEpoch": now_epoch,
                        "commit": commit,
                        "commitShort": short,
                    }
                )
            (shots_dir / "result.json").write_text(json.dumps({"items": shot_items}), encoding="utf-8")

    def test_publish_carry_forward_partial_failure_and_cleanup(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            previews_dir = root / "previews"
            art1 = root / "art1"
            self._create_fake_artifacts(art1, commit="aaaaaaa1111111")

            summary1 = {
                "prNumber": 77,
                "prTitle": "Add portable PR previews",
                "prUrl": "https://github.com/NikitaKurganovich/birch/pull/77",
                "branch": "feat/previews",
                "headSha": "aaaaaaa1111111",
                "headShaShort": "aaaaaaa",
                "flags": [],
                "skippedTargets": {"web": {}, "android": {}, "linux": {}, "macos": {}, "windows": {}},
                "jobStatus": {
                    "web": {"status": "success", "runUrl": "https://github.com/o/r/actions/runs/1"},
                    "android": {"status": "success", "runUrl": "https://github.com/o/r/actions/runs/1"},
                    "linux": {"status": "success", "runUrl": "https://github.com/o/r/actions/runs/1"},
                    "macos": {"status": "success", "runUrl": "https://github.com/o/r/actions/runs/1"},
                    "windows": {"status": "success", "runUrl": "https://github.com/o/r/actions/runs/1"},
                },
            }
            summary1_path = root / "summary1.json"
            summary1_path.write_text(json.dumps(summary1), encoding="utf-8")
            comment1_path = root / "comment1.md"

            rc = pr_samples_publish.main(
                [
                    "render-only",
                    "--summary",
                    str(summary1_path),
                    "--artifacts-dir",
                    str(art1),
                    "--previews-dir",
                    str(previews_dir),
                    "--repo",
                    "NikitaKurganovich/birch",
                    "--pages-base-url",
                    "https://nikitakurganovich.github.io/birch",
                    "--comment-out",
                    str(comment1_path),
                ]
            )
            self.assertEqual(rc, 0)
            m1 = json.loads((previews_dir / "pr-77" / "manifest.json").read_text(encoding="utf-8"))
            self.assertEqual(m1["counts"], {"apks": 4, "desktop": 12, "webApps": 7, "screenshots": 4})
            self.assertTrue((previews_dir / "pr-77" / "birch-wasm" / "index.html").is_file())
            self.assertTrue((previews_dir / "index.html").is_file())
            self.assertIn("PR #77", (previews_dir / "index.html").read_text(encoding="utf-8"))
            self.assertIn("https://nikitakurganovich.github.io/birch/previews/pr-77/", comment1_path.read_text(encoding="utf-8"))

            comment1_md = comment1_path.read_text(encoding="utf-8")
            self.assertIn("[`ELF`](", comment1_md)
            self.assertIn("[`.dmg`](", comment1_md)
            self.assertIn("[`.exe`](", comment1_md)
            self.assertIn("Single-file desktop notes", comment1_md)

            # Second push: --NO-ANDROID (carry forward) and Windows failed (preserve old + failure badge)
            art2 = root / "art2"
            self._create_fake_artifacts(
                art2,
                commit="bbbbbbb2222222",
                include_android=False,
                include_windows=False,
            )
            summary2 = {
                "prNumber": 77,
                "prTitle": "Add portable PR previews",
                "prUrl": "https://github.com/NikitaKurganovich/birch/pull/77",
                "branch": "feat/previews",
                "headSha": "bbbbbbb2222222",
                "headShaShort": "bbbbbbb",
                "flags": ["--NO-ANDROID"],
                "skippedTargets": {
                    "web": {},
                    "android": {t: "--NO-ANDROID" for t in ("birch", "native", "interop", "views")},
                    "linux": {},
                    "macos": {},
                    "windows": {},
                },
                "jobStatus": {
                    "web": {"status": "success", "runUrl": "https://github.com/o/r/actions/runs/2"},
                    "android": {"status": "skipped", "runUrl": "https://github.com/o/r/actions/runs/2"},
                    "linux": {"status": "success", "runUrl": "https://github.com/o/r/actions/runs/2"},
                    "macos": {"status": "success", "runUrl": "https://github.com/o/r/actions/runs/2"},
                    "windows": {"status": "failed", "runUrl": "https://github.com/o/r/actions/runs/2"},
                },
            }
            summary2_path = root / "summary2.json"
            summary2_path.write_text(json.dumps(summary2), encoding="utf-8")
            comment2_path = root / "comment2.md"

            rc2 = pr_samples_publish.main(
                [
                    "render-only",
                    "--summary",
                    str(summary2_path),
                    "--artifacts-dir",
                    str(art2),
                    "--previews-dir",
                    str(previews_dir),
                    "--repo",
                    "NikitaKurganovich/birch",
                    "--pages-base-url",
                    "https://nikitakurganovich.github.io/birch",
                    "--comment-out",
                    str(comment2_path),
                ]
            )
            self.assertEqual(rc2, 0)
            m2 = json.loads((previews_dir / "pr-77" / "manifest.json").read_text(encoding="utf-8"))
            self.assertEqual(m2["counts"], {"apks": 4, "desktop": 12, "webApps": 7, "screenshots": 4})
            apk_item = m2["apks"]["birch-sample-debug.apk"]
            self.assertTrue(apk_item["exists"])
            self.assertTrue(apk_item["carriedForward"])
            self.assertEqual(apk_item["skipFlag"], "--NO-ANDROID")
            self.assertEqual(apk_item["commit"], "aaaaaaa")

            win_item = m2["desktop"]["windows"]["birch-gtk"]
            self.assertTrue(win_item["exists"])
            self.assertTrue(win_item["carriedForward"])
            self.assertTrue(win_item["lastRunFailed"])
            self.assertEqual(win_item["failedRunUrl"], "https://github.com/o/r/actions/runs/2")

            portal_html = (previews_dir / "pr-77" / "index.html").read_text(encoding="utf-8")
            self.assertIn("Partial build failure:", portal_html)
            self.assertIn("Carried from aaaaaaa", portal_html)
            self.assertIn("Latest build failed", portal_html)

            comment2_md = comment2_path.read_text(encoding="utf-8")
            self.assertIn("Warning — Partial build failure:", comment2_md)
            self.assertIn("carried from `aaaaaaa`", comment2_md)

            # Cleanup PR #77
            gh_out = root / "cleanup_out.txt"
            rc_clean = pr_samples_publish.main(
                [
                    "cleanup",
                    "--pr-number",
                    "77",
                    "--previews-dir",
                    str(previews_dir),
                    "--repo",
                    "NikitaKurganovich/birch",
                    "--github-output",
                    str(gh_out),
                    "--no-github",
                ]
            )
            self.assertEqual(rc_clean, 0)
            self.assertFalse((previews_dir / "pr-77").exists())
            self.assertIn("pages_changed=true\n", gh_out.read_text(encoding="utf-8"))
            self.assertIn("No open PR previews published", (previews_dir / "index.html").read_text(encoding="utf-8"))

            # Idempotent second cleanup sets pages_changed=false
            gh_out2 = root / "cleanup_out2.txt"
            rc_clean2 = pr_samples_publish.main(
                [
                    "cleanup",
                    "--pr-number",
                    "77",
                    "--previews-dir",
                    str(previews_dir),
                    "--repo",
                    "NikitaKurganovich/birch",
                    "--github-output",
                    str(gh_out2),
                    "--no-github",
                ]
            )
            self.assertEqual(rc_clean2, 0)
            self.assertIn("pages_changed=false\n", gh_out2.read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
