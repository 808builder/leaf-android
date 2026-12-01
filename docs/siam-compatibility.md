# SIAM February 2025 compatibility

## Verified compiler regression

Commit e378cc565f648d9224d39890098e77febda7f929 passed the [isolated WASM compiler probe](https://github.com/808builder/leaf-android/actions/runs/46561185904).

The unchanged class identifies itself as siamart250211, 2025/02/11 v1.4.6. The test obtains a pinned publicly available copy for private testing, checks its Git blob hash, and does not bundle the class in the application. The fixture is a synthetic review-mode manuscript with a title, abstract, equation, lemma and cleveref references. Three pdfTeX passes succeeded, and the last log passed the unresolved-reference assertion.

The regenerated LaTeX format uses LaTeX2e 2021-11-15 patch 1 with the TeX Live 2021 package distribution. The reported missing ntheorem.sty was addressed with texlive-latex-extra; the exact class probe then exposed missing algorithm.sty, addressed with texlive-science. The build asserts the presence of these and other SIAM dependencies.

The [diagnostics artifact](https://github.com/808builder/leaf-android/actions/runs/46561185904/artifacts/15446062801) contains the synthetic test PDF, compiler logs and generated format.

## Android gate

The preceding kernel-upgrade [Android build](https://github.com/808builder/leaf-android/actions/runs/46560167759) passed 15 tests. It predates the science-package fix. The [science-package Android build](https://github.com/808builder/leaf-android/actions/runs/46561185930) must pass before recommending it for the next phone test.

The probe uses the same pinned WASM engine and package runtime, with a Node worker harness, rather than an Android WebView. It does not establish physical-device compatibility or compilation of the complete user's manuscript.

Before installing a replacement debug APK, export or otherwise back up source projects. Independently generated CI debug signing keys may differ. Never uninstall an existing build with unexported edits.

Next phone test: reimport an independent copy of the SIAM project, compile unchanged and inspect the full log and PDF. In particular, check cross-references, bibliography and included figures. EPS conversion and other shell commands remain unsupported. Do not start the second manuscript investigation until the first manuscript's remaining errors are understood.
