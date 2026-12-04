"""Compare reference and target output; require both cited entries, sorted and intact."""
import pathlib,re,sys
reference,target=(pathlib.Path(p).read_text(encoding="utf-8") for p in sys.argv[1:])
def inspect(text):
    entries=re.findall(r"\\entry\{([^{}]+)\}\{([^{}]+)\}\{[^{}]*\}",text)
    assert entries==[("alpha","article"),("zeta","article")],entries
    for expected in ("Unicode Bibliography Test","Numerical Regression Test","Journal of Testing","García","Zimmer","2020","2021"):
        assert expected in text,("missing",expected)
    assert r"\endentry" in text and text.count(r"\endentry")==2
    # Compare all fields in each entry (excluding ordering-only whitespace).
    chunks=re.findall(r"\\entry\{.*?\\endentry",text,re.S)
    return [re.sub(r"\s+"," ",chunk).strip() for chunk in chunks]
assert inspect(reference)==inspect(target),"Entry output differs from reference; inspect retained BBLs"
print("PASS: Android Biber generated both complete reference-matching entries, sorted and Unicode preserved")
