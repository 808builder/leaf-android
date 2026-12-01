#!/usr/bin/env bash
set -euo pipefail
archive=$(mktemp)
trap 'rm -f "$archive"' EXIT
curl --fail --location --retry 3 'https://github.com/ttomohisa/wasm-zoo/releases/download/ghostscript-v0.7.2/ghostscript-browser-full-10.08.0-zoo-0.7.2.zip' -o "$archive"
echo "e1176d429e88acc4dbf7cf2209e18c6b8c062ba9362b50bb7fdc695ab72d5fa3  $archive" | sha256sum -c -
python3 - "$archive" <<'PY'
import sys,zipfile,pathlib
root=pathlib.Path("app/src/main/assets/compiler")
notices=root/"notices"/"Ghostscript"
notices.mkdir(parents=True,exist_ok=True)
with zipfile.ZipFile(sys.argv[1]) as z:
    for entry in z.infolist():
        p=pathlib.PurePosixPath(entry.filename)
        if entry.is_dir(): continue
        if p.name in ("gs-core.js","gs-core.wasm"):
            (root/p.name).write_bytes(z.read(entry))
        elif p.name in ("LICENSE-Ghostscript.txt","BUILDINFO.txt","provenance.json","sbom.cdx.json","manifest.json") or "THIRD-PARTY-LICENSES" in p.parts:
            (notices/p.name).write_bytes(z.read(entry))
for name in ("gs-core.js","gs-core.wasm"):
    if not (root/name).is_file(): raise SystemExit("Missing "+name)
if not (notices/"LICENSE-Ghostscript.txt").is_file(): raise SystemExit("Missing Ghostscript license")
PY
