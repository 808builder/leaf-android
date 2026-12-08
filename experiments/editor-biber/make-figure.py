"""Generate a small RGB PNG fixture without optional Python packages."""
import pathlib,struct,zlib,sys
def chunk(kind,data):
    return struct.pack(">I",len(data))+kind+data+struct.pack(">I",zlib.crc32(kind+data)&0xffffffff)
w=h=24
raw=b"".join(b"\0"+b"".join(bytes((x*10,y*10,128)) for x in range(w)) for y in range(h))
path=pathlib.Path(sys.argv[1])
path.parent.mkdir(parents=True,exist_ok=True)
path.write_bytes(b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",w,h,8,2,0,0,0))+chunk(b"IDAT",zlib.compress(raw))+chunk(b"IEND",b""))
