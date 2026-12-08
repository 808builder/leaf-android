#!/usr/bin/env bash
set -euo pipefail
root=/tmp/pipeline-cache
fixture=/tmp/academic-fixture
mkdir -p "$fixture"
cp -a experiments/editor-biber/academic/. "$fixture/"
cp experiments/biber-assembly/fixture/refs.bib "$fixture/"
python3 experiments/editor-biber/make-figure.py "$fixture/figures/sample.png"
# Keep a clean source fixture separate from the host compilation workspace.
cp -a "$fixture" "$root/academic-project"
docker run --rm -v "$root:/work" ubuntu:22.04 bash -ec '
 export DEBIAN_FRONTEND=noninteractive LC_ALL=C.UTF-8 TECTONIC_CACHE_DIR=/work/cache TECTONIC_UNTRUSTED_MODE=1
 apt-get update -qq
 apt-get install -y --no-install-recommends biber ca-certificates fontconfig fonts-lmodern
 biber --version | grep -Fx "biber version: 2.17"
 cd /work/academic-project
 /work/bin/tectonic -X compile --untrusted --bundle https://relay.fullyjustified.net/default_bundle_v33.tar --keep-logs --keep-intermediates paper.tex
 test -s paper.pdf
 test -s paper.bbl
 ! grep -Ei "Citation.*undefined|There were undefined references|Empty bibliography|Please \(re\)run Biber" paper.log
' 2>&1 | tee "$root/results/academic-seed.txt"
sudo chown -R "$(id -u):$(id -g)" "$root"
expected=6ffe055852f8faf66c0acbe1a7fb27f87b869a90bad1204f3bf4d9683f597c7c
test -d "$root/cache/bundles/data/$expected"
grep -Fx "$expected" "$root/cache/bundles/hashes/"*
# The actual editor instrumentation test is the offline compilation gate.
# Copy only bundle resources, not generated TeX output or host formats.
cp -a "$root/cache/bundles/." "$root/stage/cache/bundles/"
(cd "$root/stage" && find cache -type f -print0 | sort -z | xargs -0 sha256sum > "$root/results/cache.sha256")
(cd "$root/stage" && sha256sum -c "$root/results/cache.sha256")
du -sh "$root/stage/cache"
