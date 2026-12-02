use strict;
use warnings;
use JSON::PP;
my @modules=qw(Clone DateTime Encode List::MoreUtils::XS List::Util Params::Util Params::Validate::XS Sort::Key Sub::Identify Sub::Name Text::BibTeX Text::CSV_XS Unicode::LineBreak Variable::Magic XML::LibXML XString autovivification);
my @result;
for my $module (@modules) {
    my $path=$module; $path =~ s{::}{/}g; $path .= ".pm";
    my $ok=eval { require $path; 1 };
    push @result, {module=>$module, loaded=>$ok?JSON::PP::true:JSON::PP::false,
        error=>$ok?"":"$@", path=>$INC{$path}//""};
}
print JSON::PP->new->canonical->pretty->encode(\@result);
