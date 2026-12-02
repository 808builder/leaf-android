#!/usr/bin/env bash
set -euo pipefail
test -d "$ANDROID_NDK_HOME"
test -d "$VCPKG_ROOT"
target=aarch64-linux-android
toolchain="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
export TECTONIC_DEP_BACKEND=vcpkg VCPKGRS_TRIPLET=arm64-android
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$toolchain/aarch64-linux-android28-clang"
export CC_aarch64_linux_android="$toolchain/aarch64-linux-android28-clang"
export CXX_aarch64_linux_android="$toolchain/aarch64-linux-android28-clang++"
export AR_aarch64_linux_android="$toolchain/llvm-ar"
export RANLIB_aarch64_linux_android="$toolchain/llvm-ranlib"
source "$(dirname "${BASH_SOURCE[0]}")/ndk-tools.sh"
leaf_android_tool_aliases "$toolchain" "$target" "$1/tool-aliases"
export CARGO_BUILD_JOBS=2
export VCPKG_BINARY_SOURCES="clear;files,$HOME/.cache/leaf-vcpkg-arm64,readwrite"
mkdir -p "$HOME/.cache/leaf-vcpkg-arm64"
mkdir -p "$1/results"
"$toolchain/aarch64-linux-android28-clang" --version | tee "$1/results/clang-version.txt"
rustc --version | tee "$1/results/rust-version.txt"
# Android's libc exports iconv from API 28 onward. Confirm the actual
# linker's API floor before spending time building native dependencies.
cat > "$1/iconv-probe.c" <<'EOF'
#include <iconv.h>
int main(void) {
    iconv_t cd=iconv_open("UTF-8","UTF-8");
    if(cd==(iconv_t)-1)return 1;
    if(iconv(cd,0,0,0,0)==(size_t)-1)return 2;
    return iconv_close(cd);
}
EOF
"$toolchain/aarch64-linux-android28-clang" "$1/iconv-probe.c" -o "$1/iconv-probe"
"$toolchain/llvm-readelf" -h -l -d "$1/iconv-probe" > "$1/results/iconv-probe.txt"
rustup target add "$target"
# Validate requested features against the actual pinned port metadata.
python3 - "$VCPKG_ROOT/ports/harfbuzz/vcpkg.json" <<'PY'
import json,sys
features=json.load(open(sys.argv[1]))["features"]
assert {"freetype","graphite2","icu"} <= features.keys(), features.keys()
PY
"$VCPKG_ROOT/vcpkg" install --triplet arm64-android 'harfbuzz[core,freetype,graphite2,icu]' freetype graphite2 icu libpng fontconfig
cargo install tectonic --version '=0.16.9' --locked --target "$target" --features native-tls-vendored --root "$1"
mkdir -p "$1/results"
file "$1/bin/tectonic" | tee "$1/results/file.txt"
"$toolchain/llvm-readelf" -h -l -d "$1/bin/tectonic" | tee "$1/results/readelf.txt"
grep -q 'AArch64' "$1/results/readelf.txt"
grep -q '/system/bin/linker64' "$1/results/readelf.txt"
cp "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/$target/libc++_shared.so" "$1/bin/"
sha256sum "$1/bin/"* > "$1/results/binary-sha256.txt"
echo 'PASS: Android-targeted ELF built; execution test still required'
