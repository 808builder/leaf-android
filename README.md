# Leaf

A phone-first Android LaTeX workspace. Import an existing Overleaf ZIP, edit source, compile, preview and repeat. No account or compilation server required by the offline alpha.

## Development status

- The [baseline offline build](https://github.com/808builder/leaf-android/actions/runs/46554071996) passed Android emulator integration tests: multi-file ZIP extraction, real PDF generation, source changes reflected in rendered output, preservation of the previous PDF after failure, and rejection of unsafe archive paths.
- Newer development builds add a project library, manual root selection, PDF export, wrapped project support, syntax coloring, timed autosave, search, outline, and persistent PDF reading positions. These changes require their own CI and phone verification.
- This is not a public release. Do not use confidential source documents until security and dependency review are complete.

## Try the baseline alpha on a phone

1. Sign in to GitHub and download the leaf-debug artifact from the baseline run above. Extract the APK.
2. On a test Android device, install the debug APK only if you accept the risks of installing an experimental app.
3. Open Leaf; import a ZIP containing main.tex and its supporting files, or compile the included example.
4. Edit a sentence or equation, compile again, inspect the PDF, and export the updated source project.
5. Repeat in airplane mode. Report errors with the compilation log and a non-confidential reproducer.

For a realistic fixture, see [examples/revision-demo](examples/revision-demo) and [acceptance checks](docs/acceptance.md). Do not assume that an APK build proves every feature works.

## Build

GitHub Actions bundles the pinned SwiftLaTeX pdfTeX WebAssembly release and a subset of TeX Live runtime files in CI. The native Android app uses a restricted WebView for compilation and Android PdfRenderer for display. The app has no Internet permission in the offline configuration.

Known limitations: pdfTeX only, limited older package set, unresolved package-name collisions, no Biber or shell escape, and no guarantee of compatibility with current Overleaf templates. Physical-device tests, accessibility, performance, licensing compliance, and dependency/security review are release gates.

Upstream: [SwiftLaTeX](https://github.com/SwiftLaTeX/SwiftLaTeX) and [Texlive-Ondemand](https://github.com/SwiftLaTeX/Texlive-Ondemand). The upstream repository identifies its license as AGPL-3.0; bundled packages and fonts have their own terms. Review corresponding-source obligations and notices before distributing outside development.
