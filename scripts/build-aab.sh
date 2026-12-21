#!/usr/bin/env bash
# StreamClip AAB Build Script for Google Play Store
# Usage: ./build-aab.sh [apache|gpl] [--no-minify]
#   flavor 默认 apache（仅硬编码，Apache-2.0 + LGPL 组件）
# Note: AAB does NOT need local signing - Google signs it after upload.

set -e

FLAVOR="apache"
NO_MINIFY=false

for arg in "$@"; do
    case "$arg" in
        --no-minify) NO_MINIFY=true ;;
        --flavor=*) FLAVOR="${arg#--flavor=}" ;;
        apache|gpl) FLAVOR="$arg" ;;
        *) echo "Unknown argument: $arg"; echo "Usage: $0 [apache|gpl] [--no-minify]"; exit 1 ;;
    esac
done

case "$FLAVOR" in
    apache|gpl) ;;
    *) echo "Unknown flavor: $FLAVOR (expected apache|gpl)"; exit 1 ;;
esac

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
APP_DIR="$PROJECT_DIR/app"

VERSION=$(grep 'versionName *= *"' "$APP_DIR/build.gradle.kts" | head -1 | sed 's/.*versionName *= *"\([^"]*\)".*/\1/')
VERSION="v${VERSION:-2.4.0}"

FLAVOR_CAP="$(echo "$FLAVOR" | sed 's/\b./\u&/')"
GRADLE_TASK="bundle${FLAVOR_CAP}Release"

echo "=== Building StreamClip $VERSION ($FLAVOR) AAB ==="

cd "$PROJECT_DIR"
GRADLE_ARGS="-PbuildAbi=arm64-v8a"
[[ "$NO_MINIFY" == true ]] && GRADLE_ARGS="$GRADLE_ARGS -PenableMinify=false -PenableShrinkResources=false"

./gradlew "$GRADLE_TASK" $GRADLE_ARGS

BUILD_DIR="$APP_DIR/build/outputs/bundle/${FLAVOR}Release"
AAB="$BUILD_DIR/app-${FLAVOR}-release.aab"

if [[ ! -f "$AAB" ]]; then
    echo "ERROR: AAB not found at $AAB"
    ls "$BUILD_DIR" 2>/dev/null || true
    exit 1
fi

mkdir -p "$PROJECT_DIR/releases"
OUTPUT="$PROJECT_DIR/releases/StreamClip-${VERSION}-${FLAVOR}.aab"
cp "$AAB" "$OUTPUT"

SIZE=$(du -h "$OUTPUT" | cut -f1)
echo "=== Done: $OUTPUT ($SIZE) ==="
echo "Upload this AAB to Google Play Console. Google will sign it."
