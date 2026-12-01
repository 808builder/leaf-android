#!/usr/bin/env python3
"""Test installability of the new version from the actual produced archives."""
import hashlib,json,os,pathlib,subprocess,sys,zipfile
root,engine,probe,fmt,out=map(pathlib.Path,sys.argv[1:6])
out.mkdir(parents=True,exist_ok=True)
fixture=out/"probe.cjs"
source=probe.read_text()
anchor="const cases = ["
assert anchor in source
source=source.replace(anchor,anchor+r"""
 ['latin-modern','\\documentclass{article}\\usepackage[T1]{fontenc}\\usepackage{lmodern}\\begin{document}Latin Modern and $x^2$.\\end{document}'],""")
fixture.write_text(source)
index=root/"default/index.json"
env=dict(os.environ,LEAF_PACK_INDEX=str(index))
def run(path,case=None,code=0):
    setting=dict(env)
    if case:setting["LEAF_ONLY_CASE"]=case
    command=["node",str(fixture if case else probe),str(engine),"/tmp/unused",str(fmt),str(out/path)]
    result=subprocess.run(command,env=setting)
    assert (result.returncode==0)==(code==0),(path,result.returncode)
    return json.loads((out/path/"compatibility.json").read_text())
assert len(run("default"))==12
failed=run("missing-lm","latin-modern",1)
assert "lmodern.sty" in str(failed)
catalog=json.loads(index.read_text())
with zipfile.ZipFile(root/"lm.zip") as z:
    manifest=json.loads(z.read("manifest.json"))
    assert manifest["catalog_sha256"]==hashlib.sha256(index.read_bytes()).hexdigest()
    allowed={v["sha256"]:v["size"] for v in catalog["files"].values() if v["pack"]=="fonts-extra"}
    for digest,size in manifest["blobs"].items():
        data=z.read("blobs/"+digest)
        assert allowed[digest]==size==len(data) and hashlib.sha256(data).hexdigest()==digest
        (root/"default/blobs"/digest).write_bytes(data)
assert run("installed-lm","latin-modern")[0]["status"]=="pass"
assert len(run("regression"))==12
print("PASS: verified versioned default packs plus optional lm package")
