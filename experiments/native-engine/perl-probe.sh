#!/usr/bin/env bash
# Native Perl feasibility only; not a Biber implementation.
set -euo pipefail
script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
out="$(realpath -m "$1")"
mkdir -p "$out"/{sources,results,stage}
cd "$out/sources"
curl --fail --location --retry 3 --retry-all-errors --max-time 180 https://www.cpan.org/src/5.0/perl-5.36.3.tar.xz -o perl-5.36.3.tar.xz
curl --fail --location --retry 3 --retry-all-errors --max-time 180 https://www.cpan.org/src/5.0/perl-5.36.3.tar.xz.sha256.txt -o cpan-sha256.txt
# CPAN publishes one 64-character digest per archive.
digest="$(tr -d '[:space:]' < cpan-sha256.txt)"
[[ "$digest" =~ ^[a-fA-F0-9]{64}$ ]]
printf '%s  perl-5.36.3.tar.xz\n' "$digest" > perl.sha256
sha256sum -c perl.sha256
cp perl.sha256 "$out/results/perl-source.sha256"
curl --fail --location --retry 3 --retry-all-errors --max-time 180 https://github.com/arsv/perl-cross/releases/download/1.5.2/perl-cross-1.5.2.tar.gz -o perl-cross-1.5.2.tar.gz
echo '584dc54c48dca25e032b676a15bef377c1fed9de318b4fc140292a5dbf326e90  perl-cross-1.5.2.tar.gz' | sha256sum -c
sha256sum *.tar.* > "$out/results/source-sha256.txt"
tar -xf perl-5.36.3.tar.xz
cd perl-5.36.3
tar --strip-components=1 -xzf ../perl-cross-1.5.2.tar.gz
toolchain="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64"
bin="$toolchain/bin"
source "$script_dir/ndk-tools.sh"
leaf_android_tool_aliases "$bin" x86_64-linux-android "$out/tool-aliases"
# Android exposes futimes via sys/time.h at API 26+. The previous configure
# detected the symbol, but doio.c lacked its declaration during target build.
cat > "$out/futimes-probe.c" <<'EOF'
#include <sys/time.h>
int main(void) {return futimes(-1,0);}
EOF
"$bin/x86_64-linux-android28-clang" -Werror=implicit-function-declaration "$out/futimes-probe.c" -o "$out/futimes-probe"
python3 - <<'PY'
from pathlib import Path
p=Path("doio.c")
text=p.read_text()
anchor='#include "perl.h"'
assert text.count(anchor)==1
patch=anchor+'\n#if defined(__ANDROID__)\n#include <sys/time.h>\n#endif\n'
p.write_text(text.replace(anchor,patch,1))
PY
grep -A4 '#include "perl.h"' doio.c > "$out/results/android-header-patch.txt"
# Use a standalone prefix, with explicit PERL5LIB at execution time.
# No Termux-specific paths or binaries.
./configure --target=x86_64-linux-android --with-cc="$bin/x86_64-linux-android28-clang" \
 --with-ranlib="$bin/llvm-ranlib" -Dar="$bin/llvm-ar" -Dosname=android \
 -Dsysroot="$toolchain/sysroot" -Dprefix=/leaf-perl -Dsh=/system/bin/sh \
 -Dld="$bin/x86_64-linux-android28-clang" -Duseshrplib -Duseithreads -Dusemultiplicity \
 -Doptimize=-O2 --with-libs="-lm -ldl" 2>&1 | tee "$out/results/configure.txt"
# Keep the target Config.pm shell as /system/bin/sh; recursive make recipes
# run on the build host and must use the host shell instead.
make -j2 SHELL=/bin/sh 2>&1 | tee "$out/results/build.txt"
make SHELL=/bin/sh DESTDIR="$out/stage" install 2>&1 | tee "$out/results/install.txt"
find "$out/stage/leaf-perl" -name 'libperl.so' -o -name 'perl' | tee "$out/results/paths.txt"
file "$out/stage/leaf-perl/bin/perl" | tee "$out/results/file.txt"
"$bin/llvm-readelf" -h -l -d "$out/stage/leaf-perl/bin/perl" > "$out/results/readelf.txt"
grep -q '/system/bin/linker64' "$out/results/readelf.txt"
