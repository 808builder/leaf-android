#include <stdio.h>
#include <string.h>
#include <libxml/parser.h>
#include <libxml/xpath.h>
#include <libxml/xpathInternals.h>

int main(void) {
    const char *input =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
        "<bcf:controlfile xmlns:bcf=\"https://sourceforge.net/projects/biblatex\">"
        "<bcf:section number=\"0\"><bcf:citekey order=\"1\">García2026</bcf:citekey>"
        "<bcf:citekey order=\"2\">A&amp;B</bcf:citekey></bcf:section></bcf:controlfile>";
    xmlDocPtr doc = xmlReadMemory(input, (int)strlen(input), "fixture.bcf",
                                  NULL, XML_PARSE_NONET);
    if (!doc) return 1;
    xmlXPathContextPtr ctx = xmlXPathNewContext(doc);
    if (!ctx) { xmlFreeDoc(doc); return 2; }
    int rc = 3;
    if (xmlXPathRegisterNs(ctx, BAD_CAST "bcf",
              BAD_CAST "https://sourceforge.net/projects/biblatex") != 0) goto done;
    xmlXPathObjectPtr obj = xmlXPathEvalExpression(
        BAD_CAST "/bcf:controlfile/bcf:section[@number='0']/bcf:citekey", ctx);
    if (!obj) goto done;
    if (obj->type == XPATH_NODESET && obj->nodesetval && obj->nodesetval->nodeNr == 2) {
        xmlChar *first = xmlNodeGetContent(obj->nodesetval->nodeTab[0]);
        xmlChar *second = xmlNodeGetContent(obj->nodesetval->nodeTab[1]);
        if (first && second && xmlStrEqual(first, BAD_CAST "García2026") &&
            xmlStrEqual(second, BAD_CAST "A&B")) rc = 0;
        xmlFree(first);
        xmlFree(second);
    }
    xmlXPathFreeObject(obj);
done:
    xmlXPathFreeContext(ctx);
    xmlFreeDoc(doc);
    xmlCleanupParser();
    if (!rc) printf("PASS: Android libxml2 namespace XPath UTF-8 and entity decoding (%s)\n", LIBXML_DOTTED_VERSION);
    return rc;
}
