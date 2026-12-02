#!/usr/bin/env python3
"""Stage candidate architecture-independent Biber modules from authenticated,
version-checked Jammy packages. Never copy native host objects or core Perl.
This is an inventory and text payload, not a verified Android runtime.
"""
import hashlib,json,pathlib,subprocess,sys
base=pathlib.Path(sys.argv[1])
plan=json.loads((base/"plan/biber-source-plan.json").read_text())
out=base/"payload"
results=base/"results"
results.mkdir(parents=True,exist_ok=True)
out.mkdir(exist_ok=True)
roots=[pathlib.Path("/usr/share/perl5"),pathlib.Path("/usr/lib/x86_64-linux-gnu/perl5/5.34")]
records={}
skipped=[]
def run(*args):
    return subprocess.check_output(args,text=True).strip()
def stage(path,relative,package):
    data=path.read_bytes()
    if data.startswith((b"\x7fELF",b"!<arch>\n",b"MZ")) or b"\0" in data:
        skipped.append({"path":str(path),"package":package,"reason":"binary or non-text data"})
        return
    try:
        data.decode("utf-8")
    except UnicodeDecodeError:
        skipped.append({"path":str(path),"package":package,"reason":"not UTF-8 text"})
        return
    dst=out/relative
    digest=hashlib.sha256(data).hexdigest()
    key=str(relative)
    if key in records:
        assert records[key]["sha256"]==digest,("Conflicting module paths",key)
        return
    dst.parent.mkdir(parents=True,exist_ok=True)
    dst.write_bytes(data)
    records[key]={"sha256":digest,"package":package,"host_path":str(path)}
packages={row["binary"]:row for row in plan["observed_module_packages"]}
packages[plan["biber"]["binary"]]=plan["biber"]
for name,row in sorted(packages.items()):
    version=run("dpkg-query","-W","-f=${Version}",name)
    assert version==row["version"],("Package version drift",name,version,row["version"])
    if row["source"]=="perl":
        continue
    for item in run("dpkg-query","-L",name).splitlines():
        p=pathlib.Path(item)
        if not p.is_file() or p.is_symlink():
            continue
        for root in roots:
            if p.is_relative_to(root):
                relative=p.relative_to(root)
                if p.suffix in {".so",".a",".o",".bs"} or ".so." in p.name:
                    skipped.append({"path":str(p),"package":name,"reason":"host native object"})
                    break
                stage(p,pathlib.Path("vendor")/relative,name)
                break
        if name==plan["biber"]["binary"] and p.is_relative_to("/usr/share/biber"):
            stage(p,pathlib.Path("share/biber")/p.relative_to("/usr/share/biber"),name)
    copyright=pathlib.Path("/usr/share/doc")/name.split(":")[0]/"copyright"
    if copyright.is_file():
        stage(copyright,pathlib.Path("licenses")/(name.replace(":","_")+".txt"),name)
biber=pathlib.Path("/usr/bin/biber")
assert biber.read_bytes().startswith(b"#!") and b"perl" in biber.read_bytes().splitlines()[0]
stage(biber,pathlib.Path("bin/biber"),plan["biber"]["binary"])
assert (out/"bin/biber").is_file()
assert (out/"vendor/Biber.pm").is_file()
assert len(records)>100
report={"schema":1,"files":records,"skipped":skipped,
        "limitations":["Observed package closure only; missing files and features require additional tests.",
        "Vendor wrappers that require XS must use matching Android-built native modules.",
        "Do not deploy until target Perl version conflicts, data paths and licensing are resolved."]}
(results/"payload-manifest.json").write_text(json.dumps(report,indent=2,sort_keys=True)+"\n")
print("Staged text files:",len(records),"skipped:",len(skipped))
