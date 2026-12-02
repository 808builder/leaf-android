#!/usr/bin/env python3
"""Assemble diagnostic target runtime, without copying host ELF files."""
import hashlib,json,pathlib,shutil,sys
base=pathlib.Path(sys.argv[1])
payload=base/"payload"
vendor=payload/"vendor"
assert (payload/"bin/biber").is_file()
manifest=json.loads((base/"portable/results/payload-manifest.json").read_text())
for key,meta in manifest["files"].items():
    path=payload/key
    assert path.is_file() and hashlib.sha256(path.read_bytes()).hexdigest()==meta["sha256"],key
for tag,expected in {
    "clone":["Clone.pm","auto/Clone/Clone.so"],
    "sub":["Sub/Identify.pm","Sub/Name.pm","auto/Sub/Identify/Identify.so","auto/Sub/Name/Name.so"],
    "csv":["Text/CSV_XS.pm","auto/Text/CSV_XS/CSV_XS.so"],
}.items():
    root=base/tag/"vendor"
    for path in expected:
        src=root/path
        assert src.is_file(),str(src)
        if path.endswith(".so"):
            data=src.read_bytes()
            assert data[:4]==b"\x7fELF" and data[4:6]==b"\x02\x01" and int.from_bytes(data[18:20],"little")==62,path
        dest=vendor/path
        dest.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(src,dest)
    for path in root.rglob("*"):
        if path.is_file():
            assert str(path.relative_to(root)) in expected,("Unreviewed vendor file",str(path))
print("Verified portable file hashes and overlaid four target-native XS modules.")
