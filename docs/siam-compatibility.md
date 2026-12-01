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

## Side-by-side physical-phone candidate

The [SIAM phone candidate workflow](https://github.com/808builder/leaf-android/actions/runs/46561675039) builds the same upgraded compiler under application ID `app.leaf.editor.siamtest`, launcher label **Leaf SIAM Test**. It does not replace `app.leaf.editor` or share its internal storage. No uninstall is necessary. The candidate's extra instrumentation test imports a nested ZIP containing the exact unchanged SIAM class, a section, equation, lemma and BibTeX database, compiles without INTERNET permission, and requires a readable PDF and no unresolved citations/references. The class is in the test APK only and is not shipped with the app APK.

The candidate may be installed for development only after the workflow publishes `leaf-siam-verified` from a successful test run. Do not use the `leaf-siam-untested` artifact. The compressed candidate is approximately 160 MB; allow additional free phone storage for installation and project files. Package-size optimization is deferred until compatibility is established.

1. Preserve the original Leaf app and all original project files. Export any edited sources before testing.
2. Download and extract the verified candidate ZIP while signed into the private GitHub account. Open the APK with the Android package installer; keep Play Protect enabled.
3. Open **Leaf SIAM Test**, not Leaf. Its project library starts empty.
4. Import a copy of the original SIAM ZIP. Choose the actual main manuscript file if the archive has multiple root documents.
5. Compile without editing the manuscript. If compilation succeeds, verify bibliography, equations, figures and PDF page count. If it fails, capture the full log (especially the first fatal error and preceding lines).
6. Only after the SIAM result is understood, proceed to the second manuscript.

The candidate's separate ID is a temporary testing decision, not a permanent app rename or signing strategy. Future normal upgrades require a stable signing key.
