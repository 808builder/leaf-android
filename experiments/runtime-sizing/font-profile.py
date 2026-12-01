#!/usr/bin/env python3
"""Measure a candidate default font profile without deleting any runtime resources.

The existing WASM matrix reuses a worker, so only the UNION of resource requests
is a valid coverage signal. This is a sizing experiment, not a completeness proof.
Keep all non-font blobs, the entire scalable font families exercised by the
matrix, and all remaining font blobs in optional groups.
"""
import collections, hashlib, json, pathlib, sys, zipfile
packs, matrix, output = map(pathlib.Path, sys.argv[1:4])
index_bytes=(packs/"index.json").read_bytes()
expected="deadb5f1d54a088062a127a54753f22d9ed4a52112287fea972f3524cca2f424"
if hashlib.sha256(index_bytes).hexdigest()!=expected:
    raise SystemExit("Unexpected runtime catalog")
index=json.loads(index_bytes)
files=index["files"]
report=json.loads(matrix.read_text())
if len(report)!=12 or any(r["status"]!="pass" for r in report):
    raise SystemExit("Sizing requires the complete passing matrix")
used={name for r in report for name in r["resources"]}
if not used or not used<=files.keys():
    raise SystemExit("Matrix resource trace does not match the catalog")
def family(origin):
    # TeX Directory Structure: fonts/type1/<supplier>/<family>/<file>.
    parts=pathlib.PurePosixPath(origin).parts
    if "fonts" in parts:
        tail=parts[parts.index("fonts")+1:]
        if len(tail)>=4:
            return "/".join(tail[1:-1])
    return "other"
families=collections.defaultdict(set)
used_families=set()
for name,row in files.items():
    if row["pack"]=="fonts":
        key=family(row["origin"])
        families[key].add(row["sha256"])
        if name in used:
            used_families.add(key)
font_blobs=set().union(*families.values())
core_blobs={row["sha256"] for row in files.values() if row["pack"]=="runtime"}
default_fonts=set().union(*(families[k] for k in used_families))
exact_fonts={files[n]["sha256"] for n in used if files[n]["pack"]=="fonts"}
assert exact_fonts<=default_fonts<=font_blobs
sizes={}
for name in ("runtime","fonts"):
    with zipfile.ZipFile(packs/(name+".zip")) as z:
        for e in z.infolist():
            if e.filename.startswith("blobs/"):
                digest=e.filename[6:]
                assert digest not in sizes
                sizes[digest]=(e.file_size,e.compress_size)
assert set(sizes)==core_blobs|font_blobs
def stats(blobs):
    return {"blobs":len(blobs),"raw_bytes":sum(sizes[b][0] for b in blobs),
            "compressed_payload_bytes":sum(sizes[b][1] for b in blobs)}
groups={key:dict(stats(value),exercised=key in used_families) for key,value in families.items()}
summary={
 "catalog_sha256":expected,
 "method":"Union of resource traces; entire exercised font families retained; ZIP payload sizes exclude headers and indexes.",
 "matrix_documents":len(report),"observed_aliases":len(used),
 "non_font_runtime":stats(core_blobs),"full_fonts":stats(font_blobs),
 "exact_observed_fonts":stats(exact_fonts),
 "candidate_default_fonts":stats(default_fonts),
 "optional_font_blobs":stats(font_blobs-default_fonts),
 "candidate_default_runtime":stats(core_blobs|default_fonts),
 "families":dict(sorted(groups.items(),key=lambda item:-item[1]["compressed_payload_bytes"])),
 "default_font_digests":sorted(default_fonts),
 "optional_font_digests":sorted(font_blobs-default_fonts)
}
output.mkdir(parents=True,exist_ok=True)
(output/"font-profile.json").write_text(json.dumps(summary,indent=2))
for label in ("non_font_runtime","full_fonts","exact_observed_fonts","candidate_default_fonts","optional_font_blobs","candidate_default_runtime"):
    print(f'{label}: {summary[label]["compressed_payload_bytes"]/1000000:.2f} MB compressed payload; {summary[label]["blobs"]} blobs')
for key,value in summary["families"].items():
    print(f'{key}: {value["compressed_payload_bytes"]/1000000:.2f} MB; exercised={value["exercised"]}')
