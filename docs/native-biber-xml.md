# Native XML dependency feasibility

Independent gate for libxml2, a C dependency of Biber's XML::LibXML. Reuse the same pinned vcpkg revision and NDK r27c as native Tectonic; build a static x86_64 Android API 28 prefix with upstream defaults and retain its archive and checksum before booting an emulator. The C test parses a synthetic bibliography control file, exercises namespace-aware XPath, Unicode and entity decoding with network parsing disabled. This is not an actual Biber .bcf fixture, not XML::LibXML itself, and does not prove schema validation or full Biber compatibility. Next gate links the pinned XML::LibXML XS distribution against this target prefix, if the smoke test passes. The port metadata could not be independently fetched during preparation, so this is a candidate build recipe pending CI verification. No production app changes.

## Correct target triplet

Run 46950406165 built libxml2 but the CMake package reported 32-bit and rejected the x86_64 probe. The custom triplet omitted the pinned upstream x64-android triplet's explicit Android ABI and make host settings. Use upstream's exact triplet at the pinned revision, inspect static archive ELF machine before linking and reject non-x86_64 members. This is a candidate fix; no Android XML execution yet.
