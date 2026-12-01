#!/usr/bin/env python3
"""Recover a real WASM compile using only requested individual resource packages."""
import hashlib,json,os,pathlib,subprocess,sys,zipfile
source,repo_dir,engine,probe,fmt,out=map(pathlib.Path,sys.argv[1:7])
out.mkdir(parents=True,exist_ok=True)
blobs=out/"blobs";blobs.mkdir(exist_ok=True)
index=(source/"index.json").read_bytes()
(out/"index.json").write_bytes(index)
catalog=json.loads(index)["files"]
repo=json.loads((repo_dir/"repository.json").read_text())
assert repo["catalog_sha256"]==hashlib.sha256(index).hexdigest()
for owner in ("runtime","fonts"):
    with zipfile.ZipFile(source/(owner+".zip")) as z:
        for item in z.namelist():
            if item.startswith("blobs/"):
                data=z.read(item);digest=item[6:]
                assert hashlib.sha256(data).hexdigest()==digest
                (blobs/digest).write_bytes(data)
# A synthetic Palatino document has already been proven to need optional resources.
text=probe.read_text()
text=text.replace("const cases = [",r"""const cases = [
 ['palatino-fonts','\\documentclass{article}\\usepackage{mathpazo}\\begin{document}Palatino text and $x^2$.\\end{document}'],""")
fixture=out/"probe.cjs";fixture.write_text(text)
installed=set();total=0
env=dict(os.environ,LEAF_PACK_INDEX=str(out/"index.json"),LEAF_ONLY_CASE="palatino-fonts")
for attempt in range(1,20):
    logs=out/("attempt-"+str(attempt))
    result=subprocess.run(["node",str(fixture),str(engine),"/tmp/unused",str(fmt),str(logs)],env=env)
    row=json.loads((logs/"compatibility.json").read_text())[0]
    if result.returncode==0:
        assert installed,"Optional-resource test did not exercise recovery"
        assert len(installed)<len(repo["packages"])
        assert total < (source/"fonts-extra.zip").stat().st_size
        summary={"attempts":attempt,"packages":sorted(installed),"download_bytes":total,
                 "full_optional_archive_bytes":(source/"fonts-extra.zip").stat().st_size}
        (out/"recovery-summary.json").write_text(json.dumps(summary,indent=2))
        print("PASS: individual package recovery",json.dumps(summary))
        break
    requests=set()
    for lookup in row["unresolvedLookups"]:
        name=lookup.split("/",1)[-1]
        for alias in (name,name+".pfb",name+".pfa",name+".ttf",name+".otf"):
            if alias in repo["resources"]:
                requests.add(repo["resources"][alias])
    new=requests-installed
    assert new,("No recoverable resources",row)
    for package in sorted(new):
        meta=repo["packages"][package];archive=repo_dir/meta["path"]
        assert hashlib.sha256(archive.read_bytes()).hexdigest()==meta["sha256"]
        with zipfile.ZipFile(archive) as z:
            manifest=json.loads(z.read("manifest.json"))
            assert manifest["catalog_sha256"]==repo["catalog_sha256"]
            for digest,size in manifest["blobs"].items():
                data=z.read("blobs/"+digest)
                assert len(data)==size and hashlib.sha256(data).hexdigest()==digest
                assert any(r["sha256"]==digest and r["pack"]=="fonts-extra" for r in catalog.values())
                (blobs/digest).write_bytes(data)
        installed.add(package);total+=meta["bytes"]
        print("Installed",package,meta["bytes"],"bytes")
else:
    raise SystemExit("Recovery retry budget exceeded")
