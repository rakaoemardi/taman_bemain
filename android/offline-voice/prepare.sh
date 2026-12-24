#!/usr/bin/env bash
# Build open-source local speech backend. No signing keys or tokens are needed.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
OUT="$ROOT/offline-build"
SRC="$OUT/whisper.cpp"
REV="a8d002cfd879315632a579e73f0148d06959de36" # upstream whisper.cpp v1.7.6
MODEL_SHA="818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7"
MODEL_URL="https://huggingface.co/ggerganov/whisper.cpp/resolve/c521a4b02f422512d734391fdf08bb08c0862f68/ggml-tiny-q5_1.bin"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
[[ -n "$SDK" ]] || { echo "Missing Android SDK" >&2; exit 1; }
NDK="${ANDROID_NDK_LATEST_HOME:-}"
if [[ ! -f "$NDK/build/cmake/android.toolchain.cmake" ]]; then
  NDK="$(find "$SDK/ndk" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)"
fi
test -f "$NDK/build/cmake/android.toolchain.cmake"
NDK_MAJOR="$(sed -n 's/^Pkg.Revision *= *\([0-9]*\).*/\1/p' "$NDK/source.properties" | head -1)"
[[ "$NDK_MAJOR" =~ ^[0-9]+$ ]] && (( NDK_MAJOR >= 28 )) || { echo "NDK 28+ needed" >&2; exit 1; }
mkdir -p "$OUT/assets/offline-model" "$OUT/lib"
if [[ ! -d "$SRC/.git" ]]; then git init -q "$SRC"; fi
git -C "$SRC" fetch --depth 1 https://github.com/ggml-org/whisper.cpp.git "$REV"
git -C "$SRC" checkout -q --detach FETCH_HEAD
test "$(git -C "$SRC" rev-parse HEAD)" = "$REV"
MODEL="$OUT/assets/offline-model/ggml-tiny-q5_1.bin"
if ! printf '%s  %s\n' "$MODEL_SHA" "$MODEL" | sha256sum -c --status; then
  curl --fail --location --retry 3 --retry-delay 2 --max-time 300 "$MODEL_URL" -o "$MODEL.tmp"
  printf '%s  %s\n' "$MODEL_SHA" "$MODEL.tmp" | sha256sum -c -
  mv "$MODEL.tmp" "$MODEL"
fi
cp "$SRC/LICENSE" "$OUT/assets/offline-model/LICENSE-whisper.cpp.txt"
cp "$ROOT/android/offline-voice/LICENSE-whisper-model.txt" "$OUT/assets/offline-model/"
for ABI in arm64-v8a armeabi-v7a x86_64 x86; do
  B="$OUT/native-$ABI"
  cmake -S "$ROOT/android/offline-voice" -B "$B" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$ABI" -DANDROID_PLATFORM=android-23 -DANDROID_STL=c++_static \
    -DCMAKE_BUILD_TYPE=Release -DWHISPER_SOURCE_DIR="$SRC"
  cmake --build "$B" --target taman_whisper --parallel 2
  mkdir -p "$OUT/lib/$ABI"
  cp "$B/libtaman_whisper.so" "$OUT/lib/$ABI/"
  test -s "$OUT/lib/$ABI/libtaman_whisper.so"
done
