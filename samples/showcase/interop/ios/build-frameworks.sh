#!/usr/bin/env bash
set -euo pipefail

SRCROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SRCROOT/../../../.." && pwd)"

if [[ -z "${JAVA_HOME:-}" && -x /usr/libexec/java_home ]]; then
  resolved_java_home="$(/usr/libexec/java_home -v 21 2>/dev/null || true)"
  if [[ -n "$resolved_java_home" ]]; then
    export JAVA_HOME="$resolved_java_home"
  fi
fi

CONFIGURATION="${CONFIGURATION:-Debug}"
SDK_NAME="${SDK_NAME:-iphonesimulator}"

if [[ "$CONFIGURATION" == "Release" ]]; then
  BUILD_TYPE="Release"
  FRAMEWORK_BIN="releaseFramework"
else
  BUILD_TYPE="Debug"
  FRAMEWORK_BIN="debugFramework"
fi

case "$SDK_NAME" in
  iphoneos*)
    KMP_TARGET="iosArm64"
    TASK_TARGET="IosArm64"
    ;;
  iphonesimulator*)
    KMP_TARGET="iosSimulatorArm64"
    TASK_TARGET="IosSimulatorArm64"
    ;;
  *)
    echo "error: unsupported SDK_NAME '$SDK_NAME'" >&2
    exit 1
    ;;
esac

FRAMEWORK_NAME="BirchInteropShowcase"
mkdir -p "$SRCROOT/Frameworks"
rm -rf "$SRCROOT/Frameworks/$FRAMEWORK_NAME.framework"

"$ROOT/gradlew" -p "$ROOT" --console=plain \
  ":samples:showcase:interop:app:link${BUILD_TYPE}Framework${TASK_TARGET}"

BUILT="$ROOT/samples/showcase/interop/app/build/bin/$KMP_TARGET/$FRAMEWORK_BIN/$FRAMEWORK_NAME.framework"
if [[ ! -d "$BUILT" ]]; then
  echo "error: expected framework at $BUILT" >&2
  exit 1
fi

cp -R "$BUILT" "$SRCROOT/Frameworks/$FRAMEWORK_NAME.framework"
echo "Staged $SRCROOT/Frameworks/$FRAMEWORK_NAME.framework"