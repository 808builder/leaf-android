#!/usr/bin/env bash
set -euo pipefail
# Select ABI explicitly; the existing verified x86_64 path remains the default.
case "${LEAF_TARGET_ABI:-x86_64}" in
  x86_64) leaf_perl_arch=x86_64-android; leaf_target=x86_64-linux-android; leaf_machine='Advanced Micro Devices X86-64'; leaf_triplet=x64-android; leaf_wrong_machine='Machine:.*(ARM|AArch64|Intel 80386)' ;;
  arm64-v8a) leaf_perl_arch=aarch64-android; leaf_target=aarch64-linux-android; leaf_machine=AArch64; leaf_triplet=arm64-android; leaf_wrong_machine='Machine:.*(X86-64|Intel 80386|ARM$)' ;;
  *) echo "Unsupported LEAF_TARGET_ABI" >&2; exit 2 ;;
esac
base="$(realpath "$1")"; module="$2"
core="$base/runtime/leaf-perl/lib/perl5/5.36.3/${leaf_perl_arch}/CORE"
typemap="$base/runtime/leaf-perl/lib/perl5/5.36.3/ExtUtils/typemap"
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
out="$base/vendor"; results="$base/results"
case "$module" in
 Unicode::LineBreak) pkg=libunicode-linebreak-perl; version=2019.001; rel=Unicode/LineBreak; leaf=LineBreak ;;
 List::MoreUtils::XS) pkg=liblist-moreutils-xs-perl; version=0.430; rel=List/MoreUtils/XS; leaf=XS ;;
 Params::Validate::XS) pkg=libparams-validate-perl; version=1.30; rel=Params/Validate/XS; leaf=XS ;;
 Sort::Key) pkg=libsort-key-perl; version=1.33; rel=Sort/Key; leaf=Key ;;
 DateTime) pkg=libdatetime-perl; version=1.55; rel=DateTime; leaf=DateTime ;;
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
if [ "$module" = Unicode::LineBreak ] && [ "${#xs[@]}" -eq 0 ]; then
  mapfile -t xs < <(find . -type f -name LineBreak.xs ! -path './t/*')
fi
printf "%s\n" "${xs[@]}" | tee "$results/selected-xs.txt"
test "${#xs[@]}" -eq 1
xsdir="$(realpath "$(dirname "${xs[0]}")")"
maps=(-typemap "$typemap")
for localmap in "$PWD/typemap" "$xsdir/typemap"; do
  if [ -f "$localmap" ] && [ "${maps[-1]}" != "$localmap" ]; then maps+=(-typemap "$localmap"); fi
done
includes=(-I"$core" -I"$PWD" -I"$xsdir" -I"$PWD/include")
extra=()
case "$module" in
 DateTime)
  test "$(perl -MExtUtils::MM -e 'print MM->parse_version($ARGV[0])' lib/DateTime.pm)" = "$version"
  cp Makefile.PL "$results/Makefile.PL.txt"
  cat "$results/Makefile.PL.txt"
  ;;
 Params::Validate::XS)
  test -f c/ppport.h
  includes+=(-I"$PWD/c")
  mapfile -t helpers < <(find c -maxdepth 1 -type f -name '*.c' | sort)
  extra+=("${helpers[@]}")
  ;;
 List::MoreUtils::XS)
  # Reproduce the feature checks used by the retained LMU XS source, using
  # Android headers and linker, not the host Perl configuration.
  cp Makefile.PL "$results/Makefile.PL.txt"
  grep -R -n -E 'LMUconfig\.h|check_(header|func|type|member|decl|builtin|statement)|define_var' Makefile.PL inc 2>/dev/null > "$results/config-probes.txt" || true
  cp inc/Config/AutoConf/LMU.pm "$results/upstream-LMU.pm.txt"
  python3 "$GITHUB_WORKSPACE/experiments/biber-remaining-xs/lmu-config.py" "$bin/${leaf_target}28-clang" "$results"
  cp LMUconfig.h "$results/"
  ;;
 Unicode::LineBreak)
  # Ubuntu separates Sombok into its own source distribution. Download from
  # signed Jammy source indexes in a clean container, then build on the host
  # with the Android NDK, never using host library binaries.
  mkdir -p "$base/sombok-source" "$base/sombok-prefix"
  docker run --rm -v "$base/sombok-source:/out" ubuntu:22.04 bash -ec '
    printf "%s\n" "deb-src http://archive.ubuntu.com/ubuntu jammy main universe" > /etc/apt/sources.list.d/leaf-sources.list
    apt-get update -qq
    cd /out
    apt-get source --download-only --only-source sombok
  '
  sudo chown -R "$(id -u):$(id -g)" "$base/sombok-source"
  (cd "$base/sombok-source" && sha256sum *) > "$results/sombok-source-sha256.txt"
  mapfile -t sombok_dsc < <(find "$base/sombok-source" -maxdepth 1 -name '*.dsc')
  test "${#sombok_dsc[@]}" -eq 1
  dpkg-source -x "${sombok_dsc[0]}" "$base/sombok"
  cp "$base/sombok/debian/copyright" "$results/sombok-copyright.txt"
  (
    cd "$base/sombok"
    test -x configure || autoreconf -fi
    ./configure --help > "$results/sombok-configure-help.txt"
    mkdir -p "$base/empty-pkgconfig"
    export PKG_CONFIG_LIBDIR="$base/empty-pkgconfig" PKG_CONFIG_PATH=""
    export CC="$bin/${leaf_target}28-clang" AR="$bin/llvm-ar" RANLIB="$bin/llvm-ranlib" CFLAGS="-O2 -fPIC"
    ./configure --build="$(gcc -dumpmachine)" --host="$leaf_target" --prefix="$base/sombok-prefix" --disable-shared --enable-static 2>&1 | tee "$results/sombok-configure.txt"
    make -j2
    make install
  )
  test -f "$base/sombok-prefix/lib/libsombok.a"
  "$bin/llvm-readelf" -h "$base/sombok-prefix/lib/libsombok.a" > "$results/sombok-elf.txt"
  grep -q "$leaf_machine" "$results/sombok-elf.txt"
  if grep -E "$leaf_wrong_machine" "$results/sombok-elf.txt"; then exit 1; fi
  includes+=(-I"$base/sombok-prefix/include")
  extra+=("$base/sombok-prefix/lib/libsombok.a")
  ;;
esac
# Any generated-header dependency or missing helper is a real gate failure.
xsubpp "${maps[@]}" "${xs[0]}" > "$base/generated.c"
"$bin/${leaf_target}28-clang" -O2 -fPIC -shared \
  "${includes[@]}" "-DVERSION=\"$version\"" "-DXS_VERSION=\"$version\"" \
  "$base/generated.c" "${extra[@]}" -L"$core" -lperl -lm -Wl,--no-undefined \
  -o "$out/auto/$rel/$leaf.so"
"$bin/llvm-readelf" -h -d "$out/auto/$rel/$leaf.so" | tee "$results/elf.txt"
grep -q "$leaf_machine" "$results/elf.txt"
grep -Fq '[libperl.so]' "$results/elf.txt"
cp debian/copyright "$results/copyright.txt"
(cd "$out" && find . -type f -print0 | sort -z | xargs -0 sha256sum) > "$results/vendor-sha256.txt"
