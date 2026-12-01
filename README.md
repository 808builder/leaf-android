# Leaf

A phone-first Android LaTeX workspace. Import an existing Overleaf ZIP, edit source, compile, preview and repeat. No account or compilation server required by the offline alpha.

## Verified alpha (0.2)

The [verified Android build](https://github.com/808builder/leaf-android/actions/runs/46557562121) completed 13 instrumentation tests successfully on an Android 15 emulator. It includes offline PDF compilation, multi-file projects, editor autosave and restoration, revision checkpoints, PDF navigation, project-wide search, figure import and byte-preserving export.

[Download leaf-alpha-verified (37.5 MB ZIP)](https://github.com/808builder/leaf-android/actions/runs/46557562121/artifacts/15444163255) (private GitHub login required). Extract the debug APK before installing. The verified source commit is `8245b1ebd159f4a257fe201f9c33aa2ac9aa85df`.

Physical phone testing remains outstanding. This is not a public or production release. Test only with non-confidential example projects until security and dependency review are complete.

## First phone test

Follow the [phone acceptance checklist](docs/phone-test.md). Start with the included example and then the [revision demo](examples/revision-demo). The objective is to verify the real import/edit/compile/preview/export loop on a phone in airplane mode, not to test every TeX package.

## Build

GitHub Actions bundles the pinned SwiftLaTeX pdfTeX WebAssembly release and a subset of TeX Live runtime files in CI. The native Android app uses a restricted WebView for compilation and Android PdfRenderer for display. The app has no Internet permission in the offline configuration.

Known limitations: pdfTeX only, limited older package set, unresolved package-name collisions, no Biber or shell escape, and no guarantee of compatibility with current Overleaf templates. Physical-device tests, accessibility, performance, licensing compliance, and dependency/security review are release gates.

Upstream: [SwiftLaTeX](https://github.com/SwiftLaTeX/SwiftLaTeX) and [Texlive-Ondemand](https://github.com/SwiftLaTeX/Texlive-Ondemand). The upstream repository identifies its license as AGPL-3.0; bundled packages and fonts have their own terms. Review corresponding-source obligations and notices before distributing outside development.
