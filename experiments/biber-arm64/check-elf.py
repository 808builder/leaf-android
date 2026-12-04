"""No x86_64 or host ELF may be included in the ARM64 vendor artifacts."""
import pathlib,sys
root=pathlib.Path(sys.argv[1])
count=0
for file in sorted(root.rglob("*")):
    if not file.is_file():
        continue
    data=file.read_bytes()
    if file.suffix==".so":
        assert data[:4]==b"\x7fELF" and data[4:6]==b"\x02\x01",file
        assert int.from_bytes(data[18:20],"little")==183,file
        count+=1
        print("AArch64:",file.relative_to(root))
    else:
        assert data[:4]!=b"\x7fELF",file
assert count>0,"No native extensions"
print("PASS: ARM64 architecture checks (build only; no execution)")
