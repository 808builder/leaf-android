#!/usr/bin/env bash
set -euo pipefail
base="$(realpath "$1")"
mkdir -p "$base/fixture" "$base/results"
cp experiments/biber-assembly/fixture/{paper.tex,refs.bib} "$base/fixture/"
# Do not copy any host ELF or TeX format into the Android runtime.
# Use matching Ubuntu 22.04 TeX Live and Biber as an independent reference.
docker run --rm -v "$base/fixture:/fixture" ubuntu:22.04 bash -ec '
  export DEBIAN_FRONTEND=noninteractive LC_ALL=C.UTF-8
  apt-get update -qq
  apt-get install -y --no-install-recommends biber texlive-latex-base texlive-latex-recommended texlive-bibtex-extra
  cd /fixture
  biber --version | tee host-version.txt
  grep -Fx "biber version: 2.17" host-version.txt
  dpkg-query -W biber texlive-bibtex-extra > host-package-versions.txt
  sha256sum paper.tex refs.bib > source.sha256
  pdflatex -interaction=nonstopmode -halt-on-error paper.tex > host-latex.txt
  test -s paper.bcf
  biber paper > host-biber.txt
  test -s paper.bbl
  sha256sum -c source.sha256
  mv paper.bbl reference.bbl
  sha256sum paper.bcf refs.bib paper.tex > input.sha256
  touch fixture-ready
' 2>&1 | tee "$base/results/reference-build.txt"
sudo chown -R "$(id -u):$(id -g)" "$base/fixture"
cp "$base/fixture/"{reference.bbl,host-version.txt,host-package-versions.txt,host-biber.txt,input.sha256} "$base/results/"
