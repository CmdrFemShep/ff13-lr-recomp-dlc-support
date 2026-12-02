#!/bin/bash
# Builds tools/native/xxh3.dll (Windows host) for tools/lr_shader_scan.py.
set -euo pipefail
export MSYS_NO_PATHCONV=1
REPO=$(cd "$(dirname "$0")/../.." && pwd)
set +u; source "$REPO/tools/env.sh" >/dev/null 2>&1; set -u
SDK=${LR_SHADER_SDK_ROOT:-$REPO/sdk/rexglue-sdk}
[ -f "$SDK/thirdparty/xxHash/xxhash.h" ] || { echo "xxHash headers missing in $SDK" >&2; exit 1; }
cd "$REPO/tools/native"
clang -O2 -shared -fuse-ld=lld -I"$(cygpath -m "$SDK/thirdparty/xxHash")" xxh3_shim.c -o xxh3.dll
echo "built $(pwd)/xxh3.dll"
