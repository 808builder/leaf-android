#!/usr/bin/env python3
"""Create a new immutable catalog from a validated overlay; retain every old resource
except the intentionally regenerated active map. New package resources are optional.
The old catalog and its installed files remain untouched.
"""
import collections, hashlib, json, pathlib, sys, zipfile
source, overlay, selection, target = map(pathlib.Path,sys.argv[1:5])
target.mkdir(parents=True,exist_ok=True)
old_bytes=(source/"index.json").read_bytes()
assert hashlib.sha256(old_bytes).hexdigest()=="3289532ab59374a320be06917b2ba673c95a8289b493a89577eb5bdf18fb0ecf"
old=json.loads(old_bytes)
catalog=json.loads((overlay/"index.json").read_text())
files=catalog["files"]
report=json.loads((overlay/"overlay-summary.json").read_text())
assert not any(report[k] for k in ("conflicts","map_entry_conflicts","missing_added_map_resources","missing_declared_paths"))
record=json.loads(selection.read_text())
name=record["name"]
assert name=="lm"
for alias,row in old["files"].items():
    assert alias in files
    if alias!="pdftex.map":assert files[alias]["sha256"]==row["sha256"],alias
# Use the existing Android-compatible pack schema. fonts-extra is the legacy
# owner ID for optional resources, including newly added LaTeX source files.
for alias,row in files.items():
    if row["pack"]=="upstream":
        row["pack"]="runtime" if alias=="pdftex.map" else "fonts-extra"
catalog["release"]="2021-overlay-lm-v1"
index=json.dumps(catalog,sort_keys=True,separators=(",",":")).encode()
digest=hashlib.sha256(index).hexdigest()
(target/"index.json").write_bytes(index)
groups=collections.defaultdict(dict)
for row in files.values():
    groups[row["pack"]][row["sha256"]]=row["size"]
# All selected upstream resources that are optional in the resulting catalog.
# Include same-byte aliases already present in the old optional font library.
path_rows=json.loads((overlay/"upstream-path-index.json").read_text())
package_digests={row["sha256"] for row in path_rows.values()} & set(groups["fonts-extra"])
assert files["lmodern.sty"]["sha256"] in package_digests
assert package_digests
summary={"catalog_sha256":digest,"baseline_catalog_sha256":hashlib.sha256(old_bytes).hexdigest(),"packs":{},"new_package":name}
stage=target/"default";stage.mkdir(exist_ok=True)
(stage/"index.json").write_bytes(index);(stage/"blobs").mkdir(exist_ok=True)
with zipfile.ZipFile(source/"runtime.zip") as runtime,zipfile.ZipFile(source/"fonts.zip") as fonts,zipfile.ZipFile(source/"fonts-extra.zip") as extra:
    archives={"runtime":runtime,"fonts":fonts,"fonts-extra":extra}
    def read_blob(key,owner):
        f=overlay/"blobs"/key
        if f.is_file():data=f.read_bytes()
        else:data=archives[owner].read("blobs/"+key)
        assert len(data)==groups[owner][key] and hashlib.sha256(data).hexdigest()==key
        return data
    def write_pack(filename, owner, selected, subset=False):
        manifest={"schema":1,"pack":owner,"catalog_sha256":digest,"blobs":{k:groups[owner][k] for k in sorted(selected)}}
        if subset:manifest.update(kind="resource-subset",package="lm")
        dest=target/filename
        with zipfile.ZipFile(dest,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=6) as z:
            z.writestr("manifest.json",json.dumps(manifest,sort_keys=True))
            if not subset:z.writestr("index.json",index)
            for key in sorted(selected):
                data=read_blob(key,owner)
                z.writestr("blobs/"+key,data)
                if owner!="fonts-extra":(stage/"blobs"/key).write_bytes(data)
            for member in archives[owner].namelist():
                if member.startswith("notices/"):z.writestr(member,archives[owner].read(member))
        with zipfile.ZipFile(dest) as z:
            assert z.testzip() is None
            for key in selected:
                assert hashlib.sha256(z.read("blobs/"+key)).hexdigest()==key
        summary["packs"][filename]={"bytes":dest.stat().st_size,"blobs":len(selected)}
    for owner in ("runtime","fonts","fonts-extra"):
        write_pack(owner+".zip",owner,set(groups[owner]))
    write_pack("lm.zip","fonts-extra",package_digests,True)
(target/"pack-summary.json").write_text(json.dumps(summary,indent=2))
print(json.dumps(summary,indent=2))
