#!/usr/bin/env python3
"""Inspect downloaded upstream data without extracting or executing archive members."""
import hashlib,json,pathlib,sys,tarfile
selection,archive,out=map(pathlib.Path,sys.argv[1:4])
record=json.loads(selection.read_text())
assert hashlib.sha512(archive.read_bytes()).hexdigest().lower()==record["sha512"].lower(),"Upstream archive checksum mismatch"
paths=[]
with tarfile.open(archive,"r:xz") as tar:
    for item in tar:
        path=pathlib.PurePosixPath(item.name)
        assert not path.is_absolute() and ".." not in path.parts
        if item.isfile():paths.append(str(path))
assert any(pathlib.PurePosixPath(p).name=="lmodern.sty" for p in paths),"Package did not contain missing resource"
(out/"latin-modern-archive-report.json").write_text(json.dumps({"verified_sha512":record["sha512"],"members":paths,"contains_lmodern_sty":True},indent=2))
print("PASS: metadata-selected upstream archive contains lmodern.sty and matches published SHA-512")
