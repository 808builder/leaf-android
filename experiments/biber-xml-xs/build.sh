#!/usr/bin/env bash
# Experimental binding build against the already verified native libxml2.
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
prefix="$base/xml-prefix/${leaf_triplet}"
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
# libxml2 2.15 uses const xmlChar* for these hash callback arguments.
# Change only the three compiler-diagnosed callback declarations/definitions.
# Keep incompatible-pointer and implicit-declaration errors enabled.
python3 - "$results" <<'PY'
import difflib,pathlib,re,sys
results=pathlib.Path(sys.argv[1])
names=("PmmRegistryDumpHashScanner","PmmRegistryHashDeallocator","PmmRegistryHashCopier")
counts={name:0 for name in names}
patch=[]
for p in sorted(pathlib.Path(".").glob("perl-libxml-mm.*")):
    if p.suffix not in {".c",".h"}: continue
    original=p.read_text()
    text=original
    for name in names:
        pattern=r"(\b"+name+r"\s*\([^()]*?)(?<!const )\bxmlChar\s*\*([^()]*\))"
        text,n=re.subn(pattern,r"\1const xmlChar *\2",text)
        counts[name]+=n
    if text!=original:
        p.chmod(p.stat().st_mode|0o200)
        p.write_text(text)
        patch.extend(difflib.unified_diff(original.splitlines(True),text.splitlines(True),fromfile=str(p),tofile=str(p)))
assert all(counts.values()),counts
(results/"hash-callback-const.patch").write_text("".join(patch))
print("Adjusted callback declarations/definitions:",counts)
PY
# LibXML.xs includes its subsidiary XS definitions. Generate C using host
# xsubpp only; no host configure/test executable can set target features.
xsubpp "${maps[@]}" LibXML.xs > "$base/LibXML-generated.c"
# LibXML's bootstrap calls the separate XML::LibXML::Devel bootstrap.
# Generate that translation unit from the same retained distribution.
mapfile -t devel < <(find . -type f -name '*.xs' -exec grep -lE '^[[:space:]]*MODULE[[:space:]]*=[[:space:]]*XML::LibXML::Devel([[:space:]]|$)' {} +)
test "${#devel[@]}" -eq 1
printf '%s\n' "${devel[0]}" | tee "$results/devel-xs-path.txt"
xsubpp "${maps[@]}" "${devel[0]}" > "$base/Devel-generated.c"
grep -Fq 'boot_XML__LibXML__Devel' "$base/Devel-generated.c"
mapfile -t helper < <(find . -maxdepth 1 -type f -name '*.c' ! -name 'LibXML.c' ! -name 'Devel.c' | sort)
printf '%s\n' "${helper[@]}" > "$results/helper-c-files.txt"
"$bin/${leaf_target}28-clang" -O2 -fPIC -shared \
  -I"$core" -I"$PWD" -DHAVE_UTF8 "${xmlc[@]}" -Wno-compound-token-split-by-macro "-DVERSION=\"$version\"" "-DXS_VERSION=\"$version\"" \
  "$base/LibXML-generated.c" "$base/Devel-generated.c" "${helper[@]}" -L"$core" -lperl \
  "${xmll[@]}" -lm -Wl,--no-undefined -o "$out/auto/XML/LibXML/LibXML.so"
"$bin/llvm-readelf" -h -d "$out/auto/XML/LibXML/LibXML.so" | tee "$results/elf.txt"
grep -q "$leaf_machine" "$results/elf.txt"
grep -Fq '[libperl.so]' "$results/elf.txt"
cp debian/copyright "$results/copyright.txt"
(cd "$out" && find . -type f -print0 | sort -z | xargs -0 sha256sum) > "$results/vendor-sha256.txt"
