#!/usr/bin/env bash
set -euo pipefail
base="$(realpath "$1")"
runtime="$base/runtime/leaf-perl"
core="$runtime/lib/perl5/5.36.3/x86_64-android/CORE"
typemap="$runtime/lib/perl5/5.36.3/ExtUtils/typemap"
out="$base/vendor"
results="$base/results"
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
mkdir -p "$results" "$out/Text" "$out/auto/Text/CSV_XS"
(cd "$base/sources" && sha256sum -c "$base/plan/source-sha256.txt")
mapfile -t dsc < <(find "$base/sources/libtext-csv-xs-perl" -maxdepth 1 -name '*.dsc')
test "${#dsc[@]}" -eq 1
dpkg-source -x "${dsc[0]}" "$base/csv-source"
cd "$base/csv-source"
test -f CSV_XS.xs
test -f CSV_XS.pm
version="$(perl -MExtUtils::MM -e 'print MM->parse_version($ARGV[0])' CSV_XS.pm)"
test "$version" = 1.47
printf '%s\n' "$version" > "$results/version.txt"
maps=(-typemap "$typemap")
if [ -f typemap ]; then maps+=(-typemap "$PWD/typemap"); fi
xsubpp "${maps[@]}" CSV_XS.xs > "$base/CSV_XS.c"
"$bin/x86_64-linux-android28-clang" -O2 -fPIC -shared \
  -I"$core" -I. "-DVERSION=\"$version\"" "-DXS_VERSION=\"$version\"" \
  "$base/CSV_XS.c" -L"$core" -lperl -Wl,--no-undefined \
  -o "$out/auto/Text/CSV_XS/CSV_XS.so"
cp CSV_XS.pm "$out/Text/"
cp debian/copyright "$results/copyright.txt"
"$bin/llvm-readelf" -h -d "$out/auto/Text/CSV_XS/CSV_XS.so" | tee "$results/elf.txt"
grep -q 'Advanced Micro Devices X86-64' "$results/elf.txt"
grep -Fq '[libperl.so]' "$results/elf.txt"
(cd "$out" && find . -type f -print0 | sort -z | xargs -0 sha256sum) > "$results/vendor-sha256.txt"
