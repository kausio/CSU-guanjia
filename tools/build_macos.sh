#!/usr/bin/env bash
set -euo pipefail

# Build Zhongnan Guanjia for macOS (.dmg with embedded jlink JRE 17)
# Usage: bash tools/build_macos.sh [version] [arch]
VERSION="${1:-5.0.1}"
ARCH="${2:-$(uname -m)}"
APP_NAME="ZhongnanGuanjia"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
BUILD="$ROOT/desktop/build-macos"
CLASSES="$BUILD/classes"
DIST="$BUILD/dist"
INPUT="$BUILD/input"
JSON_JAR="$ROOT/tools/lib/json-20240303.jar"

echo "==> clean ($VERSION / $ARCH)"
rm -rf "$BUILD"
mkdir -p "$CLASSES" "$DIST" "$INPUT"

echo "==> collect sources"
FEATURE_PKGS=(core schedule ecard classroom jwgl mail library lms exam lab weather ai)
SOURCES_FILE="$BUILD/sources.txt"
: > "$SOURCES_FILE"
for pkg in "${FEATURE_PKGS[@]}"; do
  dir="$ROOT/app/src/main/java/com/csu/dk/$pkg"
  if [ -d "$dir" ]; then
    find "$dir" -name '*.java' \
      ! -name 'JwglImporter.java' \
      ! -name 'AiClient.java' \
      ! -name 'AiCommands.java' \
      ! -name 'AiConfig.java' \
      ! -name 'AiContext.java' >> "$SOURCES_FILE"
  fi
done
find "$ROOT/desktop/src" -name '*.java' >> "$SOURCES_FILE"
echo "    $(wc -l < "$SOURCES_FILE" | tr -d ' ') source files"

echo "==> compile"
javac -encoding UTF-8 --release 17 -cp "$JSON_JAR" -d "$CLASSES" @"$SOURCES_FILE"

echo "==> copy icon and unpack org.json"
ICON_PNG="$ROOT/docs/icon/icon_1024.png"
if [ ! -f "$ICON_PNG" ]; then
  ICON_PNG="$(find "$ROOT/docs/icon" -name '*.png' | head -n 1 || true)"
fi
if [ -n "${ICON_PNG:-}" ] && [ -f "$ICON_PNG" ]; then
  cp "$ICON_PNG" "$CLASSES/icon.png"
fi
(cd "$CLASSES" && jar xf "$JSON_JAR" org)

echo "==> package fat jar"
MANIFEST="$BUILD/MANIFEST.MF"
printf "Main-Class: com.csu.dk.desktop.DesktopApp\n" > "$MANIFEST"
APP_JAR="$INPUT/zhongnan-guanjia.jar"
jar cfm "$APP_JAR" "$MANIFEST" -C "$CLASSES" .
cp "$ROOT/desktop/resources/buildings.json" "$INPUT/buildings.json"

echo "==> self-test & mobile-check"
java -Dfile.encoding=UTF-8 -Djava.awt.headless=true -jar "$APP_JAR" --mobilecheck

echo "==> build jlink runtime"
RUNTIME="$BUILD/runtime"
jlink \
  --add-modules java.base,java.desktop,java.logging,java.xml,java.naming,java.sql,jdk.crypto.ec,java.net.http,jdk.httpserver \
  --output "$RUNTIME" \
  --strip-debug --no-header-files --no-man-pages --compress=2

ICON_ARGS=()
if [ -n "${ICON_PNG:-}" ] && [ -f "$ICON_PNG" ] && command -v sips >/dev/null 2>&1 && command -v iconutil >/dev/null 2>&1; then
  echo "==> generate macOS .icns icon"
  ICONSET="$BUILD/app.iconset"
  mkdir -p "$ICONSET"
  for sz in 16 32 128 256 512; do
    sips -z "$sz" "$sz" "$ICON_PNG" --out "$ICONSET/icon_${sz}x${sz}.png" >/dev/null
    sz2=$((sz * 2))
    sips -z "$sz2" "$sz2" "$ICON_PNG" --out "$ICONSET/icon_${sz}x${sz}@2x.png" >/dev/null
  done
  iconutil -c icns "$ICONSET" -o "$BUILD/app.icns"
  ICON_ARGS=(--icon "$BUILD/app.icns")
fi

echo "==> jpackage macOS .dmg"
jpackage \
  --type dmg \
  --name "$APP_NAME" \
  --app-version "$VERSION" \
  --vendor "kausio" \
  --input "$INPUT" \
  --main-jar "zhongnan-guanjia.jar" \
  --main-class "com.csu.dk.desktop.DesktopApp" \
  --runtime-image "$RUNTIME" \
  --java-options "-Dfile.encoding=UTF-8" \
  --java-options "-Dapple.laf.useScreenMenuBar=true" \
  --java-options "-Dapple.awt.application.appearance=system" \
  --mac-package-name "中南管家" \
  --mac-package-identifier "com.csu.dk.desktop" \
  --dest "$DIST" \
  "${ICON_ARGS[@]}"

RAW_DMG="$(find "$DIST" -name '*.dmg' | head -n 1)"
FINAL_DMG="$DIST/ZhongnanGuanjia-macOS-${ARCH}-${VERSION}.dmg"
mv "$RAW_DMG" "$FINAL_DMG"
shasum -a 256 "$FINAL_DMG" | tee "$FINAL_DMG.sha256"
echo "DONE: $FINAL_DMG"
