#!/usr/bin/env python3
"""Inventory real Biber XS dependencies from a host trace; no host binaries copied."""
import json,pathlib,re,sys
root=pathlib.Path(sys.argv[1])
modules={}
for row in (root/"biber-modules.tsv").read_text().splitlines():
    kind,name,source=row.split("\t",2)
    assert kind=="MODULE"
    if name!="LeafTrace.pm":modules[name]=source
native={}
for row in (root/"biber-native.tsv").read_text().splitlines():
    kind,source=row.split("\t",1)
    assert kind=="NATIVE"
    parts=pathlib.PurePosixPath(source).parts
    assert "auto" in parts and source.endswith(".so")
    suffix=parts[parts.index("auto")+1:]
    name="::".join(suffix[:-1])
    assert name and suffix[-1]==suffix[-2]+".so",source
    # Debian package locations are useful provenance, not evidence that an
    # extension will be part of the core of a different version of Perl.
    vendor="perl5" in parts
    native[name]={"host_path":source,"host_class":"vendor" if vendor else "core"}
linkage=sorted(set(re.findall(r"^\s*(lib\S+)\s+=>",(root/"biber-native-linkage.txt").read_text(),re.M)))
assert {"Text::BibTeX","XML::LibXML","Unicode::LineBreak"}<=native.keys()
assert len(modules)>200 and len(native)>20
result={"schema":1,"biber_version":(root/"biber-version.txt").read_text().strip(),
        "observed_module_count":len(modules),"native_extension_count":len(native),
        "native_extensions":native,"host_linkage":linkage,
        "note":"Observed for a single fixture; not complete dependency closure. Rebuild target-native extensions; never copy host ELF objects."}
(root/"biber-port-inventory.json").write_text(json.dumps(result,indent=2,sort_keys=True)+"\n")
print(json.dumps(result,indent=2,sort_keys=True))
