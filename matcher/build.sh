#!/bin/sh
# Compiles matcher.c with the clang of the pinned Android NDK. The same version gives the same bytes,
# so CI runs this and compares the result with the file in the repository.
# Usage: matcher/build.sh [output file]
set -eu
NDK=27.1.12297006
here=$(cd "$(dirname "$0")" && pwd)
out=${1:-$here/../app/src/main/res/raw/transfer_matcher.wasm}
"${ANDROID_HOME:?}/ndk/$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" \
    --target=wasm32 -Os -nostdlib -Wall -Werror -Wl,--strip-all -o "$out" "$here/matcher.c"
