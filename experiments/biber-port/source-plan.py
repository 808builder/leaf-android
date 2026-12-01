#!/usr/bin/env python3
"""Convert a verified Biber fixture trace to a reproducible source-build plan.
Run on the same Ubuntu distribution with the traced package versions installed.
Do not copy any host binaries, and do not pretend this is a full Biber port.
"""
import collections,hashlib,json,pathlib,re,subprocess,sys
trace,out=map(pathlib.Path,sys.argv[1:3])
out.mkdir(parents=True,exist_ok=True)
inventory=json.loads((trace/"biber-port-inventory.json").read_text())
assert inventory["biber_version"]=="biber version: 2.17"
assert inventory["native_extension_count"]==len(inventory["native_extensions"])
versions={}
for line in (trace/"biber-host-packages.txt").read_text().splitlines():
    package,version=line.split("\t",1)
    if version:
        versions[package]=version
        versions.setdefault(package.split(":")[0],version)
def command(*args):
    return subprocess.check_output(args,text=True).strip()
def owner(path):
    p=pathlib.Path(path)
    assert p.is_absolute() and p.is_file(),("Missing traced file",path)
    # Debian's version-shortened Perl directories are symlinks. Query the
    # exact recorded path and canonical path, requiring a unique owner.
    owners=set()
    for candidate in sorted({str(p),str(p.resolve(strict=True))}):
        query=subprocess.run(["dpkg-query","-S",candidate],text=True,capture_output=True)
        if query.returncode==1:continue
        query.check_returncode()
        for line in query.stdout.splitlines():
            if line.endswith(": "+candidate):
                owners.add(line.rsplit(": ",1)[0])
    assert len(owners)==1,("Ambiguous or missing package ownership",path,str(p.resolve()),sorted(owners))
    return owners.pop()
package_cache={}
def package_info(package):
    if package in package_cache:return package_cache[package]
    fields=command("dpkg-query","-W","-f=${binary:Package}\t${Version}\t${source:Package}\t${source:Version}",package).split("\t")
    assert len(fields)==4 and all(fields),fields
    binary,version,source,source_version=fields
    recorded=versions.get(binary,versions.get(binary.split(":")[0]))
    # Earlier trace's glob omitted libperl5.34; enforce the version from
    # recorded perl-base, which shares the same Debian perl source build.
    if recorded is None and re.fullmatch(r"libperl[0-9.]+(?::[a-z0-9-]+)?",binary) and source=="perl":
        recorded=versions.get("perl-base")
        assert recorded,("No recorded Perl base version",binary)
    assert recorded==version,("Missing or changed host package version",binary,recorded,version)
    assert re.fullmatch(r"[a-z0-9][a-z0-9+.-]+",source)
    assert re.fullmatch(r"[a-zA-Z0-9.+:~_-]+",source_version)
    row={"binary":binary,"version":version,"source":source,"source_version":source_version}
    package_cache[package]=row
    return row
extensions={}
source_groups={}
def include_source(info,reason):
    name=info["source"];version=info["source_version"]
    group=source_groups.setdefault(name,{"version":version,"reasons":[]})
    assert group["version"]==version
    group["reasons"].append(reason)
for module,entry in sorted(inventory["native_extensions"].items()):
    package=package_info(owner(entry["host_path"]))
    extensions[module]={**package,"host_class":entry["host_class"],"host_path":entry["host_path"]}
    # Host core binaries are never reused. They are provided by the pinned
    # target Perl tree if its module/version checks pass. Download all observed
    # vendor distributions even when a newer target Perl might include one.
    if entry["host_class"]=="vendor":
        include_source(package,module)
biber=package_info(owner("/usr/bin/biber"))
include_source(biber,"Biber 2.17")
module_owners=collections.defaultdict(list)
unmapped=[]
for line in (trace/"biber-modules.tsv").read_text().splitlines():
    kind,module,path=line.split("\t",2)
    assert kind=="MODULE"
    if module=="LeafTrace.pm":continue
    # Some Perl virtual modules deliberately do not have a filesystem path.
    if not path.startswith("/"):
        unmapped.append({"module":module,"path":path,"reason":"Virtual or relative module"})
        continue
    module_owners[owner(path)].append(module)
pure_packages=[]
for package,names in sorted(module_owners.items()):
    info=package_info(package)
    pure_packages.append({**info,"observed_modules":sorted(names)})
plan={"schema":1,"biber":biber,"native_extensions":extensions,
      "native_vendor_sources":source_groups,"observed_module_packages":pure_packages,
      "unmapped_modules":unmapped,
      "limitations":["One fixture only; full Biber feature coverage still needs tests.",
      "Host core/vendor locations do not determine target Perl core availability.",
      "Additional build-time dependencies and C libraries must be ported.",
      "No host ELF shared object may be shipped."]}
assert {"Text::BibTeX","XML::LibXML","Unicode::LineBreak"}<=extensions.keys()
assert len(source_groups)>=12
(out/"biber-source-plan.json").write_text(json.dumps(plan,sort_keys=True,indent=2)+"\n")
# One exact source version per line. apt-get source verifies the authenticated
# source-index checksums, and the next step records the downloaded file hashes.
(out/"native-source-lock.tsv").write_text("".join(f"{name}\t{row['version']}\n" for name,row in sorted(source_groups.items())))
print("Observed native extensions:",len(extensions))
print("Source packages selected for download:",len(source_groups))
print("Observed module-owning packages:",len(pure_packages))
print("Virtual/relative modules:",len(unmapped))
