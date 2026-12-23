#!/usr/bin/env bash
set -euo pipefail

ZIP_PATH="${1:-Android-CamSwap-OpenSource-main.zip}"
ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

if [ ! -f "$ZIP_PATH" ]; then
  echo "ERROR: ZIP not found: $ZIP_PATH" >&2
  exit 1
fi

unzip -q "$ZIP_PATH" -d "$TMP_DIR"
SRC_ROOT="$(find "$TMP_DIR" -maxdepth 2 -name "settings.gradle" -exec dirname {} \; | head -n 1)"
if [ -z "$SRC_ROOT" ]; then
  echo "ERROR: settings.gradle not found inside ZIP" >&2
  exit 1
fi

# 1. 复制原工程基础配置与资源（不覆盖我们刚写的 Pro 核心文件）
for item in build.gradle settings.gradle gradle.properties gradle gradlew gradlew.bat app/proguard-rules.pro app/libs; do
  if [ -e "$SRC_ROOT/$item" ]; then
    mkdir -p "$ROOT_DIR/$(dirname "$item")"
    cp -rn "$SRC_ROOT/$item" "$ROOT_DIR/$(dirname "$item")/"
  fi
done

# 2. 合并 res / cpp / java 遗留文件（保留 Pro 版本已写入的 App.kt / MainActivity.kt / EngineModeManager.kt / StreamAudioSyncController.kt / CameraEngineRouter.kt / ui/HomeScreen.kt）
mkdir -p "$ROOT_DIR/app/src/main"
for dir in res cpp resources; do
  if [ -d "$SRC_ROOT/app/src/main/$dir" ]; then
    cp -rn "$SRC_ROOT/app/src/main/$dir" "$ROOT_DIR/app/src/main/"
  fi
done

SRC_JAVA="$SRC_ROOT/app/src/main/java/io/github/zensu357/camswap"
DST_JAVA="$ROOT_DIR/app/src/main/java/io/github/zensu357/camswap"
mkdir -p "$DST_JAVA"

find "$SRC_JAVA" -type f | while read -r f; do
  rel="${f#$SRC_JAVA/}"
  target="$DST_JAVA/$rel"
  mkdir -p "$(dirname "$target")"
  if [ ! -f "$target" ]; then
    cp "$f" "$target"
  fi
done

# 3. 写入 Media3 / Compose 依赖检查提示与 Dobby 子模块自检
DOBBY_DIR="$ROOT_DIR/app/src/main/cpp/third_party/Dobby"
if [ ! -f "$DOBBY_DIR/CMakeLists.txt" ]; then
  echo "WARN: Dobby CMakeLists.txt missing at $DOBBY_DIR"
  echo "      Run: git clone --depth 1 https://github.com/jmpews/Dobby.git \"$DOBBY_DIR\""
fi

echo "=== Verification Summary ==="
for req in \
  "$DST_JAVA/App.kt" \
  "$DST_JAVA/EngineModeManager.kt" \
  "$DST_JAVA/StreamAudioSyncController.kt" \
  "$DST_JAVA/CameraEngineRouter.kt" \
  "$DST_JAVA/MainActivity.kt" \
  "$DST_JAVA/ui/HomeScreen.kt" \
  "$ROOT_DIR/app/src/main/cpp/CMakeLists.txt"
do
  if [ -f "$req" ]; then
    echo "[OK] $req"
  else
    echo "[MISSING] $req"
  fi
done
