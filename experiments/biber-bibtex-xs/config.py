"""Conservative, target-compiled configuration for the original btparse."""
import pathlib,re,subprocess,sys
cc,output=sys.argv[1:]
out=pathlib.Path(output)
template=pathlib.Path("btparse/src/bt_config.h.in")
text=template.read_text()
# Accept only known feature classes; save the template and diagnostics for
# any unsupported macros instead of inheriting host feature assumptions.
def probe(name,code):
    p=subprocess.run([cc,"-std=gnu11","-Werror","-x","c","-","-o",str(out/"probe")],input=code,text=True,capture_output=True)
    (out/(name+".log")).write_text(p.stdout+p.stderr)
    return p.returncode==0
headers={"STDINT_H":"stdint.h","INTTYPES_H":"inttypes.h","STDLIB_H":"stdlib.h","STRING_H":"string.h","STRINGS_H":"strings.h","SYS_TYPES_H":"sys/types.h","SYS_STAT_H":"sys/stat.h","UNISTD_H":"unistd.h","STDDEF_H":"stddef.h","STDARG_H":"stdarg.h","STDBOOL_H":"stdbool.h","MALLOC_H":"malloc.h","CTYPE_H":"ctype.h","ERRNO_H":"errno.h","LIMITS_H":"limits.h","MEMORY_H":"memory.h","TIME_H":"time.h","SYS_TIME_H":"sys/time.h","ASSERT_H":"assert.h","DIRENT_H":"dirent.h","FLOAT_H":"float.h","STDIO_H":"stdio.h","LOCALE_H":"locale.h"}
funcs={"STRDUP":("string.h","strdup(\"x\")"),"STRCASECMP":("strings.h","strcasecmp(\"a\",\"A\")"),"STRNCASECMP":("strings.h","strncasecmp(\"a\",\"A\",1)"),"MEMMOVE":("string.h","memmove((char[2]){0},\"x\",1)"),"MEMSET":("string.h","memset((char[2]){0},0,1)"),"STRERROR":("string.h","strerror(0)"),"SNPRINTF":("stdio.h","snprintf((char[8]){0},8,\"%s\",\"x\")"),"VPRINTF":("stdio.h","&vprintf"),"GETOPT":("unistd.h","&getopt"),"STRCHR":("string.h","strchr(\"x\",'x')"),"STRRCHR":("string.h","strrchr(\"x\",'x')"),"STRSTR":("string.h","strstr(\"x\",\"x\")"),"STRTOL":("stdlib.h","strtol(\"1\",0,10)")}
# These are platform-specific or optional Autoconf compatibility switches.
# Android is neither Cray nor a platform lacking ANSI C prototypes. Determine
# alloca availability using the target compiler; do not redefine libc types.
absent={"CRAY_STACKSEG_END","C_ALLOCA","STACK_DIRECTION","const","size_t","ssize_t","inline","WORDS_BIGENDIAN"}
headers.update({"ALLOCA_H":"alloca.h","SYS_PARAM_H":"sys/param.h","SYS_WAIT_H":"sys/wait.h","SYS_RESOURCE_H":"sys/resource.h"})
funcs.update({"MALLOC":("stdlib.h","malloc(1)"),"REALLOC":("stdlib.h","realloc(0,1)"),"CALLOC":("stdlib.h","calloc(1,1)"),"FREE":("stdlib.h","&free"),"STRCAT":("string.h","&strcat"),"STRCPY":("string.h","&strcpy"),"STRNCMP":("string.h","&strncmp"),"STRSPN":("string.h","&strspn"),"STRCSPN":("string.h","&strcspn"),"MEMCPY":("string.h","&memcpy"),"BCOPY":("strings.h","&bcopy"),"INDEX":("strings.h","&index"),"RINDEX":("strings.h","&rindex"),"GETTIMEOFDAY":("sys/time.h","&gettimeofday")})
def replacement(match):
    name=match.group(1)
    suffix=name.removeprefix("HAVE_")
    if name in absent:
        yes=False
    elif name=="HAVE_ALLOCA":
        yes=probe(name,"#include <alloca.h>\nint main(void){return alloca(8)==0;}")
    elif name.startswith("HAVE_") and suffix in headers:
        yes=probe(name,"#include <"+headers[suffix]+">\nint main(void){return 0;}")
    elif name.startswith("HAVE_") and suffix in funcs:
        header,expression=funcs[suffix]
        yes=probe(name,"#include <"+header+">\nint main(void){(void)("+expression+");return 0;}")
    elif name=="STDC_HEADERS":
        yes=probe(name,"#include <stdlib.h>\n#include <stdarg.h>\n#include <string.h>\n#include <float.h>\nint main(void){return 0;}")
    else:
        raise RuntimeError("Unreviewed config macro "+name)
    return "#define "+name+" 1" if yes else "/* #undef "+name+" */"
configured=re.sub(r"(?m)^\s*#\s*undef\s+([A-Za-z_][A-Za-z0-9_]*)\s*$",replacement,text)
if re.search(r"@[A-Za-z_][A-Za-z0-9_]*@",configured):
    raise RuntimeError("Unreviewed template substitution")
pathlib.Path("btparse/src/bt_config.h").write_text(configured)
(out/"bt_config.h").write_text(configured)
(out/"probe").unlink(missing_ok=True)
