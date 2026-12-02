use strict;
use warnings;
use Sub::Identify qw(sub_name stash_name);
use Sub::Name qw(subname);
die "wrong Identify version" unless "$Sub::Identify::VERSION" eq "0.14";
die "wrong Name version" unless "$Sub::Name::VERSION" eq "0.26";
for my $module ("Sub/Identify.pm", "Sub/Name.pm") {
    die "wrong module path: $INC{$module}" unless $INC{$module} =~ m{/vendor/\Q$module\E$};
}
sub known { return $_[0] + 1 }
die "wrong name" unless sub_name(\&known) eq "known";
die "wrong stash" unless stash_name(\&known) eq "main";
my $code = subname("Leaf::Biber::increment", sub { $_[0] + 2 });
die "wrong renamed name" unless sub_name($code) eq "increment";
die "wrong renamed stash" unless stash_name($code) eq "Leaf::Biber";
die "wrong return value" unless $code->(40) == 42;
print "PASS: native Sub::Identify and Sub::Name XS\n";
