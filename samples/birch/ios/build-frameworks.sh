#!/usr/bin/env bash
#
# Xcode "Build Kotlin framework" phase (runs before Compile Sources).
#
# Builds the Kotlin/Native BirchExample framework for the SDK, architecture and
# configuration Xcode is currently building, stages it in ./Frameworks so the
# Swift compiler and linker can find it, and embeds + signs it in the app bundle
# (the same thing Kotlin's embedAndSignAppleFrameworkForXcode task does, done by
# hand because this project builds the framework from the samples module).
set -euo pipefail

SRCROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SRCROOT/../../.." && pwd)"

# Xcode launched from Finder does not see the user's shell environment.
if [[ -z "${JAVA_HOME:-}" && -x /usr/libexec/java_home ]]; then
  resolved_java_home="$(/usr/libexec/java_home -v 21 2>/dev/null || true)"
  if [[ -n "$resolved_java_home" ]]; then
    export JAVA_HOME="$resolved_java_home"
  fi
fi
if [[ -n "${JAVA_HOME:-}" ]]; then
  JAVA_BIN="$JAVA_HOME/bin/java"
else
  JAVA_BIN="$(command -v java || true)"
fi
# macOS ships a /usr/bin/java stub that passes `command -v java` even when no JDK
# is installed, so verify `$JAVA_BIN -version` actually succeeds.
if [[ -z "$JAVA_BIN" ]] || ! "$JAVA_BIN" -version >/dev/null 2>&1; then
  echo "error: no working JDK 21 found. Install JDK 21 (see docs/getting-started/environment-setup.md), or launch Xcode from a shell with JAVA_HOME set." >&2
  exit 1
fi

CONFIGURATION="${CONFIGURATION:-Debug}"
SDK_NAME="${SDK_NAME:-iphonesimulator}"
ARCHS="${ARCHS:-$(uname -m)}"

if [[ "$CONFIGURATION" == "Release" ]]; then
  BUILD_TYPE="Release"
  FRAMEWORK_BIN="releaseFramework"
else
  BUILD_TYPE="Debug"
  FRAMEWORK_BIN="debugFramework"
fi

FRAMEWORK_NAME="BirchExample"

case "$SDK_NAME" in
  iphoneos*)
    KMP_TARGET="iosArm64"
    TASK_TARGET="IosArm64"
    ;;
  iphonesimulator*)
    if [[ "$ARCHS" == *x86_64* && "$ARCHS" != *arm64* ]]; then
      echo "error: iosX64 simulator builds are no longer supported by Compose 1.11+ (use arm64 iOS Simulator)." >&2
      exit 1
    fi
    KMP_TARGET="iosSimulatorArm64"
    TASK_TARGET="IosSimulatorArm64"
    ;;
  *)
    echo "error: unsupported SDK_NAME '$SDK_NAME' (expected iphoneos or iphonesimulator)" >&2
    exit 1
    ;;
esac

copy_dir() {
  if command -v ditto >/dev/null 2>&1; then
    ditto "$1" "$2"
  else
    cp -R "$1" "$2"
  fi
}

mkdir -p "$SRCROOT/Frameworks"
rm -rf "$SRCROOT/Frameworks/$FRAMEWORK_NAME.framework"

BUILT_FRAMEWORK="$ROOT/samples/birch/app/build/bin/$KMP_TARGET/$FRAMEWORK_BIN/$FRAMEWORK_NAME.framework"
echo "Birch: building $BUILD_TYPE framework for $KMP_TARGET"
"$ROOT/gradlew" -p "$ROOT" \
  --console=plain \
  ":samples:birch:app:link${BUILD_TYPE}Framework${TASK_TARGET}"

if [[ ! -d "$BUILT_FRAMEWORK" ]]; then
  echo "error: expected framework at $BUILT_FRAMEWORK" >&2
  exit 1
fi

copy_dir "$BUILT_FRAMEWORK" "$SRCROOT/Frameworks/$FRAMEWORK_NAME.framework"

# Embed into the app bundle and sign it with the identity Xcode selected.
if [[ -n "${TARGET_BUILD_DIR:-}" && -n "${FRAMEWORKS_FOLDER_PATH:-}" ]]; then
  DEST="$TARGET_BUILD_DIR/$FRAMEWORKS_FOLDER_PATH"
  mkdir -p "$DEST"
  rm -rf "$DEST/$FRAMEWORK_NAME.framework"
  copy_dir "$SRCROOT/Frameworks/$FRAMEWORK_NAME.framework" "$DEST/$FRAMEWORK_NAME.framework"

  if [[ -n "${EXPANDED_CODE_SIGN_IDENTITY:-}" && "${CODE_SIGNING_ALLOWED:-YES}" != "NO" ]]; then
    /usr/bin/codesign --force --sign "$EXPANDED_CODE_SIGN_IDENTITY" \
      "$DEST/$FRAMEWORK_NAME.framework"
  fi
fi
