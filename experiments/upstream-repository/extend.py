#!/usr/bin/env python3
"""Extend a frozen Leaf catalog with map-free TeX Live packages and declared dependencies.
Fail closed on ambiguous ownership, incompatible resource aliases, unsupported dependencies
or install actions. No scripts run; old resource bytes are never overwritten.
"""
import hashlib,json,pathlib,re,sys,tarfile,io,urllib.request,zipfile,collections
from runtime_paths import relative
packs,repo,metadata,out=map(pathlib.Path,sys.argv[1:5])
requested=sys.argv[5:]
assert requested and len(requested)<=20
out.mkdir(parents=True,exist_ok=True)
(out/"packages").mkdir(exist_ok=True)
old_index=(packs/"index.json").read_bytes()
old_hash=hashlib.sha256(old_index).hexdigest()
assert old_hash=="514f0595a9bc8e6c52c8928c7a0e7f47e09b448a20d12f07835a24fcadd09c21"
catalog=json.loads(old_index);files=catalog["files"]
repository=json.loads((repo/"repository.json").read_text())
assert repository["catalog_sha256"]==old_hash
db=json.loads(metadata.read_text())
assert db["database_sha512"]=="783f4f12bac5483da09a07f554f0dd73c06145233b447d1425b370a5efcc1f0c6f11c61a97ffe4d1864e3f2d49ab8c622806f11e953f1294f2a368959956cec0"
new_packages={}; new_blobs={}; report=[]
# A dependency that is fully represented in the existing pdfTeX runtime can
# be reused. Its version is not silently replaced with the upstream version;
# actual compiler regression tests validate this mixed-version candidate.
# Lua helpers do not execute in this pdfTeX-only runtime.
def relevant(record):
    paths={relative(p) for p in record["runfiles"]}
    assert None not in paths,("Unsupported runtime path",record["name"])
    return {p for p in paths if not p.endswith(".lua")}
visiting=set();visited=set();order=[];reused=[]
def visit(pkg):
    assert pkg in db["packages"],("Unresolved dependency",pkg)
    if pkg in visited:return
    assert pkg not in visiting,("Dependency cycle",pkg)
    visiting.add(pkg)
    record=db["packages"][pkg]
    assert record["category"]=="Package" and not record["execute"],("Unsupported install actions",pkg)
    for dep in sorted(record["depends"]):visit(dep)
    declared=relevant(record)
    assert declared,("No pdfTeX runtime files",pkg)
    if all(pathlib.PurePosixPath(p).name in files for p in declared):
        reused.append({"package":pkg,"reason":"All pdfTeX runtime aliases already cataloged"})
    else:order.append(pkg)
    visiting.remove(pkg);visited.add(pkg)
for name in requested:
    assert re.fullmatch(r"[A-Za-z0-9_.+-]{1,200}",name)
    if name in files:continue
    owners=db["filename_owners"].get(name,[])
    assert len(owners)==1,("Unresolved or ambiguous ownership",name,owners)
    visit(owners[0])
assert len(order)<=30,("Dependency closure too large",order)
for pkg in order:
    record=db["packages"][pkg]
    name=next((n for n in requested if pkg in db["filename_owners"].get(n,[])),pkg)
    assert re.fullmatch(r"[a-z0-9-]{1,120}",pkg)
    assert pkg not in repository["packages"],("Already indexed",pkg)
    assert not record["execute"],("Needs map resolver",pkg)
    assert record["category"]=="Package"
    declared=relevant(record)
    assert declared and None not in declared and all(p.startswith(("tex/","bibtex/")) for p in declared),("Not a pure TeX/BibTeX package",pkg)
    assert int(record["containersize"])<=5*1024*1024
    assert re.fullmatch(r"[a-f0-9]{128}",record["containerchecksum"])
    url="https://ftp.math.utah.edu/pub/tex/historic/systems/texlive/2021/tlnet-final/archive/"+pkg+".tar.xz"
    with urllib.request.urlopen(url,timeout=45) as response:
        data=response.read(5*1024*1024+1)
    assert len(data)==int(record["containersize"]) and hashlib.sha512(data).hexdigest()==record["containerchecksum"],("Archive mismatch",pkg)
    seen=set();assigned={};added=[];archive_paths=[]
    with tarfile.open(fileobj=io.BytesIO(data),mode="r:xz") as archive:
        for item in archive:
            path=pathlib.PurePosixPath(item.name)
            assert not path.is_absolute() and ".." not in path.parts
            if not item.isfile():continue
            archive_paths.append(item.name)
            rel=relative(item.name)
            if rel not in declared:continue
            assert rel not in seen and item.size<=8*1024*1024
            seen.add(rel);alias=path.name
            assert re.fullmatch(r"[A-Za-z0-9_.+ -]{1,200}",alias)
            raw=archive.extractfile(item).read();assert len(raw)==item.size
            digest=hashlib.sha256(raw).hexdigest()
            if alias in files:
                assert files[alias]["sha256"]==digest,("Conflicting resource",alias)
                continue
            # Reuse identical already-authorized content where possible.
            matches=[r for r in files.values() if r["sha256"]==digest]
            if matches:
                row=dict(matches[0]);row["origin"]="upstream/"+pkg+"/"+rel
                files[alias]=row
                if row["pack"]=="fonts-extra":
                    existing=next((repository["resources"].get(n) for n,r in files.items() if r["sha256"]==digest and repository["resources"].get(n)),None)
                    if existing:repository["resources"][alias]=existing
                    else:
                        assert digest in assigned
                        repository["resources"][alias]=pkg
            else:
                files[alias]={"sha256":digest,"size":len(raw),"pack":"fonts-extra","origin":"upstream/"+pkg+"/"+rel}
                new_blobs[digest]=raw;assigned[digest]=len(raw)
                repository["resources"][alias]=pkg
            added.append(alias)
    assert seen==declared,("Incomplete package",pkg,declared-seen,archive_paths[:30])
    if assigned:new_packages[pkg]=assigned
    report.append({"package":pkg,"requested":name,"revision":record["revision"],"sha512":record["containerchecksum"],"added":added,"archive_paths":archive_paths})
assert all(n in files for n in requested)
catalog["release"]="2021-overlay-extensions-v2"
index=json.dumps(catalog,sort_keys=True,separators=(",",":")).encode()
trusted=hashlib.sha256(index).hexdigest()
(out/"index.json").write_bytes(index)
repository["catalog_sha256"]=trusted
def rebind(source,dest,owner,old_manifest,subset=False):
    manifest=dict(old_manifest);manifest["catalog_sha256"]=trusted
    with zipfile.ZipFile(source) as src,zipfile.ZipFile(dest,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=6) as dst:
        assert old_manifest["catalog_sha256"]==old_hash and old_manifest["pack"]==owner
        dst.writestr("manifest.json",json.dumps(manifest,sort_keys=True))
        if not subset:dst.writestr("index.json",index)
        for key,size in sorted(manifest["blobs"].items()):
            data=src.read("blobs/"+key);assert len(data)==size and hashlib.sha256(data).hexdigest()==key
            dst.writestr("blobs/"+key,data)
        for member in src.namelist():
            if member.startswith("notices/"):dst.writestr(member,src.read(member))
    return manifest
for owner in ("runtime","fonts"):
    src=packs/(owner+".zip")
    with zipfile.ZipFile(src) as z:manifest=json.loads(z.read("manifest.json"))
    rebind(src,out/src.name,owner,manifest)
for pkg,row in sorted(repository["packages"].items()):
    src=repo/row["path"];dest=out/row["path"]
    assert src.stat().st_size==row["bytes"] and hashlib.sha256(src.read_bytes()).hexdigest()==row["sha256"]
    with zipfile.ZipFile(src) as z:manifest=json.loads(z.read("manifest.json"))
    rebind(src,dest,"fonts-extra",manifest,True)
    row.update(bytes=dest.stat().st_size,sha256=hashlib.sha256(dest.read_bytes()).hexdigest())
for pkg,blobs in new_packages.items():
    dest=out/"packages"/(pkg+".zip")
    manifest={"schema":1,"kind":"resource-subset","pack":"fonts-extra","package":pkg,"catalog_sha256":trusted,"blobs":blobs}
    with zipfile.ZipFile(dest,"w",compression=zipfile.ZIP_DEFLATED) as z:
        z.writestr("manifest.json",json.dumps(manifest,sort_keys=True))
        for digest in sorted(blobs):z.writestr("blobs/"+digest,new_blobs[digest])
    repository["packages"][pkg]={"path":"packages/"+dest.name,"bytes":dest.stat().st_size,"sha256":hashlib.sha256(dest.read_bytes()).hexdigest(),"blobs":len(blobs)}
# Audit every optional alias and every installed package's disjoint blob ownership.
seen_blobs=set();expected={r["sha256"]:r["size"] for r in files.values() if r["pack"]=="fonts-extra"}
for pkg,row in repository["packages"].items():
    with zipfile.ZipFile(out/row["path"]) as z:
        m=json.loads(z.read("manifest.json"))
        assert m["catalog_sha256"]==trusted and m["package"]==pkg
        assert not seen_blobs.intersection(m["blobs"])
        seen_blobs.update(m["blobs"])
        for key,size in m["blobs"].items():assert expected[key]==size
        for alias,owner in repository["resources"].items():
            if owner==pkg:assert files[alias]["sha256"] in m["blobs"]
assert seen_blobs==set(expected)
assert set(repository["resources"])=={n for n,r in files.items() if r["pack"]=="fonts-extra"}
(out/"repository.json").write_text(json.dumps(repository,sort_keys=True,indent=2))
(out/"extension-report.json").write_text(json.dumps({"catalog_sha256":trusted,"packages":report,"reused_dependencies":reused,"resolution_order":order},indent=2))
print((out/"extension-report.json").read_text())
