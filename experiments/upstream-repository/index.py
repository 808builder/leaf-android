#!/usr/bin/env python3
"""Index actual upstream TeX Live package metadata without modifying Leaf's runtime."""
import collections, hashlib, json, pathlib, re, sys, tarfile
db, output = map(pathlib.Path,sys.argv[1:3])
output.mkdir(parents=True,exist_ok=True)
data=db.read_bytes()
packages={}
by_name=collections.defaultdict(set)
for block in re.split(r"\r?\n\r?\n",data.decode("utf-8",errors="replace")):
    row={"depends":[],"runfiles":[],"execute":[]}
    section=None
    for line in block.splitlines():
        if line.startswith(" "):
            if section=="runfiles":
                path=line.strip().split()[0] if line.strip() else ""
                if path:row["runfiles"].append(path)
            continue
        key,_,value=line.partition(" ")
        section=key
        if key in ("name","category","revision","containerchecksum","containersize"):
            row[key]=value
        elif key=="depend":row["depends"].append(value)
        elif key=="execute":row["execute"].append(value)
    name=row.get("name","")
    if not re.fullmatch(r"[A-Za-z0-9_.+-]+",name) or name in (".",".."):continue
    packages[name]=row
    for path in row["runfiles"]:
        if path.startswith(("texmf-dist/","RELOC/")):
            by_name[pathlib.PurePosixPath(path).name].add(name)
assert len(packages)>3000 and len(by_name)>50000
def dependencies(name):
    visited=set();unresolved=set();stack=[name]
    while stack:
        package=stack.pop()
        if package in visited:continue
        if package not in packages:
            unresolved.add(package);continue
        visited.add(package);stack.extend(packages[package]["depends"])
    return sorted(visited),sorted(unresolved)
result={"schema":1,"distribution":"TeX Live 2021 frozen final","database_sha512":hashlib.sha512(data).hexdigest(),
        "packages":packages,"filename_owners":{name:sorted(owners) for name,owners in by_name.items()}}
(output/"upstream-index.json").write_text(json.dumps(result,sort_keys=True,separators=(",",":")))
for file in ("lmodern.sty","amsmath.sty","tikz.sty","beamer.cls"):
    owners=sorted(by_name[file])
    assert owners,(file,"not indexed")
    print(file,"->",owners)
owners=sorted(by_name["lmodern.sty"])
assert len(owners)==1,owners
name=owners[0];row=packages[name]
checksum=row.get("containerchecksum","")
assert re.fullmatch(r"[0-9a-fA-F]{128}",checksum),row
closure,unresolved=dependencies(name)
selection={"name":name,"archive":name+".tar.xz","sha512":checksum,"dependencies":closure,
           "unresolved_dependencies":unresolved,"execute":row["execute"],"runfiles":row["runfiles"]}
(output/"latin-modern-selection.json").write_text(json.dumps(selection,indent=2))
print("Indexed",len(packages),"actual TeX Live packages and",len(by_name),"runtime basenames")
print("Latin Modern archive:",selection["archive"])
print("Declared dependency closure:",closure,"unresolved:",unresolved)
print("Install actions:",row["execute"])
