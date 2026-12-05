#!/usr/bin/env bash
set -euo pipefail
base="$(realpath "$1")"
target="$PWD/experiments/biber-sandbox/app/src/main"
abi="${2:-x86_64}"
case "$abi" in
 x86_64) arch=x86_64-android; machine=62 ;;
 arm64-v8a) arch=aarch64-android; machine=183 ;;
 *) exit 2 ;;
esac
core="$base/runtime/leaf-perl/lib/perl5/5.36.3/$arch/CORE"
mkdir -p "$target/jniLibs/$abi" "$target/assets" "$base/sandbox-stage/project"
cp "$base/runtime/leaf-perl/bin/perl" "$target/jniLibs/$abi/libleaf_perl.so"
cp "$core/libperl.so" "$target/jniLibs/$abi/libperl.so"
cp -a "$base/runtime/leaf-perl/lib" "$base/sandbox-stage/"
mkdir -p "$base/sandbox-stage/payload/bin"
cp -a "$base/payload/vendor" "$base/sandbox-stage/payload/"
cp "$base/payload/bin/biber" "$base/sandbox-stage/payload/bin/"
# Avoid two libperl copies; the executable and library must come from APK nativeLibraryDir.
rm "$base/sandbox-stage/lib/perl5/5.36.3/$arch/CORE/libperl.so"
cp "$base/fixture/"{paper.bcf,refs.bib,paper.tex} "$base/sandbox-stage/project/"
test ! -e "$base/sandbox-stage/project/paper.bbl"
cp "$base/fixture/reference.bbl" "$base/sandbox-stage/reference.bbl"
# Preserve package data and modules, but reject symlinks and any unexpected ELF architecture.
python3 - "$base/sandbox-stage" "$machine" <<'PY'
import pathlib,sys
root=pathlib.Path(sys.argv[1])
for p in root.rglob("*"):
    assert not p.is_symlink(),p
    if p.is_file():
        with p.open("rb") as f: hdr=f.read(20)
        if hdr[:4]==b"\x7fELF":
            assert p.suffix==".so" and hdr[4:6]==b"\x02\x01" and int.from_bytes(hdr[18:20],"little")==int(sys.argv[2]),p
PY
(cd "$base/sandbox-stage" && zip -qr "$target/assets/biber-fixture-$abi.zip" lib payload project reference.bbl)
if [ "${3:-}" = stage-only ]; then exit 0; fi
gradle -p experiments/biber-sandbox assembleDebug assembleDebugAndroidTest
python3 - "$target" "$abi" <<'PY'
import pathlib,zipfile,hashlib,sys
target=pathlib.Path(sys.argv[1])
apk=next(pathlib.Path("experiments/biber-sandbox/app/build/outputs/apk/debug").glob("*.apk"))
with zipfile.ZipFile(apk) as z:
    for name in ["libleaf_perl.so","libperl.so"]:
        path="lib/"+sys.argv[2]+"/"+name
        assert hashlib.sha256(z.read(path)).digest()==hashlib.sha256((target/"jniLibs"/sys.argv[2]/name).read_bytes()).digest()
PY
