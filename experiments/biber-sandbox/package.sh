#!/usr/bin/env bash
set -euo pipefail
base="$(realpath "$1")"
target="$PWD/experiments/biber-sandbox/app/src/main"
core="$base/runtime/leaf-perl/lib/perl5/5.36.3/x86_64-android/CORE"
mkdir -p "$target/jniLibs/x86_64" "$target/assets" "$base/sandbox-stage/project"
cp "$base/runtime/leaf-perl/bin/perl" "$target/jniLibs/x86_64/libleaf_perl.so"
cp "$core/libperl.so" "$target/jniLibs/x86_64/libperl.so"
cp -a "$base/runtime/leaf-perl/lib" "$base/sandbox-stage/"
mkdir -p "$base/sandbox-stage/payload/bin"
cp -a "$base/payload/vendor" "$base/sandbox-stage/payload/"
cp "$base/payload/bin/biber" "$base/sandbox-stage/payload/bin/"
# Avoid two libperl copies; the executable and library must come from APK nativeLibraryDir.
rm "$base/sandbox-stage/lib/perl5/5.36.3/x86_64-android/CORE/libperl.so"
cp "$base/fixture/"{paper.bcf,refs.bib,paper.tex} "$base/sandbox-stage/project/"
test ! -e "$base/sandbox-stage/project/paper.bbl"
# Preserve package data and modules, but reject symlinks and any unexpected ELF architecture.
python3 - "$base/sandbox-stage" <<'PY'
import pathlib,sys
root=pathlib.Path(sys.argv[1])
for p in root.rglob("*"):
    assert not p.is_symlink(),p
    if p.is_file():
        with p.open("rb") as f: hdr=f.read(20)
        if hdr[:4]==b"\x7fELF":
            assert p.suffix==".so" and hdr[4:6]==b"\x02\x01" and int.from_bytes(hdr[18:20],"little")==62,p
PY
(cd "$base/sandbox-stage" && zip -qr "$target/assets/biber-fixture.zip" lib payload project)
gradle -p experiments/biber-sandbox assembleDebug assembleDebugAndroidTest
python3 - "$target" <<'PY'
import pathlib,zipfile,hashlib,sys
target=pathlib.Path(sys.argv[1])
apk=next(pathlib.Path("experiments/biber-sandbox/app/build/outputs/apk/debug").glob("*.apk"))
with zipfile.ZipFile(apk) as z:
    for name in ["libleaf_perl.so","libperl.so"]:
        path="lib/x86_64/"+name
        assert hashlib.sha256(z.read(path)).digest()==hashlib.sha256((target/"jniLibs/x86_64"/name).read_bytes()).digest()
PY
