#!/usr/bin/env bash
set -euo pipefail
target="$(realpath "$1")"
for abi in x86_64 arm64-v8a; do
 case "$abi" in
 x86_64) root=/tmp/biber-x64; archive=x86-biber-candidate.tar.gz; arch=x86_64-android; compiler=x86_64-linux-android28-clang; machine=62 ;;
 arm64-v8a) root=/tmp/biber-arm; archive=arm64-biber-candidate.tar.gz; arch=aarch64-android; compiler=aarch64-linux-android28-clang; machine=183 ;;
 esac
 (cd "$root" && sha256sum -c results/runtime.sha256 && tar -xzf "$archive")
 core="$root/runtime/leaf-perl/lib/perl5/5.36.3/$arch/CORE"
 cp "$root/runtime/leaf-perl/bin/perl" "$target/jniLibs/$abi/libleaf_perl.so"
 cp "$core/libperl.so" "$target/jniLibs/$abi/libperl.so"
 bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
 "$bin/$compiler" -O2 -fPIE -pie -Wall -Wextra -Werror experiments/editor-biber/launcher.c -o "$target/jniLibs/$abi/libleaf_biber_launcher.so"
 mkdir -p "$root/editor-stage/payload/bin"
 cp -a "$root/runtime/leaf-perl/lib" "$root/editor-stage/"
 cp -a "$root/payload/vendor" "$root/editor-stage/payload/"
 cp "$root/payload/bin/biber" "$root/editor-stage/payload/bin/"
 rm "$root/editor-stage/lib/perl5/5.36.3/$arch/CORE/libperl.so"
 python3 - "$root/editor-stage" "$machine" <<'PY'
import pathlib,sys
for p in pathlib.Path(sys.argv[1]).rglob("*"):
    assert not p.is_symlink(),p
    if p.is_file():
        with p.open("rb") as f: data=f.read(20)
        if data[:4]==b"\x7fELF":
            assert p.suffix==".so" and data[4:6]==b"\x02\x01" and int.from_bytes(data[18:20],"little")==int(sys.argv[2]),p
PY
 (cd "$root/editor-stage" && zip -qr "$target/assets/biber-runtime-$abi.zip" lib payload)
done
mkdir -p "$target/assets/biber-editor-fixture"
cp experiments/biber-assembly/fixture/{paper.tex,refs.bib} "$target/assets/biber-editor-fixture/"
mkdir -p "$target/assets/academic-fixture"
cp -a /tmp/academic-fixture/. "$target/assets/academic-fixture/"
# Merge the original base and full bibliography resource caches. Neither
# contains host format binaries or pre-generated user output.
mkdir -p /tmp/editor-cache
cp -a /tmp/native-cache/cache /tmp/editor-cache/
cp /tmp/native-cache/base.tex /tmp/editor-cache/
cp -a /tmp/pipeline-cache/stage/cache/. /tmp/editor-cache/cache/
(cd /tmp/editor-cache && zip -qr "$target/assets/native-fixture.zip" cache base.tex)
python3 - "$target/assets/native-fixture.zip" <<'PY'
import sys,zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    entries=[i for i in z.infolist() if i.filename.startswith("cache/")]
    assert len(z.infolist())<=12000,"Native cache exceeds entry limit"
    assert sum(i.file_size for i in entries)<=96*1024*1024,"Native cache exceeds unpack limit"
PY
du -h "$target/assets/"*.zip
