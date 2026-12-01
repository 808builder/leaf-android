#!/usr/bin/env python3
"""Publish a static, versioned repository from the already verified runtime.

Package granularity is the original TeX Directory Structure resource family.
These are resource groups, NOT upstream tlmgr packages or complete upstream
dependency closures. All contents are bound to the existing trusted catalog.
"""
import collections, hashlib, json, pathlib, re, sys, zipfile
source, output = map(pathlib.Path, sys.argv[1:3])
output.mkdir(parents=True,exist_ok=True)
target=output/"packages"
target.mkdir(exist_ok=True)
index=(source/"index.json").read_bytes()
trusted="514f0595a9bc8e6c52c8928c7a0e7f47e09b448a20d12f07835a24fcadd09c21"
assert hashlib.sha256(index).hexdigest()==trusted
catalog=json.loads(index)["files"]
def family(origin):
    parts=pathlib.PurePosixPath(origin).parts
    if "fonts" in parts:
        tail=parts[parts.index("fonts")+1:]
        if len(tail)>=4:
            return "/".join(tail[1:-1])
    return "other"
# Give identical blobs one owner, even when several resource aliases exist.
by_digest=collections.defaultdict(list)
for alias,row in catalog.items():
    if row["pack"]=="fonts-extra":
        by_digest[row["sha256"]].append((alias,row))
with zipfile.ZipFile(source/"lm.zip") as lm:
    lm_manifest=json.loads(lm.read("manifest.json"))
    assert lm_manifest["catalog_sha256"]==trusted
    lm_digests=set(lm_manifest["blobs"])
    assert lm_digests<=set(by_digest)
groups=collections.defaultdict(dict)
aliases={}
for digest,rows in sorted(by_digest.items()):
    group=min(family(row["origin"]) for _,row in rows)
    slug=re.sub(r"[^a-z0-9-]+","-",group.lower()).strip("-")
    package="lm" if digest in lm_digests else slug+"-"+hashlib.sha256(group.encode()).hexdigest()[:8]
    groups[package][digest]=rows[0][1]["size"]
    for alias,row in rows:
        aliases[alias]=package
repo={"schema":1,"catalog_sha256":trusted,"packages":{},"resources":aliases}
with zipfile.ZipFile(source/"fonts-extra.zip") as full:
    full_manifest=json.loads(full.read("manifest.json"))
    assert set(full_manifest["blobs"])==set(by_digest)
    for package,blobs in sorted(groups.items()):
        dest=target/(package+".zip")
        manifest={"schema":1,"kind":"resource-subset","pack":"fonts-extra",
                  "package":package,"catalog_sha256":trusted,"blobs":blobs}
        with zipfile.ZipFile(dest,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=6) as z:
            z.writestr("manifest.json",json.dumps(manifest,sort_keys=True))
            for digest,size in sorted(blobs.items()):
                data=full.read("blobs/"+digest)
                assert len(data)==size and hashlib.sha256(data).hexdigest()==digest
                z.writestr("blobs/"+digest,data)
            # Preserve the original bundle's notices, subject to distribution review.
            for name in full.namelist():
                if name.startswith("notices/"):
                    z.writestr(name,full.read(name))
        with zipfile.ZipFile(dest) as z:
            assert z.testzip() is None
            for digest,size in blobs.items():
                data=z.read("blobs/"+digest)
                assert len(data)==size and hashlib.sha256(data).hexdigest()==digest
        repo["packages"][package]={"path":"packages/"+dest.name,
            "bytes":dest.stat().st_size,"sha256":hashlib.sha256(dest.read_bytes()).hexdigest(),
            "blobs":len(blobs)}
        print(package, dest.stat().st_size, "bytes")
(output/"repository.json").write_text(json.dumps(repo,sort_keys=True,indent=2))
assert len(aliases)==sum(r["pack"]=="fonts-extra" for r in catalog.values())
assert sum(len(g) for g in groups.values())==len(by_digest)
print("Repository:",len(groups),"resource packages;",len(by_digest),"unique blobs;",len(aliases),"aliases")
