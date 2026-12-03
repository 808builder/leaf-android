#!/usr/bin/env bash
set -euo pipefail
base="$(realpath "$1")"; module="$2"
core="$base/runtime/leaf-perl/lib/perl5/5.36.3/x86_64-android/CORE"
typemap="$base/runtime/leaf-perl/lib/perl5/5.36.3/ExtUtils/typemap"
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
out="$base/vendor"; results="$base/results"
case "$module" in
 Unicode::LineBreak) pkg=libunicode-linebreak-perl; version=2019.001; rel=Unicode/LineBreak; leaf=LineBreak ;;
 List::MoreUtils::XS) pkg=liblist-moreutils-xs-perl; version=0.430; rel=List/MoreUtils/XS; leaf=XS ;;
 Params::Validate::XS) pkg=libparams-validate-perl; version=1.30; rel=Params/Validate/XS; leaf=XS ;;
 Sort::Key) pkg=libsort-key-perl; version=1.33; rel=Sort/Key; leaf=Key ;;
 *) exit 2 ;;
esac
mkdir -p "$out/auto/$rel" "$results"
(cd "$base/sources" && sha256sum -c "$base/plan/source-sha256.txt")
mapfile -t dsc < <(find "$base/sources/$pkg" -maxdepth 1 -name '*.dsc')
test "${#dsc[@]}" -eq 1
dpkg-source -x "${dsc[0]}" "$base/source"
cd "$base/source"
find . -type f | sort > "$results/source-files.txt"
# Select XS by declared module, not ambiguous filename.
mapfile -t xs < <(find . -type f -name '*.xs' ! -path './t/*' -exec grep -lE "^[[:space:]]*MODULE[[:space:]]*=[[:space:]]*$module([[:space:]]|$)" {} +)
test "${#xs[@]}" -eq 1
xsdir="$(realpath "$(dirname "${xs[0]}")")"
maps=(-typemap "$typemap")
for localmap in "$PWD/typemap" "$xsdir/typemap"; do
  if [ -f "$localmap" ] && [ "${maps[-1]}" != "$localmap" ]; then maps+=(-typemap "$localmap"); fi
done
includes=(-I"$core" -I"$PWD" -I"$xsdir" -I"$PWD/include")
extra=()
if [ "$module" = Unicode::LineBreak ]; then
  # The authenticated upstream tarball includes a bundled Sombok. Use its
  # full original Unicode tables and algorithm rather than a stub.
  # Build with upstream's supported no-libthai configuration for this gate;
  # Thai dictionary segmentation is explicitly not covered.
  test -f sombok/include/sombok.h
  test -f sombok/lib/8.0.0.c
  includes+=(-I"$PWD/sombok/include")
  for file in 8.0.0 break charprop gcstring linebreak southeastasian utf8 utils; do
    test -f "sombok/lib/$file.c"
    extra+=("$PWD/sombok/lib/$file.c")
  done
fi
# Any generated-header dependency or missing helper is a real gate failure.
xsubpp "${maps[@]}" "${xs[0]}" > "$base/generated.c"
"$bin/x86_64-linux-android28-clang" -O2 -fPIC -shared \
  "${includes[@]}" "-DVERSION=\"$version\"" "-DXS_VERSION=\"$version\"" \
  "$base/generated.c" "${extra[@]}" -L"$core" -lperl -lm -Wl,--no-undefined \
  -o "$out/auto/$rel/$leaf.so"
"$bin/llvm-readelf" -h -d "$out/auto/$rel/$leaf.so" | tee "$results/elf.txt"
grep -q 'Advanced Micro Devices X86-64' "$results/elf.txt"
grep -Fq '[libperl.so]' "$results/elf.txt"
cp debian/copyright "$results/copyright.txt"
(cd "$out" && find . -type f -print0 | sort -z | xargs -0 sha256sum) > "$results/vendor-sha256.txt"
