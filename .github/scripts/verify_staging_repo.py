#!/usr/bin/env python3
"""Verify staged Maven/Gradle publications before publishing or releasing."""

from __future__ import annotations

import argparse
import io
import json
import pathlib
import re
import struct
import sys
import xml.etree.ElementTree as ET
import zipfile

ROOT_MODULES = (
    "birch-core",
    "birch-layout-flex",
    "birch-animation",
    "birch-interop",
    "birch-web",
    "birch-ios",
    "birch-gtk",
    "birch-compose",
    "birch-android",
    "birch-test",
    "birch-resources-core",
    "birch-resources",
    "birch-resources-gradle-plugin",
    "birch-bom",
)

EXPECTED_TARGETS_FULL = {
    "birch-core": (
        "android",
        "jvm",
        "js",
        "wasm-js",
        "iosarm64",
        "iossimulatorarm64",
        "macosarm64",
        "linuxx64",
        "mingwx64",
    ),
    "birch-animation": (
        "android",
        "jvm",
        "js",
        "wasm-js",
        "iosarm64",
        "iossimulatorarm64",
        "macosarm64",
        "linuxx64",
        "mingwx64",
    ),
    "birch-interop": (
        "android",
        "jvm",
        "js",
        "wasm-js",
        "iosarm64",
        "iossimulatorarm64",
        "macosarm64",
        "linuxx64",
        "mingwx64",
    ),
    "birch-test": (
        "jvm",
        "js",
        "wasm-js",
        "iosarm64",
        "iossimulatorarm64",
        "macosarm64",
        "linuxx64",
        "mingwx64",
    ),
    "birch-compose": (
        "android",
        "jvm",
        "js",
        "wasm-js",
        "iosarm64",
        "iossimulatorarm64",
    ),
    "birch-resources-core": (
        "android",
        "jvm",
        "js",
        "wasm-js",
        "iosarm64",
        "iossimulatorarm64",
        "macosarm64",
        "linuxx64",
        "mingwx64",
    ),
    "birch-resources": (
        "android",
        "jvm",
        "js",
        "wasm-js",
        "iosarm64",
        "iossimulatorarm64",
        "macosarm64",
        "linuxx64",
        "mingwx64",
    ),
    "birch-layout-flex": ("jvm", "linuxx64", "macosarm64", "mingwx64"),
    "birch-web": ("js", "wasm-js"),
    "birch-ios": ("iosarm64", "iossimulatorarm64"),
    "birch-gtk": ("linuxx64", "macosarm64", "mingwx64"),
}

APPLE_ONLY_SUFFIXES = ("-iosarm64", "-iossimulatorarm64", "-macosarm64")
JAVA_11_MAX_MAJOR = 55
ANDROID_MAX_MIN_SDK = 23


def local_tag(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def find_children(parent: ET.Element, name: str) -> list[ET.Element]:
    return [child for child in parent if local_tag(child.tag) == name]


def find_child(parent: ET.Element, name: str) -> ET.Element | None:
    for child in parent:
        if local_tag(child.tag) == name:
            return child
    return None


def text_of(parent: ET.Element, name: str) -> str:
    el = find_child(parent, name)
    return (el.text or "").strip() if el is not None else ""


def check_classfile_bytecode(artifact_path: pathlib.Path, errors: list[str]) -> None:
    if artifact_path.name.endswith(("-sources.jar", "-javadoc.jar")):
        return
    if artifact_path.suffix == ".jar":
        with zipfile.ZipFile(artifact_path) as zf:
            _scan_zip_classes(zf, artifact_path, errors)
    elif artifact_path.suffix == ".aar":
        with zipfile.ZipFile(artifact_path) as zf:
            if "classes.jar" in zf.namelist():
                with zipfile.ZipFile(io.BytesIO(zf.read("classes.jar"))) as classes_zf:
                    _scan_zip_classes(classes_zf, artifact_path, errors)
            if "AndroidManifest.xml" in zf.namelist():
                manifest = zf.read("AndroidManifest.xml").decode("utf-8", errors="ignore")
                match = re.search(r'minSdkVersion="(\d+)"', manifest)
                if match and int(match.group(1)) > ANDROID_MAX_MIN_SDK:
                    errors.append(
                        f"{artifact_path}: AndroidManifest minSdkVersion={match.group(1)} > {ANDROID_MAX_MIN_SDK}"
                    )


def _scan_zip_classes(zf: zipfile.ZipFile, source_path: pathlib.Path, errors: list[str]) -> None:
    bad_majors: set[int] = set()
    for name in zf.namelist():
        if not name.endswith(".class"):
            continue
        data = zf.read(name)
        if len(data) >= 8 and data[:4] == b"\xca\xfe\xba\xbe":
            major = struct.unpack(">H", data[6:8])[0]
            if major > JAVA_11_MAX_MAJOR:
                bad_majors.add(major)
    if bad_majors:
        errors.append(
            f"{source_path}: contains classfile major version(s) {sorted(bad_majors)} > {JAVA_11_MAX_MAJOR} (Java 11)"
        )


PLUGIN_MARKER_SUFFIX = ".resources"
PLUGIN_IMPLEMENTATION_ARTIFACT = "birch-resources-gradle-plugin"


def verify_plugin_marker(
    staging_dir: pathlib.Path,
    group: str,
    expected_version: str,
    errors: list[str],
) -> None:
    marker_group = f"{group}{PLUGIN_MARKER_SUFFIX}"
    marker_artifact = f"{marker_group}.gradle.plugin"
    marker_group_root = staging_dir.joinpath(*marker_group.split("."))
    version_dir = marker_group_root / marker_artifact / expected_version
    pom_path = version_dir / f"{marker_artifact}-{expected_version}.pom"
    if not pom_path.is_file():
        errors.append(f"Missing Gradle plugin marker POM: {pom_path}")
        return
    verify_pom(pom_path, marker_group, expected_version, errors)
    try:
        root = ET.parse(pom_path).getroot()
    except ET.ParseError:
        return
    packaging = text_of(root, "packaging")
    if packaging and packaging != "pom":
        errors.append(f"{pom_path}: marker packaging must be 'pom', got '{packaging}'")
    dependencies_el = find_child(root, "dependencies")
    dependencies = find_children(dependencies_el, "dependency") if dependencies_el is not None else []
    expected_dep = (group, PLUGIN_IMPLEMENTATION_ARTIFACT, expected_version)
    found = any(
        (text_of(dep, "groupId"), text_of(dep, "artifactId"), text_of(dep, "version")) == expected_dep
        for dep in dependencies
    )
    if not found:
        errors.append(
            f"{pom_path}: marker POM must depend on {expected_dep[0]}:{expected_dep[1]}:{expected_dep[2]}"
        )
    extra_files = sorted(
        p.relative_to(version_dir).as_posix()
        for p in version_dir.rglob("*")
        if p.is_file()
        and p != pom_path
        and not p.name.endswith(".repositories")
        and not p.name.endswith((".md5", ".sha1", ".sha256", ".sha512"))
    )
    if extra_files:
        errors.append(f"{version_dir}: unexpected plugin marker files {extra_files}")


def verify_pom(pom_path: pathlib.Path, expected_group: str, expected_version: str, errors: list[str]) -> None:
    try:
        root = ET.parse(pom_path).getroot()
    except ET.ParseError as exc:
        errors.append(f"{pom_path}: invalid XML: {exc}")
        return

    group_id = text_of(root, "groupId")
    version = text_of(root, "version")
    if group_id != expected_group:
        errors.append(f"{pom_path}: expected groupId '{expected_group}', got '{group_id}'")
    if version != expected_version:
        errors.append(f"{pom_path}: expected version '{expected_version}', got '{version}'")

    for field in ("name", "description", "url"):
        if not text_of(root, field):
            errors.append(f"{pom_path}: missing or empty <{field}>")

    licenses_el = find_child(root, "licenses")
    licenses = find_children(licenses_el, "license") if licenses_el is not None else []
    if not any(
        "apache" in text_of(lic, "name").lower() or "LICENSE-2.0" in text_of(lic, "url")
        for lic in licenses
    ):
        errors.append(f"{pom_path}: missing Apache-2.0 <license> metadata")

    devs_el = find_child(root, "developers")
    if devs_el is None or not find_children(devs_el, "developer"):
        errors.append(f"{pom_path}: missing <developers> metadata")

    scm_el = find_child(root, "scm")
    if scm_el is None or not text_of(scm_el, "url") or not text_of(scm_el, "connection"):
        errors.append(f"{pom_path}: incomplete <scm> metadata")

    for elem in root.iter():
        if local_tag(elem.tag) == "version" and (elem.text or "").strip().lower() == "unspecified":
            errors.append(f"{pom_path}: contains 'unspecified' <version>")


def verify_module(
    module_path: pathlib.Path,
    group_root: pathlib.Path,
    expected_group: str,
    expected_version: str,
    mode: str,
    errors: list[str],
) -> None:
    try:
        data = json.loads(module_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        errors.append(f"{module_path}: invalid Gradle module metadata JSON: {exc}")
        return

    component = data.get("component", {})
    if component.get("group") != expected_group:
        errors.append(f"{module_path}: component.group={component.get('group')!r} != {expected_group!r}")
    if component.get("version") != expected_version:
        errors.append(f"{module_path}: component.version={component.get('version')!r} != {expected_version!r}")

    artifact_id = module_path.parent.parent.name
    version_dir = module_path.parent

    if artifact_id == "birch-gtk":
        variant_names = [v.get("name", "") for v in data.get("variants", [])]
        for expected_prefix in ("linuxX64", "macosArm64", "mingwX64"):
            if not any(name.startswith(expected_prefix) for name in variant_names):
                errors.append(f"{module_path}: missing {expected_prefix} variants in birch-gtk metadata")

    for variant in data.get("variants", []):
        attrs = variant.get("attributes", {})
        jvm_ver = attrs.get("org.gradle.jvm.version")
        if jvm_ver is not None:
            try:
                if int(jvm_ver) > 11:
                    errors.append(
                        f"{module_path}: variant {variant.get('name')!r} declares org.gradle.jvm.version={jvm_ver} (> 11)"
                    )
            except ValueError:
                errors.append(
                    f"{module_path}: variant {variant.get('name')!r} has non-integer org.gradle.jvm.version={jvm_ver!r}"
                )

        available_at = variant.get("available-at")
        if available_at:
            target_group = available_at.get("group")
            target_module = available_at.get("module")
            target_version = available_at.get("version")
            if target_group != expected_group or target_version != expected_version:
                errors.append(
                    f"{module_path}: variant {variant.get('name')!r} available-at points to {target_group}:{target_module}:{target_version}"
                )
            else:
                target_module_file = (
                    group_root / target_module / target_version / f"{target_module}-{target_version}.module"
                )
                allow_missing = mode == "linux-local" and (
                    target_module.endswith(APPLE_ONLY_SUFFIXES)
                    or target_module in {"birch-gtk-mingwx64", "birch-layout-flex-mingwx64"}
                )
                if not target_module_file.is_file() and not allow_missing:
                    errors.append(
                        f"{module_path}: broken available-at target {target_module} (missing {target_module_file})"
                    )

        for file_entry in variant.get("files", []):
            url = file_entry.get("url")
            if not url:
                continue
            target_file = version_dir / url
            if not target_file.is_file():
                errors.append(f"{module_path}: missing referenced file {target_file}")
            elif target_file.suffix in (".jar", ".aar"):
                check_classfile_bytecode(target_file, errors)


def main() -> int:
    parser = argparse.ArgumentParser(description="Verify staged Maven/Gradle publications.")
    parser.add_argument("--staging-dir", required=True, type=pathlib.Path)
    parser.add_argument("--group", default="dev.babananick.birch")
    parser.add_argument("--version", required=True)
    parser.add_argument("--mode", choices=("full", "linux-local"), default="full")
    args = parser.parse_args()

    errors: list[str] = []
    group_root = args.staging_dir.joinpath(*args.group.split("."))
    if not group_root.is_dir():
        print(f"ERROR: staging group directory does not exist: {group_root}", file=sys.stderr)
        return 1

    marker_group = f"{args.group}{PLUGIN_MARKER_SUFFIX}"
    marker_artifact = f"{marker_group}.gradle.plugin"
    marker_group_root = args.staging_dir.joinpath(*marker_group.split("."))
    marker_relative_name = marker_group.split(".")[-1]

    present_artifacts = sorted(
        p.name
        for p in group_root.iterdir()
        if p.is_dir() and not (p == marker_group_root and p.name == marker_relative_name)
    )

    for artifact in present_artifacts:
        if artifact.startswith(("samples", "build-logic")) or "sample" in artifact:
            errors.append(f"Unexpected sample/build-logic artifact in staging repo: {artifact}")
        if not artifact.startswith("birch-"):
            errors.append(f"Unexpected non-birch artifact in staging repo: {artifact}")

    for root_mod in ROOT_MODULES:
        if root_mod not in present_artifacts:
            errors.append(f"Missing expected root artifact directory: {root_mod}")

    if args.mode == "full":
        for root_mod, suffixes in EXPECTED_TARGETS_FULL.items():
            for suffix in suffixes:
                target_artifact = f"{root_mod}-{suffix}"
                if target_artifact not in present_artifacts:
                    errors.append(f"Missing expected target artifact directory: {target_artifact}")
        if not marker_group_root.is_dir():
            errors.append(f"Missing Gradle plugin marker group directory: {marker_group_root}")

    if marker_group_root.is_dir():
        verify_plugin_marker(args.staging_dir, args.group, args.version, errors)
        marker_artifacts = sorted(
            p.name for p in marker_group_root.iterdir() if p.is_dir()
        )
        unexpected = [name for name in marker_artifacts if name != marker_artifact]
        if unexpected:
            errors.append(f"Unexpected entries in plugin marker group {marker_group_root}: {unexpected}")

    for artifact in present_artifacts:
        version_dir = group_root / artifact / args.version
        if not version_dir.is_dir():
            errors.append(f"{artifact}: missing version directory {version_dir}")
            continue

        pom_file = version_dir / f"{artifact}-{args.version}.pom"
        module_file = version_dir / f"{artifact}-{args.version}.module"
        if not pom_file.is_file():
            errors.append(f"{artifact}: missing POM {pom_file}")
        else:
            verify_pom(pom_file, args.group, args.version, errors)

        if not module_file.is_file():
            errors.append(f"{artifact}: missing Gradle module metadata {module_file}")
        else:
            verify_module(module_file, group_root, args.group, args.version, args.mode, errors)

        if artifact != "birch-bom":
            sources_jar = version_dir / f"{artifact}-{args.version}-sources.jar"
            javadoc_jar = version_dir / f"{artifact}-{args.version}-javadoc.jar"
            if not sources_jar.is_file():
                errors.append(f"{artifact}: missing sources jar {sources_jar}")
            if not javadoc_jar.is_file():
                errors.append(f"{artifact}: missing javadoc jar {javadoc_jar}")

    if errors:
        print(f"Staging verification FAILED ({len(errors)} issue(s)):", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    print(
        f"Staging verification PASSED ({len(present_artifacts)} artifacts, "
        f"group={args.group}, version={args.version}, mode={args.mode})."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
