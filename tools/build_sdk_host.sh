#!/bin/bash
# Builds the Windows recompiler CLI needed by the Android source-build workflow.
# Usage: bash /c/lr/tools/build_sdk_host.sh [configure|build|install|all] [--full-sdk]
# Default: build/stage rexglue.exe + its source-built rexruntime.dll only.
# --full-sdk also builds/installs the Windows debug-harness SDK; its GPU plugin
# currently has a Windows symbol-export issue and is not needed for Android.
# Output: build tree C:\lr\sdk\rexglue-sdk\out\build\win-amd64, prefix C:\dev\rexglue
set -euo pipefail
source /c/lr/tools/env.sh
SDK=/c/lr/sdk/rexglue-sdk
# quickstart disables MSYS argument rewriting; native CMake needs a Windows path.
BUILD=$(cygpath -m "$SDK/out/build/win-amd64")
PREFIX='C:/dev/rexglue'
LOG=/c/lr/out/logs/build_sdk_host.log
step=${1:-all}
case "$step" in configure|build|install|all) ;; *) echo "Unknown build step: $step" >&2; exit 2 ;; esac
FULL=0
if [ "${2:-}" = --full-sdk ]; then FULL=1
elif [ $# -gt 1 ]; then echo "Unknown option: $2" >&2; exit 2
fi
mkdir -p /c/lr/out/logs
{
echo "=== build_sdk_host $step start $(date) ==="
cd "$SDK"
if [ "$step" = configure ] || [ "$step" = all ]; then
  cmake --preset win-amd64 \
    -DCMAKE_INSTALL_PREFIX="$PREFIX" \
    -DCMAKE_EXE_LINKER_FLAGS=-fuse-ld=lld \
    -DCMAKE_SHARED_LINKER_FLAGS=-fuse-ld=lld \
    -DCMAKE_MODULE_LINKER_FLAGS=-fuse-ld=lld \
    -DCMAKE_RC_COMPILER=llvm-rc \
    -DREXGLUE_USE_VULKAN=OFF \
    -DREXGLUE_ENABLE_TRACY=OFF \
    || { echo "CONFIGURE FAILED"; exit 1; }
fi
if [ "$step" = build ] || [ "$step" = all ]; then
  targets=()
  [ "$FULL" = 1 ] || targets=(--target rexglue)
  cmake --build "$BUILD" --config Release "${targets[@]}" --parallel "${JOBS:-8}" || { echo "BUILD FAILED"; exit 1; }
fi
if [ "$step" = install ] || [ "$step" = all ]; then
  if [ "$FULL" = 1 ]; then
    cmake --install "$BUILD" --config Release || { echo "INSTALL FAILED"; exit 1; }
  else
    # The CLI target does not require the Windows renderer plugin. Android gets
    # its separate, complete Vulkan SDK in quickstart step 4.
    mkdir -p "$PREFIX/bin"
    for file in rexglue.exe rexruntime.dll; do
      built="$SDK/out/win-amd64/Release/$file"
      [ -f "$built" ] || { echo "Missing freshly built $file"; exit 1; }
      cp -f "$built" "$PREFIX/bin/$file"
    done
    "$PREFIX/bin/rexglue.exe" --version
  fi
  ls "$PREFIX/bin"
fi
echo "=== build_sdk_host $step end $(date) ==="
} 2>&1 | tee -a "$LOG"
