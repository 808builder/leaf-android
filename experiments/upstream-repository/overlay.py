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
new_names=[];identical=[];conflicts=[];found=set();maps={}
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
        if name in files:
            if files[name]["sha256"]!=digest:
                # Do not silently override an existing baseline resource.
                conflicts.append({"name":name,"upstream_sha256":digest,"baseline_sha256":files[name]["sha256"]})
                continue
            identical.append(name)
        else:
            files[name]={"sha256":digest,"size":len(data),"origin":"upstream/"+record["name"]+"/"+rel,"pack":"upstream"}
            new_names.append(name)
        (blobs/digest).write_bytes(data)
        if name.endswith(".map"):maps[name]=data
assert "lmodern.sty" in files and (blobs/files["lmodern.sty"]["sha256"]).is_file()
# Support only declarative addMap operations. Never run a shell or install hook.
base_map=(blobs/files["pdftex.map"]["sha256"]).read_bytes()
lines=base_map.decode("latin1").splitlines()
keys={line.split()[0] for line in lines if line.strip() and not line.lstrip().startswith(("%","#"))}
added=[]
for action in record["execute"]:
    match=re.fullmatch(r"addMap ([A-Za-z0-9_.+-]+\.map)",action)
    assert match,"Unsupported upstream install action: "+action
    name=match[1]
    assert name in files and (blobs/files[name]["sha256"]).is_file(),"Map unavailable"
    data=(blobs/files[name]["sha256"]).read_bytes()
    for line in data.decode("latin1").splitlines():
        if not line.strip() or line.lstrip().startswith(("%","#")):continue
        key=line.split()[0]
        if key not in keys:
            lines.append(line);keys.add(key);added.append(key)
merged=("\n".join(lines)+"\n").encode("latin1")
digest=hashlib.sha256(merged).hexdigest();(blobs/digest).write_bytes(merged)
files["pdftex.map"]={"sha256":digest,"size":len(merged),"origin":"experiment/merged-pdftex.map","pack":"upstream"}
(out/"index.json").write_text(json.dumps(catalog,sort_keys=True,separators=(",",":")))
summary={"package":record["name"],"new_aliases":len(new_names),"identical_aliases":len(identical),
         "conflicts":conflicts,"map_entries_added":len(added),"missing_declared_paths":sorted(declared-found)}
(out/"overlay-summary.json").write_text(json.dumps(summary,indent=2))
print(json.dumps(summary,indent=2))
# The overlay intentionally refuses different-byte collisions rather than claiming
# that mixing two distributions is safe. Reports survive a failed experiment.
assert not conflicts,"Different-byte baseline conflicts require a new coherent runtime"
