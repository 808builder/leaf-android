# Native XML dependency feasibility

Independent gate for libxml2, a C dependency of Biber's XML::LibXML. Reuse the same pinned vcpkg revision and NDK r27c as native Tectonic; build a static x86_64 Android API 28 prefix with upstream defaults and retain its archive and checksum before booting an emulator. The C test parses a synthetic bibliography control file, exercises namespace-aware XPath, Unicode and entity decoding with network parsing disabled. This is not an actual Biber .bcf fixture, not XML::LibXML itself, and does not prove schema validation or full Biber compatibility. Next gate links the pinned XML::LibXML XS distribution against this target prefix, if the smoke test passes. The port metadata could not be independently fetched during preparation, so this is a candidate build recipe pending CI verification. No production app changes.

## Correct target triplet

Run 46950406165 built libxml2 but the CMake package reported 32-bit and rejected the x86_64 probe. The custom triplet omitted the pinned upstream x64-android triplet's explicit Android ABI and make host settings. Use upstream's exact triplet at the pinned revision, inspect static archive ELF machine before linking and reject non-x86_64 members. This is a candidate fix; no Android XML execution yet.

## Perl binding gate

Run 46959398472 passed native libxml2 2.15.0 C smoke test. Run 46979505601 confirmed the core wrapper fix (Encode, List::Util, Scalar::Util) and six verified vendor modules load in the combined runtime. Actual Biber startup now stops at XML::LibXML. Reuse the exact checked XML prefix and Debian binding source to attempt a native XS link and namespace/Unicode XPath test. This older binding may be incompatible with libxml2 2.15.0; build errors are diagnostic and will not be hidden. XML::LibXML versions through 2.0210 have reported security issues (https://metacpan.org/release/SHLOMIF/XML-LibXML-2.0134/view/LibXML.pm); the retained distribution is for experimental controlled fixtures only. Before production, use a supported patched version, verify security fixes and run malicious-document isolation tests. XString passed in run 46978878139; Variable::Magic crashed during functional testing and remains unverified. No production changes.

## Callback type compatibility

Run 46989334209 reached real target C compilation, stopping on exactly three incompatible callback signatures in perl-libxml-mm.c: PmmRegistryDumpHashScanner, PmmRegistryHashDeallocator and PmmRegistryHashCopier use mutable xmlChar pointers where the pinned libxml2 2.15 headers require const xmlChar pointers. Adjust only these named signatures in the source and header, require all three to match, save a unified diff and retain compiler type errors. Suppress the unrelated compound-token split macro warning noise only. This is a controlled-fixture candidate patch, not a security update or a verified build. Any subsequent errors remain failures.

## Companion bootstrap linkage

Run 46993903021 applied all three callback changes and reached final linking. The only reported unresolved symbol was boot_XML__LibXML__Devel, referenced by boot_XML__LibXML. Locate exactly one XS translation unit declaring XML::LibXML::Devel in the retained distribution, generate its C with the same typemaps, check the generated bootstrap symbol and link it into LibXML.so alongside the main generated C. No stub or undefined-symbol relaxation. The candidate remains experimental until Android execution succeeds; no app changes.

## Android load verified, functional parsing not yet verified

Run 46999104537 passed native compilation and linking, transferred the real shared object to Android, and reached the final XPath assertion after loading the correct XML::LibXML wrapper and XS. The original compound assertion did not distinguish node count from text decoding. Split the checks: ASCII namespace/entity fixture, explicit UTF-8 byte input with an XML encoding declaration, and XML character references. Print actual XPath count, namespace and Unicode code points; compare exact expected text without lossy decoding or accepting mojibake. The old test failed and the new tests have not run yet. No production changes.

## Unicode configuration fix

Run 47016634005 passed ASCII XPath, namespace and entity checks. UTF-8 bytes were returned with the Perl UTF8 flag unset (C3 AD instead of U+00ED). The source's Perl Unicode conversion is guarded by HAVE_UTF8, normally supplied by Makefile.PL; the direct cross-build omitted it. Define HAVE_UTF8 and rerun the unchanged exact codepoint assertions. Source reference: https://sources.debian.org/src/libxml-libxml-perl/2.0207%2Bdfsg%2Breally%2B2.0134-1%2Bdeb12u1/perl-libxml-mm.c . No permissive decode workaround. Functional Unicode remains unverified until the test passes.

## Unicode verified

Run 47045055250 succeeded. The HAVE_UTF8 flag restored the correct UTF8 flag and codepoint U+00ED for both byte input and character references; ASCII, entity decoding and namespace XPath also passed. Retained verified artifact 15690293033. Link dependencies are target Perl and Android system libm/libdl/libc. This verifies the controlled XML fixture, not general security or production readiness. Next integrate into the Biber startup gate.
