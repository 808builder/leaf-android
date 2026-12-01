# General-purpose Leaf runtime roadmap

The phone manuscript is a regression fixture, not the scope of the product.

1. Build and measure an inventory of actual compressed runtime assets. Audit every mapped font resource, and run a class/package compatibility matrix using the real pinned WASM compiler. Keep the current font-fixed Android candidate independent.
2. Replace flat guessed basename lookup with a versioned, format-aware resource index generated from the TeX Live tree and kpathsea precedence. Preserve original relative paths and detect collisions. Record missing requests separately from successful lookups and harmless probes. Support project-local overrides.
3. Deliver a small core runtime and separately installable immutable, version-matched packs (fonts, science, presentation, languages, extended packages). Pack manifests should contain resource paths, hashes, provenance, license notices and dependency metadata. Keep a full offline pack option and import packs from local files. No network access during compilation; optional installation should be explicit, authenticated and resumable. Use native TeX Live package metadata where feasible, not a hand-maintained list of every dependency.
4. Define a cache for EPS conversions by content hash, converter version and options. Keep original project files unchanged. Avoid preconverting unused graphics when possible; benchmark actual phone memory and time.
5. Broaden engine compatibility separately: pdfLaTeX/BibTeX first, then evaluate Biber, XeLaTeX/LuaLaTeX, PK font generation, external tools and shell escape limitations. Do not imply full TeX Live compatibility with a single WASM engine.

Size goals are not established until measured. APK ZIP compression is already present, so modular distribution and elimination of duplicates/unneeded resources may be more effective than recompressing the same APK. All packs require reproducible builds and license/security review. The compatibility matrix is an initial baseline, not exhaustive certification.
