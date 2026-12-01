#!/usr/bin/env python3
"""Repack only resources from the previously verified immutable catalog."""
import collections, hashlib, json, pathlib, sys, zipfile
old, profile_path, out = map(pathlib.Path, sys.argv[1:4])
out.mkdir(parents=True,exist_ok=True)
original=(old/"index.json").read_bytes()
trusted="deadb5f1d54a088062a127a54753f22d9ed4a52112287fea972f3524cca2f424"
assert hashlib.sha256(original).hexdigest()==trusted
catalog=json.loads(original)
profile=json.loads(profile_path.read_text())
assert profile["catalog_sha256"]==trusted
default=set(profile["default_font_digests"])
extra=set(profile["optional_font_digests"])
font_digests={r["sha256"] for r in catalog["files"].values() if r["pack"]=="fonts"}
assert not default&extra and default|extra==font_digests
for r in catalog["files"].values():
    if r["pack"]=="fonts" and r["sha256"] in extra:
        r["pack"]="fonts-extra"
index=json.dumps(catalog,sort_keys=True,separators=(",",":")).encode()
digest=hashlib.sha256(index).hexdigest()
(out/"index.json").write_bytes(index)
groups=collections.defaultdict(dict)
for r in catalog["files"].values():
    groups[r["pack"]][r["sha256"]]=r["size"]
summary={"catalog_sha256":digest,"packs":{}}
default_dir=out/"default"
default_dir.mkdir(exist_ok=True)
(default_dir/"index.json").write_bytes(index)
(default_dir/"blobs").mkdir(exist_ok=True)
all_dir=out/"complete"
all_dir.mkdir(exist_ok=True)
(all_dir/"index.json").write_bytes(index)
(all_dir/"blobs").mkdir(exist_ok=True)
with zipfile.ZipFile(old/"runtime.zip") as runtime, zipfile.ZipFile(old/"fonts.zip") as fonts:
    for owner in ("runtime","fonts","fonts-extra"):
        source=runtime if owner=="runtime" else fonts
        dest=out/(owner+".zip")
        manifest={"schema":1,"pack":owner,"catalog_sha256":digest,"blobs":groups[owner]}
        with zipfile.ZipFile(dest,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=6) as z:
            z.writestr("manifest.json",json.dumps(manifest,sort_keys=True))
            z.writestr("index.json",index)
            for name,size in sorted(groups[owner].items()):
                data=source.read("blobs/"+name)
                assert len(data)==size and hashlib.sha256(data).hexdigest()==name
                z.writestr("blobs/"+name,data)
                (all_dir/"blobs"/name).write_bytes(data)
                if owner!="fonts-extra":
                    # Use hard links to avoid storing identical resources twice during CI.
                    (default_dir/"blobs"/name).hardlink_to(all_dir/"blobs"/name)
            for item in source.namelist():
                if item.startswith("notices/"):
                    z.writestr(item,source.read(item))
        with zipfile.ZipFile(dest) as z:
            assert z.testzip() is None
            for name,size in groups[owner].items():
                data=z.read("blobs/"+name)
                assert len(data)==size and hashlib.sha256(data).hexdigest()==name
        summary["packs"][owner]={"archive_bytes":dest.stat().st_size,"blobs":len(groups[owner])}
assert set(p.name for p in (default_dir/"blobs").iterdir())==set(groups["runtime"])|default
assert set(p.name for p in (all_dir/"blobs").iterdir())==set(groups["runtime"])|font_digests
(out/"pack-summary.json").write_text(json.dumps(summary,indent=2))
print(json.dumps(summary,indent=2))
