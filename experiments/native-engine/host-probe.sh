#!/usr/bin/env bash
set -euo pipefail
export LC_ALL=C.UTF-8
root="$(realpath -m "$1")"
mkdir -p "$root"/{bin,project,cache,results}
cd "$root"
curl --fail --location --retry 3 --max-time 180 https://github.com/tectonic-typesetting/tectonic/releases/download/tectonic%400.16.9/tectonic-0.16.9-x86_64-unknown-linux-musl.tar.gz -o tectonic.tar.gz
echo '60b13a0826ae7ad9ce34b4a2df06bff2cfcfa6dda8a915477c0cbb84e1a4a902  tectonic.tar.gz' | sha256sum -c
tar -xzf tectonic.tar.gz -C bin
export PATH="$root/bin:$PATH"
export TECTONIC_CACHE_DIR="$root/cache"
bundle=https://relay.fullyjustified.net/default_bundle_v33.tar
biber --version | tee results/biber-version.txt
grep -Fx "biber version: 2.17" results/biber-version.txt
tectonic -X compile --help > results/tectonic-cli.txt
printf '%s\n' "$bundle" > results/bundle-url.txt
cd project
cat > base.tex <<'EOF'
\documentclass{article}
\usepackage{amsmath}
\begin{document}
A reference to Equation \ref{eq:one}.
\begin{equation}\label{eq:one}x^2=1\end{equation}
\end{document}
EOF
cat > paper.tex <<'EOF'
\documentclass{article}
\usepackage{lmodern}
\usepackage{epsf}
\usepackage{biblatex}
\addbibresource{refs.bib}
\begin{document}
A citation \cite{leafref}.
\printbibliography
\end{document}
EOF
cat > refs.bib <<'EOF'
@article{leafref,author={Author, Alice},title={Bibliography Regression},journal={Journal of Testing},year={2020}}
EOF
sha256sum base.tex paper.tex refs.bib > "$root/results/source-before.sha256"
cat > "$root/compile.sh" <<'EOF'
#!/bin/bash
set -euo pipefail
root="$1"
mode="$2"
export TECTONIC_CACHE_DIR="$root/cache"
export PATH="$root/bin:$PATH"
cd "$root/$3"
shift 3
for name in base paper; do
 timeout 300 tectonic -X compile --bundle https://relay.fullyjustified.net/default_bundle_v33.tar --keep-logs --keep-intermediates "$@" "$name.tex" 2>&1 | tee "$root/results/$name-$mode.txt"
 test -s "$name.pdf"
 pdftotext "$name.pdf" "$root/results/$name-$mode-text.txt"
done
test -s paper.bbl
grep -F 'Bibliography Regression' "$root/results/paper-$mode-text.txt"
grep -F 'Journal of Testing' "$root/results/paper-$mode-text.txt"
! grep -Eq 'Citation.*undefined|There were undefined references|Empty bibliography|Please \(re\)run Biber' paper.log
sha256sum -c "$root/results/source-before.sha256"
cp paper.bbl "$root/results/paper-$mode.bbl"
cp paper.log "$root/results/paper-$mode.log"
EOF
cd "$root"
# Observe actual Perl modules and native extensions used during the Biber run.
# The wrapper is a host-only diagnostic, never installed in Leaf or applied to
# arbitrary projects. It does not modify Biber or the LaTeX source.
mkdir -p "$root/trace"
cat > "$root/trace/LeafTrace.pm" <<'EOF'
package LeafTrace;
END {
    if ($0 =~ m{(?:^|/)biber$} && $ENV{LEAF_BIBER_TRACE}) {
        open my $out, '>>', $ENV{LEAF_BIBER_TRACE} or die $!;
        print $out "PERL\t$^V\n";
        for my $name (sort keys %INC) {
            my $path=$INC{$name};
            print $out "MODULE\t$name\t$path\n" if defined $path && !ref $path;
        }
        no warnings 'once';
        for my $path (@DynaLoader::dl_shared_objects) {
            print $out "NATIVE\t$path\n";
        }
        close $out;
    }
}
1;
EOF
LEAF_BIBER_TRACE="$root/results/biber-module-trace.tsv" PERL5OPT="-I$root/trace -MLeafTrace" bash compile.sh "$root" online project
test -s "$root/results/biber-module-trace.tsv"
grep -F 'MODULE' "$root/results/biber-module-trace.tsv" | sort -u > "$root/results/biber-modules.tsv"
grep -F 'NATIVE' "$root/results/biber-module-trace.tsv" | sort -u > "$root/results/biber-native.tsv"
test -s "$root/results/biber-native.tsv"
# Identify host ELF dependencies of the XS extensions; these must be rebuilt
# for Android/Bionic rather than copied from Linux.
while IFS=
find "$root/cache" -type f -printf '%s %P\n' | sort > results/cache-files.txt
du -sh "$root/cache" | tee results/cache-size.txt
# Assert the identity recorded by Tectonic on the successful first experiment.
# This is an observed bundle identifier, not an independently authenticated
# signature over the individual downloaded files.
expected=6ffe055852f8faf66c0acbe1a7fb27f87b869a90bad1204f3bf4d9683f597c7c
test -d "$root/cache/bundles/data/$expected"
test "$(find "$root/cache/bundles/data" -mindepth 1 -maxdepth 1 -type d | wc -l)" -eq 1
test "$(find "$root/cache/bundles/hashes" -type f | wc -l)" -eq 1
grep -Fx "$expected" "$root/cache/bundles/hashes/"*
printf '%s\n' "$expected" > results/bundle-identity.txt
mkdir offline-project
cp project/{base.tex,paper.tex,refs.bib} offline-project/
sudo unshare --net -- runuser -u "$(id -un)" -- bash "$root/compile.sh" "$root" offline offline-project --only-cached
# Transport only resource cache and the synthetic test input. Deliberately
# omit host-native engine format files: Android must generate its own format.
mkdir -p "$root/android-fixture/cache"
cp -a "$root/cache/bundles" "$root/android-fixture/cache/"
cp "$root/project/base.tex" "$root/android-fixture/"
(cd "$root/android-fixture" && find cache -type f -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS && sha256sum base.tex >> SHA256SUMS)
echo 'PASS: upstream bundle, real Biber bibliography, fresh compile with networking disabled'
\t' read -r kind path; do
  test -f "$path" || continue
  printf '\n=== %s ===\n' "$path"
  ldd "$path"
done < "$root/results/biber-native.tsv" > "$root/results/biber-native-linkage.txt"
dpkg-query -W -f='${binary:Package}\t${Version}\n' 'biber' 'perl*' 'lib*-perl' > "$root/results/biber-host-packages.txt"
find "$root/cache" -type f -printf '%s %P\n' | sort > results/cache-files.txt
du -sh "$root/cache" | tee results/cache-size.txt
# Assert the identity recorded by Tectonic on the successful first experiment.
# This is an observed bundle identifier, not an independently authenticated
# signature over the individual downloaded files.
expected=6ffe055852f8faf66c0acbe1a7fb27f87b869a90bad1204f3bf4d9683f597c7c
test -d "$root/cache/bundles/data/$expected"
test "$(find "$root/cache/bundles/data" -mindepth 1 -maxdepth 1 -type d | wc -l)" -eq 1
test "$(find "$root/cache/bundles/hashes" -type f | wc -l)" -eq 1
grep -Fx "$expected" "$root/cache/bundles/hashes/"*
printf '%s\n' "$expected" > results/bundle-identity.txt
mkdir offline-project
cp project/{base.tex,paper.tex,refs.bib} offline-project/
sudo unshare --net -- runuser -u "$(id -un)" -- bash "$root/compile.sh" "$root" offline offline-project --only-cached
# Transport only resource cache and the synthetic test input. Deliberately
# omit host-native engine format files: Android must generate its own format.
mkdir -p "$root/android-fixture/cache"
cp -a "$root/cache/bundles" "$root/android-fixture/cache/"
cp "$root/project/base.tex" "$root/android-fixture/"
(cd "$root/android-fixture" && find cache -type f -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS && sha256sum base.tex >> SHA256SUMS)
echo 'PASS: upstream bundle, real Biber bibliography, fresh compile with networking disabled'
