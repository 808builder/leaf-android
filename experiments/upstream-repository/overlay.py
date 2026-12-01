#!/usr/bin/env python3
"""Build a disposable runtime overlay from an upstream package selected by metadata.
Do not modify the installed or previously verified catalog. No package scripts run.
"""
import hashlib,json,pathlib,re,sys,tarfile,zipfile
source, selection, archive, out = map(pathlib.Path,sys.argv[1:5])
out.mkdir(parents=True,exist_ok=True)
blobs=out/"blobs";blobs.mkdir(exist_ok=True)
index=(source/"index.json").read_bytes()
assert hashlib.sha256(index).hexdigest()=="3289532ab59374a320be06917b2ba673c95a8289b493a89577eb5bdf18fb0ecf"
catalog=json.loads(index)
files=catalog["files"]
record=json.loads(selection.read_text())
assert not record["unresolved_dependencies"],record
assert record["dependencies"]==[record["name"]],"This prototype requires a self-contained upstream package"
assert hashlib.sha512(archive.read_bytes()).hexdigest().lower()==record["sha512"].lower()
for owner in ("runtime","fonts"):
    with zipfile.ZipFile(source/(owner+".zip")) as z:
        for name in z.namelist():
            if name.startswith("blobs/"):
                data=z.read(name);digest=name[6:]
                assert hashlib.sha256(data).hexdigest()==digest
                (blobs/digest).write_bytes(data)
# Normalize relocatable and installed paths consistently.
def relative(path):
    for prefix in ("RELOC/","texmf-dist/"):
        if path.startswith(prefix):return path[len(prefix):]
    return path
declared={relative(p) for p in record["runfiles"]}
new_names=[];identical=[];conflicts=[];map_variants=[];found=set();maps={};path_index={}
# Keep only runtime resources enumerated in upstream metadata.
with tarfile.open(archive,"r:xz") as tar:
    for member in tar:
        path=pathlib.PurePosixPath(member.name)
        assert not path.is_absolute() and ".." not in path.parts
        if not member.isfile():continue
        rel=relative(str(path))
        if rel not in declared:continue
        found.add(rel)
        name=path.name
        assert re.fullmatch(r"[A-Za-z0-9_.+ -]{1,200}",name)
        assert member.size<=32*1024*1024
        data=tar.extractfile(member).read()
        assert len(data)==member.size
        digest=hashlib.sha256(data).hexdigest()
        row={"sha256":digest,"size":len(data),"origin":"upstream/"+record["name"]+"/"+rel,"pack":"upstream"}
        assert rel not in path_index or path_index[rel]["sha256"]==digest,("Conflicting package path",rel)
        path_index[rel]=row
        (blobs/digest).write_bytes(data)
        if name.endswith(".map"):maps[rel]=data
        if name in files:
            if files[name]["sha256"]!=digest:
                collision={"name":name,"upstream_path":rel,"upstream_sha256":digest,
                           "baseline_origin":files[name]["origin"],"baseline_sha256":files[name]["sha256"]}
                # Maps for different drivers often share a basename. Retain the
                # baseline alias and the upstream path separately. Only an explicit
                # addMap registration may select a package-owned map below.
                if name.endswith(".map") and rel.startswith("fonts/map/"):
                    map_variants.append(collision)
                else:
                    conflicts.append(collision)
                continue
            identical.append(name)
        else:
            files[name]=row
            new_names.append(name)
assert "lmodern.sty" in files and (blobs/files["lmodern.sty"]["sha256"]).is_file()
# Support only declarative addMap operations. Never run a shell or install hook.
base_map=(blobs/files["pdftex.map"]["sha256"]).read_bytes()
lines=base_map.decode("latin1").splitlines()
def active(line):
    return line.strip() and not line.lstrip().startswith(("%","#"))
keys={line.split()[0]:line.strip() for line in lines if active(line)}
added=[];map_conflicts=[];registered_maps=[]
missing_map_resources=[]
for action in record["execute"]:
    match=re.fullmatch(r"addMap ([A-Za-z0-9_.+-]+\.map)",action)
    assert match,"Unsupported upstream install action: "+action
    name=match[1]
    candidates=[rel for rel in maps if pathlib.PurePosixPath(rel).name==name]
    # Prefer the declared package's pdfTeX map over other driver variants.
    preferred=[rel for rel in candidates if rel.startswith("fonts/map/pdftex/")]
    if preferred:candidates=preferred
    assert candidates and len({hashlib.sha256(maps[rel]).hexdigest() for rel in candidates})==1,("Ambiguous registered map",name,candidates)
    chosen=sorted(candidates)[0]
    registered_maps.append(chosen)
    data=maps[chosen]
    for line in data.decode("latin1").splitlines():
        if not active(line):continue
        key=line.split()[0]
        if key in keys:
            if keys[key].split()!=line.strip().split():
                # Preserve existing mapping and report rather than overwriting it.
                map_conflicts.append({"font":key,"baseline":keys[key],"incoming":line.strip()})
            continue
        for resource in re.findall(r"<+\[?([^\s<>\[\]]+\.(?:pfb|pfa|enc|ttf|otf))",line):
            if resource not in files or not (blobs/files[resource]["sha256"]).is_file():
                missing_map_resources.append({"font":key,"resource":resource})
        lines.append(line);keys[key]=line.strip();added.append(key)
merged=("\n".join(lines)+"\n").encode("latin1")
digest=hashlib.sha256(merged).hexdigest();(blobs/digest).write_bytes(merged)
files["pdftex.map"]={"sha256":digest,"size":len(merged),"origin":"experiment/merged-pdftex.map","pack":"upstream"}
(out/"index.json").write_text(json.dumps(catalog,sort_keys=True,separators=(",",":")))
summary={"package":record["name"],"new_aliases":len(new_names),"identical_aliases":len(identical),
         "conflicts":conflicts,"preserved_map_variants":map_variants,"map_entry_conflicts":map_conflicts,
         "registered_maps":registered_maps,"missing_added_map_resources":missing_map_resources,
         "map_entries_added":len(added),"missing_declared_paths":sorted(declared-found)}
(out/"upstream-path-index.json").write_text(json.dumps(path_index,sort_keys=True))
(out/"overlay-summary.json").write_text(json.dumps(summary,indent=2))
print(json.dumps(summary,indent=2))
# Retain distinct driver map variants, but reject conflicts in actual runtime aliases
# and changes to already active mappings. This is still only a disposable overlay.
assert not conflicts,"Different-byte non-map alias conflicts require a new coherent runtime"
assert not map_conflicts,"Conflicting active font mappings require a coherent runtime"
assert not missing_map_resources,"New font map refers to unavailable resources"
assert not declared-found,"Missing declared package files"
