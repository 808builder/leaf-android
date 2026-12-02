# Native Biber XS gate

Retained Perl run 46816015421 passed core XS tests on Android x86_64 and produced artifact 15573935926. ARM64 Tectonic run 46816015389 produced artifact 15574780618; real ARM64 execution is not yet verified. Reuse the verified Perl archive and exact Debian source archives from run 46787186538. Begin with Clone, a traced vendor XS dependency with no external C library requirement. Host xsubpp generates C; the NDK API 28 compiler links only against the target Perl headers and libperl. Verify module path/version, deep copy, aliasing and cycles on Android before calling it successful. No application or release changes. Next: additional simple XS modules, then external-library-backed Text::BibTeX, XML::LibXML, Unicode::LineBreak, complete Biber module/data closure, Android Biber bibliography test, ARM64 and APK sandbox verification. This experiment is not a full Biber implementation. Retained artifacts can expire; establish durable checksummed input storage before relying on them for releases. Public distribution requires dependency license review.

## Clone verified; next parallel dependency gate

Run 46928471446 passed every step, including functional Clone 0.45 cycle and alias tests on Android. Verified artifact 15631864212. The new subroutine dependency gate uses the retained exact source distributions for Sub::Identify 0.14 and Sub::Name 0.26, using the same target-only linkage and one emulator for both. Tests cover actual native subroutine introspection, renaming and invocation. No app changes; not full Biber. Both modules must pass before the gate is considered verified.

## Vendor batch and baseline closure audit

At the next check the Sub commit 2f94733b88d0177eeaee4f668ba0bfecc6dad65e was on main but no associated Actions run was returned. Extend that same workflow with an independent Text::CSV_XS 1.47 job, preserving the Sub gate and allowing either job to fail independently. Before building CSV, inventory target Perl's module and shared-object paths against the retained 301-module/35-extension Biber trace. The resulting JSON distinguishes baseline files present from missing; presence is not runtime compatibility. CSV tests quoted fields, Unicode, line breaks, and multiple CRLF records. Neither the Sub modules nor CSV is verified until the actual Android tests succeed. Full Biber and production integration remain unverified.

## Audit fix

Run 46949739741 and the Sub job in 46950572284 succeeded. CSV job stopped in inventory because a Perl %INC key was absolute, before CSV compilation. Normalize only recognized Jammy Perl paths to relative keys; explicitly record other absolute or traversal keys as unmapped, rather than trying to resolve host paths on Android. No unverified module is counted as present. Retry CSV.

## Additional vendor XS matrix

Run 46972366393 reached actual Biber startup; separately verified four vendor modules loaded together. Core wrapper mismatch fix is under test in run 46978284690. Add independent jobs for XString 0.005, Variable::Magic 0.62, Params::Util 1.102 and autovivification 0.18 using the retained Debian sources, pinned target Perl and NDK. Recipes are candidates, not yet verified; some distributions may require extra generated headers, helper C files or build-time configuration. Each job must load the expected Android-native shared object and match its wrapper version; Variable::Magic, Params::Util and autovivification also exercise functional behavior. XString is a load/version gate only. Preserve individual artifacts and diagnostics, with fail-fast disabled. No application changes.
