use strict;
use warnings;
use utf8;
use Text::CSV_XS;
die "wrong version" unless "$Text::CSV_XS::VERSION" eq "1.47";
die "wrong module path" unless $INC{'Text/CSV_XS.pm'} =~ m{/vendor/Text/CSV_XS\.pm$};
my $csv=Text::CSV_XS->new({binary=>1, auto_diag=>2, eol=>"\r\n"});
my @expected=("O'Brien", "a,\"b\"", "line\nbreak", "café", "");
$csv->combine(@expected) or die "combine failed";
my $encoded=$csv->string;
$csv->parse($encoded) or die "parse failed";
my @actual=$csv->fields;
die "field count mismatch" unless @actual==@expected;
for my $i (0..$#expected) {
    die "field $i mismatch" unless $actual[$i] eq $expected[$i];
}
my $buf="id,\"with,comma\"\r\n2,\"two\nlines\"\r\n";
open my $fh, '<', \$buf or die $!;
my $first=$csv->getline($fh);
my $second=$csv->getline($fh);
die "first row mismatch" unless $first->[0] eq "id" && $first->[1] eq "with,comma";
die "second row mismatch" unless $second->[0] eq "2" && $second->[1] eq "two\nlines";
die "extra row" if $csv->getline($fh);
print "PASS: native Text::CSV_XS 1.47\n";
