#!/usr/bin/env python3
"""Inventory actual shipped runtime bytes without changing the runtime."""
import collections, hashlib, json, pathlib, re, sys, zlib
root = pathlib.Path(sys.argv[1])
target = pathlib.Path(sys.argv[2])
index = json.loads((root.parent / "texlive-index.json").read_text())
groups = collections.defaultdict(lambda: dict(files=0, raw_bytes=0, deflate_bytes=0))
hashes = collections.defaultdict(list)
files = {}
for p in sorted(root.iterdir()):
    if not p.is_file():
        continue
    data = p.read_bytes()
    origin = index.get(p.name, "generated/" + p.name)
    match = re.search(r"/(?:texmf-dist|texmf)/([^/]+)(?:/([^/]+))?", origin)
    group = "/".join(x for x in match.groups() if x) if match else "generated/other"
    stats = groups[group]
    stats["files"] += 1
    stats["raw_bytes"] += len(data)
    # Estimate ZIP deflate payload, excluding archive headers/alignment.
    compressed = zlib.compress(data, 6)
    stats["deflate_bytes"] += len(compressed) - 6
    digest = hashlib.sha256(data).hexdigest()
    hashes[digest].append(p.name)
    files[p.name] = dict(origin=origin, bytes=len(data), sha256=digest, group=group)
map_missing = []
for line in (root / "pdftex.map").read_text(encoding="latin1").splitlines():
    for resource in re.findall(r"<+\[?([^\s<>\[\]]+\.(?:pfb|pfa|enc|ttf|otf))", line):
        if not (root / resource).is_file():
            map_missing.append({"font":line.split()[0],"resource":resource})
report = dict(groups=dict(sorted(groups.items(),key=lambda x:-x[1]["deflate_bytes"])),
              files=files, duplicate_contents=[v for v in hashes.values() if len(v)>1],
              missing_mapped_resources=map_missing)
target.mkdir(parents=True,exist_ok=True)
(target / "runtime-inventory.json").write_text(json.dumps(report,indent=2))
for name, stats in report["groups"].items():
    print(f'{name:28} {stats["files"]:6} files {stats["raw_bytes"]/1048576:8.2f} MiB raw {stats["deflate_bytes"]/1048576:8.2f} MiB compressed')
print(f'Missing mapped font resources: {len(map_missing)}')
print(f'Duplicate content groups: {len(report["duplicate_contents"])}')
