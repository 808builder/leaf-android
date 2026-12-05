#!/usr/bin/env bash
set -euo pipefail
root="$(realpath -m "$1")"
mkdir -p "$root"/{bin,cache,project,results}
cd "$root"
curl --fail --location --retry 3 --retry-all-errors --max-time 180 https://github.com/tectonic-typesetting/tectonic/releases/download/tectonic%400.16.9/tectonic-0.16.9-x86_64-unknown-linux-musl.tar.gz -o tectonic.tar.gz
echo '60b13a0826ae7ad9ce34b4a2df06bff2cfcfa6dda8a915477c0cbb84e1a4a902  tectonic.tar.gz' | sha256sum -c
tar -xzf tectonic.tar.gz -C bin
cp "$GITHUB_WORKSPACE"/experiments/biber-assembly/fixture/{paper.tex,refs.bib} project/
export TECTONIC_CACHE_DIR="$root/cache"
export TECTONIC_UNTRUSTED_MODE=1
cd project
sha256sum paper.tex refs.bib > "$root/results/source.sha256"
timeout 300 "$root/bin/tectonic" -X compile --pass tex --untrusted --bundle https://relay.fullyjustified.net/default_bundle_v33.tar --keep-logs --keep-intermediates paper.tex 2>&1 | tee "$root/results/first-pass.txt"
test -s paper.bcf
# Seed all bibliography and PDF resources, not just the first TeX pass.
# Use matching host Biber and the normal driver for a fresh full compile.
# Transport ONLY bundle cache files, never the generated BCF/BBL/PDF.
cd "$root"
mkdir full-project
cp project/{paper.tex,refs.bib} full-project/
docker run --rm -v "$root:/work" ubuntu:22.04 bash -ec '
  export DEBIAN_FRONTEND=noninteractive LC_ALL=C.UTF-8 TECTONIC_CACHE_DIR=/work/cache TECTONIC_UNTRUSTED_MODE=1
  apt-get update -qq
  apt-get install -y --no-install-recommends biber ca-certificates fontconfig fonts-lmodern
  biber --version | grep -Fx "biber version: 2.17"
  cd /work/full-project
  /work/bin/tectonic -X compile --untrusted --bundle https://relay.fullyjustified.net/default_bundle_v33.tar --keep-logs --keep-intermediates paper.tex
  test -s paper.pdf
  test -s paper.bbl
' 2>&1 | tee "$root/results/full-pass.txt"
sudo chown -R "$(id -u):$(id -g)" "$root"
cd "$root/project"
# The bundle identity is the one already observed in the successful regression.
expected=6ffe055852f8faf66c0acbe1a7fb27f87b869a90bad1204f3bf4d9683f597c7c
test -d "$root/cache/bundles/data/$expected"
grep -Fx "$expected" "$root/cache/bundles/hashes/"*
sha256sum -c "$root/results/source.sha256"
cd "$root"
mkdir stage
mkdir stage/cache
cp -a cache/bundles stage/cache/
(cd stage && find cache -type f -print0 | sort -z | xargs -0 sha256sum > "$root/results/cache.sha256")
(cd stage && sha256sum -c "$root/results/cache.sha256")
(cd stage && zip -qr "$root/pipeline-cache.zip" cache)
