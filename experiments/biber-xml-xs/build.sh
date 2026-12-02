#!/usr/bin/env bash
# Experimental binding build against the already verified native libxml2.
set -euo pipefail
base="$(realpath "$1")"
core="$base/runtime/leaf-perl/lib/perl5/5.36.3/x86_64-android/CORE"
typemap="$base/runtime/leaf-perl/lib/perl5/5.36.3/ExtUtils/typemap"
prefix="$base/xml-prefix/x64-android"
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
out="$base/vendor"
results="$base/results"
mkdir -p "$results" "$out/auto/XML/LibXML"
(cd "$base/sources" && sha256sum -c "$base/plan/source-sha256.txt")
mapfile -t dsc < <(find "$base/sources/libxml-libxml-perl" -maxdepth 1 -name '*.dsc')
test "${#dsc[@]}" -eq 1
dpkg-source -x "${dsc[0]}" "$base/source"
cd "$base/source"
find . -maxdepth 2 -type f | sort > "$results/source-files.txt"
test -f LibXML.xs
test -f LibXML.pm
version="$(perl -MExtUtils::MM -e 'print MM->parse_version($ARGV[0])' LibXML.pm)"
test "$version" = 2.0134
test -f "$prefix/lib/libxml2.a"
export PKG_CONFIG_LIBDIR="$prefix/lib/pkgconfig:$prefix/share/pkgconfig"
unset PKG_CONFIG_PATH PKG_CONFIG_SYSROOT_DIR
pkg-config --modversion libxml-2.0 | tee "$results/xml-version.txt"
pkg-config --static --cflags --libs libxml-2.0 | tee "$results/xml-flags.txt"
# Use only target prefix for dependency flags, and target Perl headers.
read -r -a xmlc <<< "$(pkg-config --cflags libxml-2.0)"
read -r -a xmll <<< "$(pkg-config --static --libs libxml-2.0)"
for arg in "${xmlc[@]}" "${xmll[@]}"; do
  case "$arg" in
    -I*|-L*) test "${arg:2:1}" = /; case "${arg:2}" in "$prefix"/*) ;; *) echo "Non-target path $arg"; exit 1;; esac ;;
  esac
done
maps=(-typemap "$typemap")
if [ -f typemap ]; then maps+=(-typemap "$PWD/typemap"); fi
# LibXML.xs includes its subsidiary XS definitions. Generate C using host
# xsubpp only; no host configure/test executable can set target features.
xsubpp "${maps[@]}" LibXML.xs > "$base/LibXML-generated.c"
mapfile -t helper < <(find . -maxdepth 1 -type f -name '*.c' ! -name 'LibXML.c' | sort)
printf '%s\n' "${helper[@]}" > "$results/helper-c-files.txt"
"$bin/x86_64-linux-android28-clang" -O2 -fPIC -shared \
  -I"$core" -I"$PWD" "${xmlc[@]}" "-DVERSION=\"$version\"" "-DXS_VERSION=\"$version\"" \
  "$base/LibXML-generated.c" "${helper[@]}" -L"$core" -lperl \
  "${xmll[@]}" -lm -Wl,--no-undefined -o "$out/auto/XML/LibXML/LibXML.so"
"$bin/llvm-readelf" -h -d "$out/auto/XML/LibXML/LibXML.so" | tee "$results/elf.txt"
grep -q 'Advanced Micro Devices X86-64' "$results/elf.txt"
grep -Fq '[libperl.so]' "$results/elf.txt"
cp debian/copyright "$results/copyright.txt"
(cd "$out" && find . -type f -print0 | sort -z | xargs -0 sha256sum) > "$results/vendor-sha256.txt"
