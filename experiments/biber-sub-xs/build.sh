#!/usr/bin/env bash
set -euo pipefail
# Select ABI explicitly; the existing verified x86_64 path remains the default.
case "${LEAF_TARGET_ABI:-x86_64}" in
  x86_64) leaf_perl_arch=x86_64-android; leaf_target=x86_64-linux-android; leaf_machine='Advanced Micro Devices X86-64'; leaf_triplet=x64-android; leaf_wrong_machine='Machine:.*(ARM|AArch64|Intel 80386)' ;;
  arm64-v8a) leaf_perl_arch=aarch64-android; leaf_target=aarch64-linux-android; leaf_machine=AArch64; leaf_triplet=arm64-android; leaf_wrong_machine='Machine:.*(X86-64|Intel 80386|ARM$)' ;;
  *) echo "Unsupported LEAF_TARGET_ABI" >&2; exit 2 ;;
esac
base="$(realpath "$1")"
runtime="$base/runtime/leaf-perl"
core="$runtime/lib/perl5/5.36.3/${leaf_perl_arch}/CORE"
typemap="$runtime/lib/perl5/5.36.3/ExtUtils/typemap"
out="$base/vendor"
results="$base/results"
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
mkdir -p "$results"
(cd "$base/sources" && sha256sum -c "$base/plan/source-sha256.txt")
for leaf in Identify Name; do
  package="libsub-$(echo "$leaf" | tr '[:upper:]' '[:lower:]')-perl"
  mapfile -t dsc < <(find "$base/sources/$package" -maxdepth 1 -name '*.dsc')
  test "${#dsc[@]}" -eq 1
  dpkg-source -x "${dsc[0]}" "$base/$package"
  cd "$base/$package"
  pm="lib/Sub/$leaf.pm"
  test -f "$pm"
  test -f "$leaf.xs"
  version="$(perl -MExtUtils::MM -e 'print MM->parse_version($ARGV[0])' "$pm")"
  [[ "$version" =~ ^[0-9]+[.][0-9]+$ ]]
  printf '%s\n' "$version" > "$results/$leaf-version.txt"
  mkdir -p "$out/Sub" "$out/auto/Sub/$leaf"
  # Host xsubpp is only a C source generator. All headers and linkage target Android.
  xsubpp -typemap "$typemap" "$leaf.xs" > "$base/$leaf.c"
  "$bin/${leaf_target}28-clang" -O2 -fPIC -shared \
    -I"$core" -I. "-DVERSION=\"$version\"" "-DXS_VERSION=\"$version\"" \
    "$base/$leaf.c" -L"$core" -lperl -Wl,--no-undefined \
    -o "$out/auto/Sub/$leaf/$leaf.so"
  cp "$pm" "$out/Sub/"
  cp debian/copyright "$results/$package-copyright.txt"
  "$bin/llvm-readelf" -h -d "$out/auto/Sub/$leaf/$leaf.so" | tee "$results/$leaf-elf.txt"
  grep -q "$leaf_machine" "$results/$leaf-elf.txt"
  grep -Fq '[libperl.so]' "$results/$leaf-elf.txt"
done
(cd "$out" && find . -type f -print0 | sort -z | xargs -0 sha256sum) > "$results/vendor-sha256.txt"
