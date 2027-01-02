#!/usr/bin/env bash
# StreamClip Build Script
# Usage: ./build.sh [debug|release] [arm64] [apache|gpl] [--no-minify]
#   (default: release apache arm64; only arm64 supported)
#   flavor:
#     apache (默认) — 仅 MediaCodec 硬编码，源码 Apache-2.0 + LGPL 版 ffmpeg-kit-next 9.1.0-lgpl
#     gpl           — 软硬编（x264/x265），整包按 GPL-3.0 分发（versionName 带 -gpl 后缀）
#
# Examples:
#   ./build.sh                        # Build release apache, arm64
#   ./build.sh debug                  # Build debug apache, arm64
#   ./build.sh release gpl            # Build release gpl, arm64
#   ./build.sh release arm64 gpl --no-minify   # Build release without minify

set -e

BUILD_TYPE="${1:-release}"
[[ $# -gt 0 ]] && shift

ABI="arm64"
FLAVOR="apache"
NO_MINIFY=false

# Parse remaining args (positional: arm64 / apache|gpl; flags)
for arg in "$@"; do
    case "$arg" in
        --no-minify) NO_MINIFY=true ;;
        --flavor=*) FLAVOR="${arg#--flavor=}" ;;
        arm64) ABI="arm64" ;;
        apache|gpl) FLAVOR="$arg" ;;
        *) echo "Unknown argument: $arg"; echo "Usage: $0 [debug|release] [arm64] [apache|gpl] [--no-minify]"; exit 1 ;;
    esac
done

# Validate BUILD_TYPE
case "$BUILD_TYPE" in
    debug|release) ;;
    *) echo "Usage: $0 [debug|release] [arm64] [apache|gpl] [--no-minify]"; exit 1 ;;
esac

# Validate FLAVOR
case "$FLAVOR" in
    apache|gpl) ;;
    *) echo "Unknown flavor: $FLAVOR (expected apache|gpl)"; exit 1 ;;
esac

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
APP_DIR="$PROJECT_DIR/app"
# build-tools 34.0.0 on purpose: newer apksigner defaults to v3 signing, and F-Droid's
# reproducible-build check (apksigcopier) fails to verify a v3 block copied onto the
# buildserver APK ("CHUNKED_SHA256 digest mismatch"). v1+v2 only keeps RB verifiable.
BUILD_TOOLS="D:/dev/android_sdk/build-tools/34.0.0"
KEYSTORE="D:/my-projects/my-backup/backup-settings/my-android-release.keystore"
KEYSTORE_PASS="${KEY_STORE_PASSWORD:-}"
KEY_ALIAS="${KEY_ALIAS:-pisces312}"

# Auto-detect base version from build.gradle.kts (defaultConfig.versionName)
VERSION=""
GRADLE_FILE="$APP_DIR/build.gradle.kts"
if [[ -f "$GRADLE_FILE" ]]; then
    VERSION=$(grep 'versionName *= *"' "$GRADLE_FILE" | head -1 | sed 's/.*versionName *= *"\([^"]*\)".*/\1/')
fi
if [[ -z "$VERSION" ]]; then
    VERSION="1.2.0"
fi
VERSION="v$VERSION"

# Only arm64 supported
case "$ABI" in
    arm64) ;;
    *) echo "Only arm64 is supported"; exit 1 ;;
esac

ABI_FILTER="arm64-v8a"
FLAVOR_CAP="$(echo "$FLAVOR" | sed 's/\b./\u&/')"
BUILD_TYPE_CAP="$(echo "$BUILD_TYPE" | sed 's/\b./\u&/')"
GRADLE_TASK="assemble${FLAVOR_CAP}${BUILD_TYPE_CAP}"

echo "=== Building StreamClip $VERSION ($FLAVOR) for $BUILD_TYPE / $ABI ==="

# Validate signing env vars for release
if [[ "$BUILD_TYPE" == "release" ]]; then
    if [[ -z "$KEYSTORE_PASS" ]]; then
        echo "ERROR: KEY_STORE_PASSWORD env var not set"
        exit 1
    fi
fi

# Build
cd "$PROJECT_DIR"
GRADLE_ARGS="-PbuildAbi=$ABI_FILTER"
if [[ "$NO_MINIFY" == true ]]; then
    GRADLE_ARGS="$GRADLE_ARGS -PenableMinify=false -PenableShrinkResources=false"
    echo "=== Minify/ShrinkResources disabled ==="
fi
./gradlew "$GRADLE_TASK" $GRADLE_ARGS

# Find APK (AGP puts flavored outputs under apk/<flavor>/<buildType>/ and prefixes the file name)
BUILD_DIR="$APP_DIR/build/outputs/apk/$FLAVOR/$BUILD_TYPE"
UNSIGNED_APK=""
if [[ "$BUILD_TYPE" == "release" ]]; then
    UNSIGNED_APK="$BUILD_DIR/app-${FLAVOR}-release-unsigned.apk"
else
    UNSIGNED_APK="$BUILD_DIR/app-${FLAVOR}-debug.apk"
fi

if [[ ! -f "$UNSIGNED_APK" ]]; then
    echo "ERROR: APK not found at $UNSIGNED_APK"
    ls "$BUILD_DIR" 2>/dev/null || true
    exit 1
fi

# Sign or copy
mkdir -p "$PROJECT_DIR/releases"
SIGNED_APK=""
if [[ "$BUILD_TYPE" == "release" ]]; then
    ALIGNED_APK="$BUILD_DIR/app-release-aligned.apk"
    SIGNED_APK="$PROJECT_DIR/releases/StreamClip-${VERSION}-${FLAVOR}-${ABI}-signed.apk"

    echo "=== Aligning ==="
    "$BUILD_TOOLS/zipalign" -f 4 "$UNSIGNED_APK" "$ALIGNED_APK"

    echo "=== Signing ==="
    java -jar "$BUILD_TOOLS/lib/apksigner.jar" sign \
        --ks "$KEYSTORE" \
        --ks-pass "pass:$KEYSTORE_PASS" \
        --ks-key-alias "$KEY_ALIAS" \
        --key-pass "pass:$KEYSTORE_PASS" \
        --v3-signing-enabled false \
        --out "$SIGNED_APK" \
        "$ALIGNED_APK"

    rm -f "$ALIGNED_APK"
else
    SIGNED_APK="$PROJECT_DIR/releases/StreamClip-${VERSION}-${FLAVOR}-${ABI}-debug.apk"
    cp -f "$UNSIGNED_APK" "$SIGNED_APK"
fi

SIZE=$(du -h "$SIGNED_APK" | cut -f1)
echo "=== Done: $SIGNED_APK ($SIZE) ==="
