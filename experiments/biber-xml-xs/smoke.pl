use strict;
use warnings;
use utf8;
use Encode qw(encode);
use XML::LibXML;
use DynaLoader ();
$|=1;
die "wrong wrapper version" unless "$XML::LibXML::VERSION" eq "2.0134";
die "missing target XS" unless grep {m{/vendor/auto/XML/LibXML/LibXML\.so$}} @DynaLoader::dl_shared_objects;
my $parser=XML::LibXML->new(no_network=>1,load_ext_dtd=>0,expand_entities=>0);
sub points {
    return join(" ",map {sprintf "%04X",ord($_)} split //,$_[0]);
}
sub verify {
    my ($label,$xml,$expected)=@_;
    my $doc=$parser->load_xml(string=>$xml);
    my $ctx=XML::LibXML::XPathContext->new($doc);
    $ctx->registerNs(bcf=>"urn:leaf:fixture");
    my @nodes=$ctx->findnodes('/bcf:controlfile/bcf:section[@number="0"]/bcf:citekey');
    print "$label: XPath node count=",scalar(@nodes),"\n";
    print "$label: root namespace=",($doc->documentElement->namespaceURI // "(none)"),"\n";
    for my $n (@nodes) {
        my $s=$n->textContent;
        print "$label: UTF8 flag=",utf8::is_utf8($s)?1:0," codepoints=",points($s),"\n";
    }
    die "$label: XPath count mismatch" unless @nodes==@$expected;
    for my $i (0..$#$expected) {
        die "$label: node $i mismatch, expected ".points($expected->[$i]) unless $nodes[$i]->textContent eq $expected->[$i];
    }
}
my $head='<?xml version="1.0" encoding="UTF-8"?><bcf:controlfile xmlns:bcf="urn:leaf:fixture"><bcf:section number="0">';
my $tail='</bcf:section></bcf:controlfile>';
verify("ASCII",$head.'<bcf:citekey>Alpha2026</bcf:citekey><bcf:citekey>A&amp;B</bcf:citekey>'.$tail,["Alpha2026","A&B"]);
my $xml=$head.'<bcf:citekey>García2026</bcf:citekey><bcf:citekey>A&amp;B</bcf:citekey>'.$tail;
verify("UTF-8 bytes",encode("UTF-8",$xml),["García2026","A&B"]);
verify("Character reference",$head.'<bcf:citekey>Garc&#xED;a2026</bcf:citekey><bcf:citekey>A&amp;B</bcf:citekey>'.$tail,["García2026","A&B"]);
print "PASS: native XML::LibXML XPath and Unicode\n";
