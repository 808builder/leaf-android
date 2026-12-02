use strict;
use warnings;
use JSON::PP;
my $module=shift @ARGV // die "module required";
die "invalid module" unless $module =~ /\A[A-Za-z_]\w*(?:::[A-Za-z_]\w*)*\z/;
my $path=$module; $path =~ s{::}{/}g; $path .= ".pm";
my $ok=eval { require $path; 1 };
my $error=$ok?"":"$@";
my $loaded=$INC{$path}//"";
if ($ok && ($module eq "Encode" || $module eq "List::Util" || $module eq "Scalar::Util")) {
    die "host wrapper still shadows core: $loaded" if $loaded =~ m{/payload/vendor/};
}
print JSON::PP->new->canonical->encode({module=>$module,loaded=>$ok?JSON::PP::true:JSON::PP::false,
    error=>$error,path=>$loaded}),"\n";
exit($ok?0:1);
