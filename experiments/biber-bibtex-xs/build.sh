#!/usr/bin/env bash
set -euo pipefail
# Select ABI explicitly; the existing verified x86_64 path remains the default.
case "${LEAF_TARGET_ABI:-x86_64}" in
  x86_64) leaf_perl_arch=x86_64-android; leaf_target=x86_64-linux-android; leaf_machine='Advanced Micro Devices X86-64'; leaf_triplet=x64-android; leaf_wrong_machine='Machine:.*(ARM|AArch64|Intel 80386)' ;;
  arm64-v8a) leaf_perl_arch=aarch64-android; leaf_target=aarch64-linux-android; leaf_machine=AArch64; leaf_triplet=arm64-android; leaf_wrong_machine='Machine:.*(X86-64|Intel 80386|ARM$)' ;;
  *) echo "Unsupported LEAF_TARGET_ABI" >&2; exit 2 ;;
esac
base="$(realpath "$1")"
core="$base/runtime/leaf-perl/lib/perl5/5.36.3/${leaf_perl_arch}/CORE"
typemap="$base/runtime/leaf-perl/lib/perl5/5.36.3/ExtUtils/typemap"
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
cc="$bin/${leaf_target}28-clang"
out="$base/vendor"; results="$base/results"
mkdir -p "$out/auto/Text/BibTeX" "$results"
(cd "$base/sources" && sha256sum -c "$base/plan/source-sha256.txt")
mapfile -t dsc < <(find "$base/sources/libtext-bibtex-perl" -maxdepth 1 -name '*.dsc')
test "${#dsc[@]}" -eq 1
dpkg-source -x "${dsc[0]}" "$base/source"
cd "$base/source"
find . -type f | sort > "$results/source-files.txt"
cp Build.PL "$results/Build.PL.txt"
cat "$results/Build.PL.txt"
cp inc/MyBuilder.pm "$results/MyBuilder.pm.txt"
cp debian/copyright "$results/copyright.txt"
test -f btparse/src/bt_config.h.in
cp btparse/src/bt_config.h.in "$results/bt_config.h.in"
cat "$results/bt_config.h.in"
cat "$results/MyBuilder.pm.txt"
# Reproduce the source build's C library file list. Configuration macros
# are generated from target compiler probes, never a host config header.
python3 "$GITHUB_WORKSPACE/experiments/biber-bibtex-xs/config.py" "$cc" "$results"
srcs=()
for name in init input bibtex err scan error lex_auxiliary parse_auxiliary bibtex_ast sym util postprocess macros traversal modify names tex_tree string_util format_name; do
  test -f "btparse/src/$name.c"
  srcs+=("btparse/src/$name.c")
done
printf '%s\n' "${srcs[@]}" > "$results/btparse-c-files.txt"
mapfile -t xs < <(find . -type f -name '*.xs' -exec grep -lE '^[[:space:]]*MODULE[[:space:]]*=[[:space:]]*Text::BibTeX([[:space:]]|$)' {} +)
test "${#xs[@]}" -eq 1
xsdir="$(realpath "$(dirname "${xs[0]}")")"
maps=(-typemap "$typemap")
for p in "$PWD/typemap" "$xsdir/typemap"; do
  if [ -f "$p" ] && [ "${maps[-1]}" != "$p" ]; then maps+=(-typemap "$p"); fi
done
xsubpp -noprototypes "${maps[@]}" "${xs[0]}" > "$base/BibTeX-generated.c"
# The original MyBuilder::ACTION_compile_xscode links every XS-side
# helper object in xscode/. Include those original C sources, not stubs.
mapfile -t xs_helpers < <(find xscode -type f -name '*.c' ! -name BibTeX.c | sort)
test "${#xs_helpers[@]}" -gt 0
printf '%s\n' "${xs_helpers[@]}" | tee "$results/xs-helper-c-files.txt"
mkdir -p "$base/objects"
objects=()
for source in "${srcs[@]}"; do
  obj="$base/objects/$(basename "$source" .c).o"
  "$cc" -O2 -fPIC -I"$PWD/btparse/src" -I"$PWD/btparse/pccts" -c "$source" -o "$obj"
  objects+=("$obj")
done
"$cc" -O2 -fPIC -shared -I"$core" -I"$PWD" -I"$xsdir" -I"$PWD/btparse/src" -I"$PWD/btparse/pccts" \
  '-DVERSION="0.88"' '-DXS_VERSION="0.88"' \
  "$base/BibTeX-generated.c" "${xs_helpers[@]}" "${objects[@]}" -L"$core" -lperl -lm -Wl,--no-undefined \
  -o "$out/auto/Text/BibTeX/BibTeX.so"
"$bin/llvm-readelf" -h -d "$out/auto/Text/BibTeX/BibTeX.so" | tee "$results/elf.txt"
grep -q "$leaf_machine" "$results/elf.txt"
grep -Fq '[libperl.so]' "$results/elf.txt"
(cd "$out" && find . -type f -print0 | sort -z | xargs -0 sha256sum) > "$results/vendor-sha256.txt"
