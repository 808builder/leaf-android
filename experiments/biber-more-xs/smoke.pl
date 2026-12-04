use strict;
use warnings;
use DynaLoader ();
my $module=shift @ARGV // die "module required";
my %versions=("XString"=>"0.005","Variable::Magic"=>"0.62","Params::Util"=>"1.102","autovivification"=>"0.18");
die "unexpected module" unless exists $versions{$module};
my $path=$module; $path =~ s{::}{/}g;
my ($leaf)=$path =~ m{([^/]+)$};
require "$path.pm";
{
    no strict 'refs';
    die "wrong version" unless "${$module.'::VERSION'}" eq $versions{$module};
}
die "wrong wrapper path" unless $INC{"$path.pm"} =~ m{/vendor/\Q$path.pm\E$};
die "native shared object not loaded" unless grep {m{/vendor/auto/\Q$path/$leaf.so\E$}} @DynaLoader::dl_shared_objects;
if ($module eq "Params::Util") {
    my $a=[1]; my $h={x=>2};
    die "array check" unless Params::Util::_ARRAY($a) == $a;
    die "hash check" unless Params::Util::_HASH($h) == $h;
    die "wrong type accepted" if defined Params::Util::_ARRAY($h);
} elsif ($module eq "Variable::Magic") {
    $|=1;
    print "magic: loaded\n";
    my $calls=0;
    my $wiz=Variable::Magic::wizard(set=>sub {$calls++; return 0});
    print "magic: wizard created\n";
    my $value=0;
    # require occurred at runtime, so a direct call compiled earlier would
    # bypass cast's scalar-reference prototype. Compile after loading XS.
    print "magic: cast prototype=",prototype("Variable::Magic::cast") // "(none)","\n";
    eval q{Variable::Magic::cast($value,$wiz); 1} or die "cast failed: $@";
    print "magic: cast\n";
    $value=42;
    print "magic: callback returned\n";
    die "magic callback did not run" unless $calls==1 && $value==42;
    eval q{Variable::Magic::dispell($value,$wiz); 1} or die "dispell failed: $@";
    print "magic: dispelled\n";
} elsif ($module eq "autovivification") {
    my $test=eval q{no autovivification; my $h; my $v=$h->{a}{b}; !defined($h) && !defined($v)};
    die "autovivification check: $@" unless $test;
} else {
    # XString's XS loader and version are checked above; functional API
    # validation is deferred until the Biber integration fixture.
}
print "PASS: native $module XS\n";
