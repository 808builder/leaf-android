#!/usr/bin/env bash
set -euo pipefail
for module in Clone DateTime Encode List::MoreUtils::XS List::Util Scalar::Util Params::Util Params::Validate::XS Sort::Key Sub::Identify Sub::Name Text::BibTeX Text::CSV_XS Unicode::LineBreak Variable::Magic XML::LibXML XString autovivification; do
  slug=$(printf "%s" "$module" | sed "s/::/-/g")
  output="/tmp/leaf-assembly/results/module-$slug.txt"
  # Separate interpreter per module. Expected missing modules are recorded,
  # not silently counted as passes.
  if adb shell 'cd /data/local/tmp/leaf-assembly && export HOME=$PWD LD_LIBRARY_PATH=$PWD/lib/perl5/5.36.3/x86_64-android/CORE PERL5LIB=$PWD/payload/vendor:$PWD/lib/perl5/5.36.3/x86_64-android:$PWD/lib/perl5/5.36.3 && bin/perl probe.pl '"$module" > "$output" 2>&1; then
    echo "LOADED $module"
  else
    echo "FAILED $module"
  fi
  cat "$output"
done
for module in Clone DateTime Encode List-MoreUtils-XS List-Util Scalar-Util Params-Util Params-Validate-XS Sort-Key Sub-Identify Sub-Name Text-BibTeX Text-CSV_XS Unicode-LineBreak Variable-Magic XML-LibXML XString autovivification; do
  grep -F '"loaded":true' "/tmp/leaf-assembly/results/module-$module.txt"
done
grep -F '"loaded":true' /tmp/leaf-assembly/results/module-List-Util.txt
grep -F '"loaded":true' /tmp/leaf-assembly/results/module-Scalar-Util.txt
adb shell 'cd /data/local/tmp/leaf-assembly && export HOME=$PWD LD_LIBRARY_PATH=$PWD/lib/perl5/5.36.3/x86_64-android/CORE PERL5LIB=$PWD/payload/vendor:$PWD/lib/perl5/5.36.3/x86_64-android:$PWD/lib/perl5/5.36.3 && bin/perl payload/bin/biber --version' > /tmp/leaf-assembly/results/biber-version.txt 2>&1 || { cat /tmp/leaf-assembly/results/biber-version.txt; exit 1; }
cat /tmp/leaf-assembly/results/biber-version.txt
grep -Fx 'biber version: 2.17' /tmp/leaf-assembly/results/biber-version.txt
