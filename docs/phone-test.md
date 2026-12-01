# First physical-device acceptance test

Build: [Leaf alpha, 13 emulator tests passed](https://github.com/808builder/leaf-android/actions/runs/46557562121/artifacts/15444163255), commit 8245b1e.

Use a non-confidential project. Android 8.0 (API 26) or newer is the declared minimum; CI verified Android 15 only. This is a debug APK, not a Play Store release.

## Install

Download the artifact while signed in to the private GitHub account. Extract the ZIP, transfer the APK to the phone if necessary, and open it with Android's package installer. Permit installation from that specific source only if you accept experimental APK installation; revoke that permission afterward. Keep Play Protect enabled.

## Core test

- [ ] Open Leaf and compile the included example.
- [ ] Edit the greeting, compile again and verify the actual PDF changes.
- [ ] Turn on airplane mode and repeat compilation.
- [ ] Import a ZIP from examples/revision-demo, with main.tex, sections/model.tex and refs.bib at their expected paths.
- [ ] Edit a mathematical expression in the section file; recompile; check that the equation, citation and bibliography display.
- [ ] Introduce an invalid LaTeX command; confirm failure is reported, the log is available, and the previous PDF remains readable.
- [ ] Fix the command and recompile.
- [ ] Scroll a multi-page PDF, pinch to zoom, jump to a page, return to the editor and back to PDF. Check position retention.
- [ ] Close and reopen the app. Verify source, cursor and PDF reading position.
- [ ] Export the source ZIP and PDF. Inspect the exported ZIP in Overleaf or a desktop editor.

## Record

Phone model:
Android version:
Cold compilation time:
Second compilation time:
Keyboard and scrolling observations:
Any error log (redact private filenames/content):
Pass/fail for the steps above:

Stop if the app appears to lose source content, produces a corrupt export, repeatedly crashes, or gives an Android security warning. Keep an independent source backup. Do not use an irreplaceable manuscript for this test.

Known gaps: limited older pdfTeX package set, no genuine SyncTeX, no Biber, no public distribution or security certification. Passing this checklist does not resolve those release gates.
