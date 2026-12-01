#!/usr/bin/env python3
"""Experimental immutable blob packs. All aliases retained; unused engine dumps excluded.
The archives are not Android-installable yet. Build and verify roundtrip before publication.
"""
import collections, hashlib, json, pathlib, re, shutil, sys, zipfile
source, fmt, target = map(pathlib.Path, sys.argv[1:4])
origins = json.loads((source.parent / "texlive-index.json").read_text())
target.mkdir(parents=True, exist_ok=True)
blobs = target / "blobs"
blobs.mkdir(exist_ok=True)
files, owners, sizes = {}, {}, {}
excluded = []
def classify(origin, name):
    # Separate large font binaries without losing any mapped font.
    if "/fonts/type1/" in origin or "/fonts/opentype/" in origin or "/fonts/truetype/" in origin:
        return "fonts"
    return "runtime"
def record(name, data, origin):
    if not re.fullmatch(r"[A-Za-z0-9_.+ -]{1,200}", name) or name in (".", ".."):
        raise ValueError("Invalid alias: " + name)
    digest = hashlib.sha256(data).hexdigest()
    owner = classify(origin, name)
    if digest not in owners:
        (blobs / digest).write_bytes(data)
        owners[digest] = owner
        sizes[digest] = len(data)
    # Core resources win if identical bytes also occur in a font pack.
    if owner == "runtime":
        owners[digest] = owner
    files[name] = {"sha256":digest, "size":len(data), "origin":origin}
for p in sorted(source.iterdir()):
    if not p.is_file():
        continue
    origin = origins.get(p.name, "generated/" + p.name)
    # Only prune format dumps for engines not provided by Leaf, never package files.
    if p.suffix in (".fmt", ".base", ".mem") or "/web2c/luatex/" in origin or "/web2c/luahbtex/" in origin:
        excluded.append(p.name)
        continue
    record(p.name, p.read_bytes(), origin)
record("swiftlatexpdftex.fmt", fmt.read_bytes(), "generated/swiftlatexpdftex.fmt")
for entry in files.values():
    entry["pack"] = owners[entry["sha256"]]
catalog = {"schema":1, "runtime":"texlive-2021-swiftlatex-20220220", "files":files}
catalog_bytes = json.dumps(catalog,sort_keys=True,separators=(",",":")).encode()
(target / "index.json").write_bytes(catalog_bytes)
catalog_hash = hashlib.sha256(catalog_bytes).hexdigest()
summary = {"aliases":len(files), "unique_blobs":len(owners), "excluded_engine_files":excluded,
           "catalog_sha256":catalog_hash, "packs":{}}
for owner in ("runtime","fonts"):
    members = sorted(d for d, group in owners.items() if group == owner)
    dest = target / (owner + ".zip")
    manifest = {"schema":1,"pack":owner,"catalog_sha256":catalog_hash,
                "blobs":{digest:sizes[digest] for digest in members}}
    with zipfile.ZipFile(dest,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        z.writestr("manifest.json",json.dumps(manifest,sort_keys=True))
        z.writestr("index.json",catalog_bytes)
        for digest in members:
            z.write(blobs / digest, "blobs/" + digest)
        for notice in sorted((source.parent / "notices").glob("*copyright.txt")):
            z.write(notice,"notices/"+notice.name)
    # Verify the actual ZIP, not just the staging directory.
    with zipfile.ZipFile(dest) as z:
        assert z.testzip() is None
        assert hashlib.sha256(z.read("index.json")).hexdigest() == catalog_hash
        for digest in members:
            data = z.read("blobs/"+digest)
            assert len(data) == sizes[digest] and hashlib.sha256(data).hexdigest() == digest
    summary["packs"][owner] = {"blobs":len(members),"raw_bytes":sum(sizes[d] for d in members),"archive_bytes":dest.stat().st_size}
# Recreate all aliases from immutable blobs and compare every retained file.
for name, entry in files.items():
    original = fmt if name == "swiftlatexpdftex.fmt" else source / name
    assert original.read_bytes() == (blobs / entry["sha256"]).read_bytes(), name
(target / "pack-summary.json").write_text(json.dumps(summary,indent=2))
print(json.dumps(summary,indent=2))
