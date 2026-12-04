#!/usr/bin/env python3
"""Assemble diagnostic target runtime, without copying host ELF files."""
import hashlib,json,pathlib,shutil,sys
base=pathlib.Path(sys.argv[1])
abi=sys.argv[2] if len(sys.argv)>2 else "x86_64"
arch,machine={"x86_64":("x86_64-android",62),"arm64-v8a":("aarch64-android",183)}[abi]
assert (base/"runtime/leaf-perl/lib/perl5/5.36.3"/arch/"CORE/libperl.so").is_file()
def target_elf(data):
    return data[:4]==b"\x7fELF" and data[4:6]==b"\x02\x01" and int.from_bytes(data[18:20],"little")==machine
assert target_elf((base/"runtime/leaf-perl/lib/perl5/5.36.3"/arch/"CORE/libperl.so").read_bytes())

payload=base/"payload"
vendor=payload/"vendor"
assert (payload/"bin/biber").is_file()
manifest=json.loads((base/"portable/results/payload-manifest.json").read_text())
for key,meta in manifest["files"].items():
    path=payload/key
    assert path.is_file() and hashlib.sha256(path.read_bytes()).hexdigest()==meta["sha256"],key
# Keep core XS and their Perl wrappers from the same runtime. The host
# packages were Encode 3.16 and Scalar-List-Utils 1.61; target Perl ships
# its own versions. Remove the entire host wrapper families, not individual
# version checks. Retain licenses and record exactly which files were removed.
core=base/"runtime/leaf-perl/lib/perl5/5.36.3"
roots=[core/arch,core]
for required in ("Encode.pm","List/Util.pm","Scalar/Util.pm",
                 "auto/Encode/Encode.so","auto/List/Util/Util.so"):
    assert any((root/required).is_file() for root in roots),required
removed=[]
for key,meta in manifest["files"].items():
    if key.startswith("vendor/") and meta["package"].split(":")[0] in {"libencode-perl","libscalar-list-utils-perl"}:
        (payload/key).unlink()
        removed.append(key)
assert {"vendor/Encode.pm","vendor/List/Util.pm"}<=set(removed),removed
(base/"results/core-wrapper-exclusions.json").write_text(json.dumps(sorted(removed),indent=2)+"\n")
for tag,expected in {
    "clone":["Clone.pm","auto/Clone/Clone.so"],
    "sub":["Sub/Identify.pm","Sub/Name.pm","auto/Sub/Identify/Identify.so","auto/Sub/Name/Name.so"],
    "csv":["Text/CSV_XS.pm","auto/Text/CSV_XS/CSV_XS.so"],
}.items():
    root=base/tag/"vendor"
    for path in expected:
        src=root/path
        assert src.is_file(),str(src)
        if path.endswith(".so"):
            data=src.read_bytes()
            assert target_elf(data),path
        dest=vendor/path
        dest.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(src,dest)
    for path in root.rglob("*"):
        if path.is_file():
            assert str(path.relative_to(root)) in expected,("Unreviewed vendor file",str(path))
# Additional individually verified distributions may have support wrappers.
# Restrict overlays to their own namespace and expected single target ELF.
for tag,rel in {"params":"Params/Util","autovivification":"autovivification","xstring":"XString","variable-magic":"Variable/Magic"}.items():
    root=base/tag/"vendor"
    native="auto/"+rel+"/"+rel.split("/")[-1]+".so"
    assert (root/(rel+".pm")).is_file() and (root/native).is_file(),tag
    for src in sorted(root.rglob("*")):
        if not src.is_file():
            continue
        path=str(src.relative_to(root))
        assert path==native or path==rel+".pm" or (path.startswith(rel+"/") and path.endswith(".pm")),path
        if path==native:
            data=src.read_bytes()
            assert target_elf(data),path
        dest=vendor/path
        dest.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(src,dest)
# The XML binding artifact contains only the target shared object. Its
# exact 2.0134 wrappers come from the already hash-verified portable payload.
root=base/"xml/vendor"
relative="auto/XML/LibXML/LibXML.so"
assert sorted(str(p.relative_to(root)) for p in root.rglob("*") if p.is_file())==[relative]
assert (vendor/"XML/LibXML.pm").is_file()
data=(root/relative).read_bytes()
assert target_elf(data)
dest=vendor/relative
dest.parent.mkdir(parents=True,exist_ok=True)
shutil.copyfile(root/relative,dest)
# The latest three artifacts contain only target-native extensions; their
# matching wrappers are supplied by the hash-checked portable payload.
for tag, rel in {"unicode-linebreak":"Unicode/LineBreak","sort-key":"Sort/Key","params-validate-xs":"Params/Validate/XS","list-moreutils-xs":"List/MoreUtils/XS","datetime":"DateTime","text-bibtex":"Text/BibTeX"}.items():
    root=base/tag/"vendor"
    relative="auto/"+rel+"/"+rel.split("/")[-1]+".so"
    assert sorted(str(p.relative_to(root)) for p in root.rglob("*") if p.is_file())==[relative],tag
    assert (vendor/(rel+".pm")).is_file(),rel
    data=(root/relative).read_bytes()
    assert target_elf(data),tag
    dest=vendor/relative
    dest.parent.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(root/relative,dest)
# Biber 2.17's del_everykeys has a missing statement terminator in the
# retained source. Apply only this exact, reviewed source correction after
# validating the original portable manifest. Never modify user projects.
import difflib
section=vendor/"Biber/Section.pm"
original=section.read_text()
old="  $self->{everykey} = undef\n  $self->{everykey_lc} = undef;"
new="  $self->{everykey} = undef;\n  $self->{everykey_lc} = undef;"
assert original.count(old)==1,"Unexpected Biber::Section source; inspect before changing"
fixed=original.replace(old,new,1)
section.write_text(fixed)
(base/"results/biber-section.patch").write_text("".join(difflib.unified_diff(original.splitlines(True),fixed.splitlines(True),fromfile="Biber/Section.pm",tofile="Biber/Section.pm")))
print("Verified portable file hashes and overlaid fifteen target-native XS modules; corrected exact Biber statement terminator.")
