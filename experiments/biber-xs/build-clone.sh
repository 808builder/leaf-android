#!/usr/bin/env bash
# First non-core Biber XS dependency; never link host Perl or host ELF objects.
set -euo pipefail
# Select ABI explicitly; the existing verified x86_64 path remains the default.
case "${LEAF_TARGET_ABI:-x86_64}" in
  x86_64) leaf_perl_arch=x86_64-android; leaf_target=x86_64-linux-android; leaf_machine='Advanced Micro Devices X86-64'; leaf_triplet=x64-android; leaf_wrong_machine='Machine:.*(ARM|AArch64|Intel 80386)' ;;
  arm64-v8a) leaf_perl_arch=aarch64-android; leaf_target=aarch64-linux-android; leaf_machine=AArch64; leaf_triplet=arm64-android; leaf_wrong_machine='Machine:.*(X86-64|Intel 80386|ARM$)' ;;
  *) echo "Unsupported LEAF_TARGET_ABI" >&2; exit 2 ;;
esac
base="$(realpath "$1")"
runtime="$base/runtime/leaf-perl"
arch="$runtime/lib/perl5/5.36.3/${leaf_perl_arch}"
core="$arch/CORE"
out="$base/vendor"
results="$base/results"
mkdir -p "$out/auto/Clone" "$results"
test -f "$core/perl.h"
test -f "$core/libperl.so"
(cd "$base/sources" && sha256sum -c "$base/plan/source-sha256.txt")
mapfile -t dsc < <(find "$base/sources/libclone-perl" -maxdepth 1 -name '*.dsc')
test "${#dsc[@]}" -eq 1
dpkg-source -x "${dsc[0]}" "$base/clone-source"
cd "$base/clone-source"
test -f Clone.xs
test -f Clone.pm
version="$(perl -MExtUtils::MM -e 'print MM->parse_version($ARGV[0])' Clone.pm)"
[[ "$version" =~ ^[0-9]+[.][0-9]+$ ]]
printf '%s\n' "$version" > "$results/clone-version.txt"
typemap="$runtime/lib/perl5/5.36.3/ExtUtils/typemap"
test -f "$typemap"
# xsubpp is a host code generator only; compilation uses the retained target
# configuration and the NDK compiler, never the host Perl headers or libs.
xsubpp -typemap "$typemap" Clone.xs > "$base/Clone.c"
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
"$bin/${leaf_target}28-clang" -O2 -fPIC -shared \
  -I"$core" -I. "-DVERSION=\"$version\"" "-DXS_VERSION=\"$version\"" \
  "$base/Clone.c" -L"$core" -lperl -Wl,--no-undefined \
  -o "$out/auto/Clone/Clone.so"
cp Clone.pm "$out/"
cp debian/copyright "$results/clone-copyright.txt"
"$bin/llvm-readelf" -h -d "$out/auto/Clone/Clone.so" | tee "$results/clone-elf.txt"
grep -q "$leaf_machine" "$results/clone-elf.txt"
grep -Fq '[libperl.so]' "$results/clone-elf.txt"
(cd "$out" && sha256sum Clone.pm auto/Clone/Clone.so) > "$results/vendor-sha256.txt"
