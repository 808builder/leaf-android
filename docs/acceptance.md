# Leaf acceptance tests

The debug APK is for development only. Do not publish it or use confidential manuscripts until the compiler runtime, archive handling, dependency provenance and licenses have been reviewed.

## Release gates

1. CI builds an APK with its local pdfTeX engine and bundled package resources.
2. Android instrumentation tests demonstrate import, compile, edit, recompile, rendered page change, failure recovery and unsafe ZIP rejection.
3. A real ARM64 phone passes the same workflow with airplane mode enabled.
4. A realistic multi-file article with mathematics, bibliography and a graphic compiles with resolved citations and references.
5. File switching, keyboard shortcuts, page navigation and export are tested on a small screen.
6. ZIP exported from Leaf opens correctly in Overleaf.
7. Benchmark against an existing Android LaTeX editor using the same project: taps, elapsed time, errors, reading position and editing position.

## Revision demo

Zip the contents of examples/revision-demo (main.tex at archive root). Import the ZIP in Leaf, compile, edit sections/model.tex, compile again, and confirm the equation changes. Confirm references and bibliography resolve. Add an invalid command and confirm the last valid PDF survives. Export the revised source.

## Known limitations

Initial engine is pdfTeX only, with a subset of TeX Live 2019 runtime packages. No external shell commands, Biber, or guaranteed compatibility with modern class files. Package assets are flattened by basename, so collisions require investigation. This is an offline experimental architecture, not a comprehensive TeX distribution. CI success is not a substitute for physical-device testing.

Before external distribution: review upstream AGPL requirements and all bundled TeX Live package/font licensing, supply corresponding source and license notices as required, and review Android application security and accessibility.

## Latest alpha acceptance additions

- Download only the `leaf-alpha-verified` artifact from a successful current CI run. The separate `leaf-debug-untested` artifact is deliberately not a verification claim.
- Check that figures and bibliography references actually compile; a generated PDF alone is not sufficient evidence of resolved references.
- Export a revised project and reimport it. Verify exact source bytes, Unicode text, and figure bytes, and confirm the ZIP opens in Overleaf.
- Reject non-UTF-8 source from the editor rather than silently replacing characters. Files exceeding the 4 MB per-source editing limit must remain intact.
- Confirm a failed compilation does not replace the prior readable PDF and that source edits are visibly marked as newer than the preview.
- Confirm revision recovery does not leak history into exported ZIPs.
- On a phone, record cold and warm compilation times, peak memory if available, page scrolling/zoom behavior, keyboard behavior and restart recovery. Test with a non-confidential manuscript.

The verified artifact is an emulator-tested debug APK, not a signed production release. The release gate does not imply physical-device compatibility, complete TeX package support, security certification or license compliance.
