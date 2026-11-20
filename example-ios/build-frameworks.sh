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
ROOT="$(cd "$SRCROOT/.." && pwd)"

# Xcode launched from Finder does not see the user's shell environment.
if [[ -z "${JAVA_HOME:-}" && -x /usr/libexec/java_home ]]; then
  JAVA_HOME="$(/usr/libexec/java_home -v 21 2>/dev/null || /usr/libexec/java_home -v 17 2>/dev/null || true)"
  export JAVA_HOME
fi
if ! command -v java >/dev/null 2>&1 && [[ -z "${JAVA_HOME:-}" ]]; then
  echo "error: no JDK found. Install JDK 17-21 (see docs/native-setup.md), or launch Xcode from a shell with JAVA_HOME set." >&2
  exit 1
fi

CONFIGURATION="${CONFIGURATION:-Debug}"
SDK_NAME="${SDK_NAME:-iphonesimulator}"
ARCHS="${ARCHS:-$(uname -m)}"

case "$SDK_NAME" in
  iphoneos*)
    KMP_TARGET="iosArm64"
    TASK_TARGET="IosArm64"
    ;;
  iphonesimulator*)
    if [[ "$ARCHS" == *x86_64* && "$ARCHS" != *arm64* ]]; then
      KMP_TARGET="iosX64"
      TASK_TARGET="IosX64"
    else
      KMP_TARGET="iosSimulatorArm64"
      TASK_TARGET="IosSimulatorArm64"
    fi
    ;;
  *)
    echo "error: unsupported SDK_NAME '$SDK_NAME' (expected iphoneos or iphonesimulator)" >&2
    exit 1
    ;;
esac

if [[ "$CONFIGURATION" == "Release" ]]; then
  BUILD_TYPE="Release"
  FRAMEWORK_BIN="releaseFramework"
else
  BUILD_TYPE="Debug"
  FRAMEWORK_BIN="debugFramework"
fi

FRAMEWORK_NAME="BirchExample"
BUILT_FRAMEWORK="$ROOT/samples/build/bin/$KMP_TARGET/$FRAMEWORK_BIN/$FRAMEWORK_NAME.framework"

echo "Birch: building $BUILD_TYPE framework for $KMP_TARGET"
"$ROOT/gradlew" -p "$ROOT" \
  -Pbirch.android.enabled=false \
  -Pbirch.raylib.enabled=false \
  --console=plain \
  ":samples:link${BUILD_TYPE}Framework${TASK_TARGET}"

if [[ ! -d "$BUILT_FRAMEWORK" ]]; then
  echo "error: expected framework at $BUILT_FRAMEWORK" >&2
  exit 1
fi

mkdir -p "$SRCROOT/Frameworks"
rm -rf "$SRCROOT/Frameworks/$FRAMEWORK_NAME.framework"
if command -v ditto >/dev/null 2>&1; then
  ditto "$BUILT_FRAMEWORK" "$SRCROOT/Frameworks/$FRAMEWORK_NAME.framework"
else
  cp -R "$BUILT_FRAMEWORK" "$SRCROOT/Frameworks/$FRAMEWORK_NAME.framework"
fi

# Embed into the app bundle and sign it with the identity Xcode selected.
if [[ -n "${TARGET_BUILD_DIR:-}" && -n "${FRAMEWORKS_FOLDER_PATH:-}" ]]; then
  DEST="$TARGET_BUILD_DIR/$FRAMEWORKS_FOLDER_PATH"
  mkdir -p "$DEST"
  rm -rf "$DEST/$FRAMEWORK_NAME.framework"
  if command -v ditto >/dev/null 2>&1; then
    ditto "$SRCROOT/Frameworks/$FRAMEWORK_NAME.framework" "$DEST/$FRAMEWORK_NAME.framework"
  else
    cp -R "$SRCROOT/Frameworks/$FRAMEWORK_NAME.framework" "$DEST/$FRAMEWORK_NAME.framework"
  fi

  if [[ -n "${EXPANDED_CODE_SIGN_IDENTITY:-}" && "${CODE_SIGNING_ALLOWED:-YES}" != "NO" ]]; then
    /usr/bin/codesign --force --sign "$EXPANDED_CODE_SIGN_IDENTITY" \
      "$DEST/$FRAMEWORK_NAME.framework"
  fi
fi
