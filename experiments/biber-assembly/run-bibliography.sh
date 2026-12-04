#!/usr/bin/env bash
set -euo pipefail
base=/tmp/leaf-assembly
test -f "$base/fixture/fixture-ready" || { echo "Reference fixture preparation did not pass"; exit 1; }
(cd "$base/fixture" && sha256sum -c input.sha256)
# A fresh device directory contains only inputs, never the host's BBL.
adb shell 'mkdir -p /data/local/tmp/leaf-assembly/bib-test && test ! -e /data/local/tmp/leaf-assembly/bib-test/paper.bbl'
for file in paper.bcf refs.bib paper.tex; do
  adb push "$base/fixture/$file" "/data/local/tmp/leaf-assembly/bib-test/$file"
done
adb shell 'root=/data/local/tmp/leaf-assembly; cd "$root/bib-test" && export HOME="$root" LD_LIBRARY_PATH="$root/lib/perl5/5.36.3/x86_64-android/CORE" PERL5LIB="$root/payload/vendor:$root/lib/perl5/5.36.3/x86_64-android:$root/lib/perl5/5.36.3" && "$root/bin/perl" "$root/payload/bin/biber" paper' > "$base/results/android-biber.txt" 2>&1 || { cat "$base/results/android-biber.txt"; exit 1; }
cat "$base/results/android-biber.txt"
adb pull /data/local/tmp/leaf-assembly/bib-test/paper.bbl "$base/results/android.bbl"
adb pull /data/local/tmp/leaf-assembly/bib-test/paper.blg "$base/results/android.blg"
mkdir -p "$base/returned-inputs"
for file in paper.bcf refs.bib paper.tex; do
  adb pull "/data/local/tmp/leaf-assembly/bib-test/$file" "$base/returned-inputs/$file"
done
(cd "$base/returned-inputs" && sha256sum -c "$base/fixture/input.sha256")
python3 experiments/biber-assembly/compare-bibliography.py "$base/results/reference.bbl" "$base/results/android.bbl" | tee "$base/results/bibliography-comparison.txt"
