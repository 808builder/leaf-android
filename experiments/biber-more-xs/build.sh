#!/usr/bin/env bash
# Candidate recipes for four independent vendor XS distributions.
# No host headers, shared objects, or unchecked fallback implementations.
set -euo pipefail
base="$(realpath "$1")"
module="$2"
case "$module" in
  XString) pkg=libxstring-perl; version=0.005; leaf=XString; rel=XString ;;
  Variable::Magic) pkg=libvariable-magic-perl; version=0.62; leaf=Magic; rel=Variable/Magic ;;
  Params::Util) pkg=libparams-util-perl; version=1.102; leaf=Util; rel=Params/Util ;;
  autovivification) pkg=libautovivification-perl; version=0.18; leaf=autovivification; rel=autovivification ;;
  *) exit 2 ;;
esac
runtime="$base/runtime/leaf-perl"
core="$runtime/lib/perl5/5.36.3/x86_64-android/CORE"
typemap="$runtime/lib/perl5/5.36.3/ExtUtils/typemap"
out="$base/vendor"
results="$base/results"
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
mkdir -p "$results" "$out/auto/$rel"
(cd "$base/sources" && sha256sum -c "$base/plan/source-sha256.txt")
mapfile -t dsc < <(find "$base/sources/$pkg" -maxdepth 1 -name '*.dsc')
test "${#dsc[@]}" -eq 1
dpkg-source -x "${dsc[0]}" "$base/source"
cd "$base/source"
find . -type f | sort > "$results/source-files.txt"
mapfile -t pm < <(find . -type f -name "$leaf.pm" ! -path './t/*' ! -path './blib/*')
mapfile -t xs < <(find . -type f -name "$leaf.xs" ! -path './t/*' ! -path './blib/*')
test "${#pm[@]}" -eq 1
test "${#xs[@]}" -eq 1
actual="$(perl -MExtUtils::MM -e 'print MM->parse_version($ARGV[0])' "${pm[0]}")"
test "$actual" = "$version"
xsdir="$(realpath "$(dirname "${xs[0]}")")"
maps=(-typemap "$typemap")
for localmap in "$PWD/typemap" "$xsdir/typemap"; do
  if [ -f "$localmap" ]; then
    if [ "${maps[-1]}" != "$localmap" ]; then maps+=(-typemap "$localmap"); fi
  fi
done
xsubpp "${maps[@]}" "${xs[0]}" > "$base/module.c"
"$bin/x86_64-linux-android28-clang" -O2 -g -fPIC -shared \
  -I"$core" -I"$PWD" -I"$xsdir" -I"$PWD/include" "-DVERSION=\"$version\"" "-DXS_VERSION=\"$version\"" \
  "$base/module.c" -L"$core" -lperl -Wl,--no-undefined \
  -o "$out/auto/$rel/$leaf.so"
mkdir -p "$(dirname "$out/$rel.pm")"
cp "${pm[0]}" "$out/$rel.pm"
# Some distributions ship support modules in lib/. Preserve all their Perl
# source files with matching source provenance (not generated host binaries).
if [ -d lib ]; then
  while IFS= read -r -d '' file; do
    dest="$out/${file#lib/}"
    mkdir -p "$(dirname "$dest")"
    cp "$file" "$dest"
  done < <(find lib -type f -name '*.pm' -print0)
fi
cp debian/copyright "$results/copyright.txt"
"$bin/llvm-readelf" -h -d "$out/auto/$rel/$leaf.so" | tee "$results/elf.txt"
grep -q 'Advanced Micro Devices X86-64' "$results/elf.txt"
grep -Fq '[libperl.so]' "$results/elf.txt"
(cd "$out" && find . -type f -print0 | sort -z | xargs -0 sha256sum) > "$results/vendor-sha256.txt"
