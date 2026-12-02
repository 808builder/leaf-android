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
leaf_android_tool_aliases "$bin" aarch64-linux-android "$out/tool-aliases"
# NDK r27c does not expose futimes in the selected header configuration.
# Use the POSIX futimens API with equivalent timeval -> timespec conversion,
# preserving the null-times behavior. No fake success or timestamp omission.
cat > "$out/futimens-probe.c" <<'EOF'
#include <sys/stat.h>
#include <time.h>
int main(void) {return futimens(-1,0);}
EOF
"$bin/aarch64-linux-android28-clang" -Werror=implicit-function-declaration "$out/futimens-probe.c" -o "$out/futimens-probe"
python3 - <<'PY'
from pathlib import Path
p=Path("doio.c")
p.chmod(p.stat().st_mode | 0o200)
text=p.read_text()
anchor='#include "perl.h"'
assert text.count(anchor)==1
patch=anchor+'''
#ifdef __ANDROID__
#include <sys/stat.h>
#include <sys/time.h>
#include <time.h>
static int leaf_futimes(int fd, const struct timeval *tv) {
    if (!tv) return futimens(fd, NULL);
    struct timespec ts[2];
    for (int i=0; i<2; ++i) {
        ts[i].tv_sec = tv[i].tv_sec;
        ts[i].tv_nsec = tv[i].tv_usec * 1000L;
    }
    return futimens(fd, ts);
}
#define futimes leaf_futimes
#endif
'''
p.write_text(text.replace(anchor,patch,1))
PY
grep -A17 '#include "perl.h"' doio.c > "$out/results/android-futimens-patch.txt"
# Use a standalone prefix, with explicit PERL5LIB at execution time.
# No Termux-specific paths or binaries.
./configure --target=aarch64-linux-android --with-cc="$bin/aarch64-linux-android28-clang" \
 --with-ranlib="$bin/llvm-ranlib" -Dar="$bin/llvm-ar" -Dosname=android \
 -Dsysroot="$toolchain/sysroot" -Dprefix=/leaf-perl -Dsh=/system/bin/sh \
 -Dld="$bin/aarch64-linux-android28-clang" -Duseshrplib -Duseithreads -Dusemultiplicity \
 -Doptimize=-O2 --with-libs="-lm -ldl" 2>&1 | tee "$out/results/configure.txt"
# perl-cross 1.5.2 schedules perl and its dynamic extensions concurrently.
# Android XS links explicitly against libperl.so, so build the shared library
# after bootstrap/DynaLoader but before any parallel dynamic-module recipes.
python3 - <<'PY'
from pathlib import Path
p=Path("Makefile")
text=p.read_text()
anchor="\t$(MAKE) dynaloader\n\t$(MAKE) perl$x nonxs_ext utilities extensions pods"
assert text.count(anchor)==1, "Unexpected perl-cross dependency graph"
p.chmod(p.stat().st_mode | 0o200)
p.write_text(text.replace(anchor,"\t$(MAKE) dynaloader\n\t$(MAKE) libperl\n\t$(MAKE) perl$x nonxs_ext utilities extensions pods",1))
PY
grep -A5 '^all:' Makefile > "$out/results/perl-build-order.txt"
# Keep the target Config.pm shell as /system/bin/sh; recursive make recipes
# run on the build host and must use the host shell instead.
make -j2 SHELL=/bin/sh 2>&1 | tee "$out/results/build.txt"
make SHELL=/bin/sh DESTDIR="$out/stage" install 2>&1 | tee "$out/results/install.txt"
find "$out/stage/leaf-perl" -name 'libperl.so' -o -name 'perl' | tee "$out/results/paths.txt"
file "$out/stage/leaf-perl/bin/perl" | tee "$out/results/file.txt"
"$bin/llvm-readelf" -h -l -d "$out/stage/leaf-perl/bin/perl" > "$out/results/readelf.txt"
grep -q '/system/bin/linker64' "$out/results/readelf.txt"
grep -q 'AArch64' "$out/results/readelf.txt"
find "$out/stage/leaf-perl" -name Config.pm -print > "$out/results/config-paths.txt"
