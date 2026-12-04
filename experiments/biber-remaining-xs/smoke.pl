use strict;
use warnings;
use utf8;
use DynaLoader ();
my $module=shift @ARGV // die "module required";
my $path=$module; $path =~ s{::}{/}g;
my ($leaf)=$path =~ m{([^/]+)$};
require "$path.pm";
die "target shared object not loaded" unless grep {m{/vendor/auto/\Q$path/$leaf.so\E$}} @DynaLoader::dl_shared_objects;
if ($module eq "Unicode::LineBreak") {
    require Unicode::GCString;
    my $s=Unicode::GCString->new("e\x{301}é");
    die "wrong grapheme count" unless $s->length==2;
    my $lb=Unicode::LineBreak->new(ColMax=>8);
    my @lines=$lb->break("alpha beta gamma");
    die "missing line break" unless @lines>1;
    die "lost text" unless join("",@lines)=~/alpha.*beta.*gamma/s;
 } elsif ($module eq "DateTime") {
    die "wrong DateTime version" unless "$DateTime::VERSION" eq "1.55";
    my $date=DateTime->new(year=>2024,month=>2,day=>28,time_zone=>"UTC");
    $date->add(days=>1);
    die "leap day calculation" unless $date->ymd eq "2024-02-29";
    $date->add(days=>1);
    die "month rollover" unless $date->ymd eq "2024-03-01";
} elsif ($module eq "Sort::Key") {
    my @keys=Sort::Key::keysort(sub { $_->[0] }, [3,"c"],[1,"a"],[2,"b"]);
    die "wrong sort" unless join("",map {$_->[1]} @keys) eq "abc";
} elsif ($module eq "List::MoreUtils::XS") {
    die "wrong unique" unless join(",",List::MoreUtils::XS::uniq(1,2,1,3)) eq "1,2,3";
} elsif ($module eq "Params::Validate::XS") {
    $ENV{PARAMS_VALIDATE_IMPLEMENTATION}="XS";
    require Params::Validate;
    my %result=Params::Validate::validate([a=>42],{a=>{type=>Params::Validate::SCALAR()}});
    die "validation result" unless $result{a}==42;
    die "invalid input accepted" if eval { Params::Validate::validate([],{a=>1});1 };
}
print "PASS: native $module XS\n";
