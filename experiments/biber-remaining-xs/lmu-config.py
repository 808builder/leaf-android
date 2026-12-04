"""Generate only LMUconfig.h features actually used by the locked XS source."""
import pathlib, re, subprocess, sys
cc, directory=sys.argv[1:]
out=pathlib.Path(directory)
src=pathlib.Path("XS.xs").read_text()
macros=set(re.findall(r"\b(?:HAVE_[A-Z0-9_]+|SIZEOF_[A-Z0-9_]+)\b",src))
checks={
    "HAVE_TIME_H": "#include <time.h>\nint main(void){return 0;}",
    "HAVE_SYS_TIME_H": "#include <sys/time.h>\nint main(void){return 0;}",
    "HAVE_TIME": "#include <time.h>\nint main(void){return time((time_t*)0)==(time_t)-1;}",
    "HAVE_SIZE_T": "#include <stddef.h>\nint main(void){size_t n=0;return (int)n;}",
    "HAVE_SSIZE_T": "#include <sys/types.h>\nint main(void){ssize_t n=0;return (int)n;}",
    "HAVE_BUILTIN_EXPECT": "int main(void){return __builtin_expect(0,0);}",
    "HAVE_FEATURE_STATEMENT_EXPRESSION": "int main(void){return ({int x=0;x;});}",
}
sizes={"SIZEOF_PTR":"void *","SIZEOF_LONG_LONG":"long long","SIZEOF_LONG":"long","SIZEOF_INT":"int"}
assert macros <= checks.keys()|sizes.keys(),("Unreviewed XS feature macros",sorted(macros-(checks.keys()|sizes.keys())))
def probe(name,code):
    result=subprocess.run([cc,"-std=gnu11","-Werror","-x","c","-","-o",str(out/"probe-elf")],input=code,text=True,capture_output=True)
    (out/(name+".log")).write_text(result.stdout+result.stderr)
    return result.returncode==0
lines=["/* Generated from Android target compiler checks; no host feature results. */"]
passed={}
for name,code in checks.items():
    passed[name]=probe(name,code)
    lines.append(f"#define {name} 1" if passed[name] else f"/* #undef {name} */")
# The supported target must have native standard size types. The fallback
# typedefs in the XS source are not used, so no guessed size macros are needed.
assert passed["HAVE_SIZE_T"] and passed["HAVE_SSIZE_T"],passed
assert passed["HAVE_TIME_H"] and passed["HAVE_SYS_TIME_H"] and passed["HAVE_TIME"],passed
pathlib.Path("LMUconfig.h").write_text("\n".join(lines)+"\n")
(out/"probe-elf").unlink(missing_ok=True)
print("\n".join(lines))
