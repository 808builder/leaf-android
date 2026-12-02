#!/usr/bin/env python3
"""Compare Biber's observed host module closure with retained Android Perl.
Presence is not compatibility or evidence that a module loads successfully.
"""
import json, pathlib, sys
base=pathlib.Path(sys.argv[1])
plan=json.loads((base/"plan/biber-source-plan.json").read_text())
runtime=base/"runtime/leaf-perl/lib/perl5/5.36.3"
roots=[runtime/"x86_64-android",runtime]
assert (roots[0]/"Config.pm").is_file()
assert (roots[0]/"CORE/libperl.so").is_file()
def exists(relative):
    rel=pathlib.PurePosixPath(relative)
    assert not rel.is_absolute() and ".." not in rel.parts
    return any((root/rel).is_file() for root in roots)
def module_relative(name):
    rel=pathlib.PurePosixPath(name)
    if ".." in rel.parts:
        return None
    if not rel.is_absolute():
        return str(rel)
    for prefix in ("/usr/share/perl5", "/usr/lib/x86_64-linux-gnu/perl5/5.34",
                   "/usr/share/perl/5.34", "/usr/share/perl/5.34.0",
                   "/usr/lib/x86_64-linux-gnu/perl/5.34", "/usr/lib/x86_64-linux-gnu/perl/5.34.0"):
        if rel.is_relative_to(prefix):
            return str(rel.relative_to(prefix))
    return None
modules={}
for package in plan["observed_module_packages"]:
    for name in package["observed_modules"]:
        relative=module_relative(name)
        modules[name]={"present":exists(relative) if relative is not None else False,
                       "target_relative":relative,"host_package":package["binary"],
                       "host_source":package["source"]}
native={}
for name,meta in plan["native_extensions"].items():
    rel=name.replace("::","/")
    native[name]={"present":exists("auto/"+rel+"/"+rel.split("/")[-1]+".so"),
                  "host_source":meta["source"],"host_class":meta["host_class"]}
missing_modules=sorted(k for k,v in modules.items() if not v["present"])
missing_xs=sorted(k for k,v in native.items() if not v["present"])
assert len(modules)>200 and len(native)==35
report={"schema":1,"modules":modules,"native_extensions":native,
        "missing_modules":missing_modules,"missing_native_extensions":missing_xs,
        "unmapped_module_keys":sorted(k for k,v in modules.items() if v["target_relative"] is None),
        "note":"File presence only; baseline Perl 5.36.3, excludes separately built vendor modules. One Biber fixture only."}
results=base/"results"
results.mkdir(exist_ok=True)
(results/"target-closure.json").write_text(json.dumps(report,indent=2,sort_keys=True)+"\n")
print(f"Target baseline contains {len(modules)-len(missing_modules)}/{len(modules)} observed module paths and {len(native)-len(missing_xs)}/{len(native)} native extension paths")
print("Missing native extensions:",", ".join(missing_xs))
