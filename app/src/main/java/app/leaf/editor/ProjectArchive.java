package app.leaf.editor;
import java.io.*;
import java.util.*;
import java.util.zip.*;
public final class ProjectArchive {
 private static final long MAX_BYTES=128L*1024*1024;
 public static File extract(InputStream input, File destination) throws IOException {
  if(!destination.mkdir()) throw new IOException("Destination must be new");
  long total=0; int count=0;
  String prefix=destination.getCanonicalPath()+File.separator;
  Set<String> seen=new HashSet<>();
  List<File> tex=new ArrayList<>();
  try(ZipInputStream zip=new ZipInputStream(input)){
   ZipEntry entry; byte[] buffer=new byte[16384];
   while((entry=zip.getNextEntry())!=null){
    if(++count>4096) throw new IOException("Too many files");
    String name=entry.getName();
    if(name.length()>240||name.startsWith("/")||name.indexOf('\\')>=0||name.chars().anyMatch(Character::isISOControl))throw new IOException("Invalid archive path");
    String normalized=entry.isDirectory()&&name.endsWith("/")?name.substring(0,name.length()-1):name;
    String[] parts=normalized.split("/",-1);if(parts.length>24)throw new IOException("Archive folder nesting too deep");
    for(String part:parts)if(part.isEmpty()||part.equals(".")||part.equals(".."))throw new IOException("Invalid archive path component");
    File target=new File(destination,name);
    String canonical=target.getCanonicalPath();
    if(!canonical.startsWith(prefix)||!seen.add(canonical)) throw new IOException("Unsafe or duplicate archive path");
    if(entry.isDirectory()){if(zip.read()!=-1)throw new IOException("ZIP directory contains unexpected data");if(!target.isDirectory()&&!target.mkdirs())throw new IOException("Cannot create directory");}
    else {
     File parent=target.getParentFile();
     if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Cannot create directory");
     try(OutputStream out=new FileOutputStream(target)){int n;while((n=zip.read(buffer))!=-1){total+=n;if(total>MAX_BYTES)throw new IOException("Project exceeds size limit");out.write(buffer,0,n);}}
     if(target.getName().toLowerCase(Locale.ROOT).endsWith(".tex"))tex.add(target);
    }
    zip.closeEntry();
   }
   tex.sort(Comparator.comparing(File::getPath));
   for(File f:tex)if(f.getName().equalsIgnoreCase("main.tex")&&isRoot(f))return f;
   for(File f:tex)if(isRoot(f))return f;
   if(tex.size()==1)return tex.get(0);
   throw new IOException("Cannot identify main LaTeX document");
  }catch(IOException|RuntimeException e){delete(destination);throw e;}
 }
 private static boolean isRoot(File f)throws IOException{
  try(Reader reader=new InputStreamReader(new FileInputStream(f),java.nio.charset.StandardCharsets.UTF_8)){
   char[] b=new char[65536];int n=reader.read(b);return n>0&&new String(b,0,n).contains("\\documentclass");
  }
 }
 /** Export exact source bytes and supporting assets, excluding internal save remnants. */
 public static void export(File project,OutputStream output)throws IOException{
  String root=project.getCanonicalPath()+File.separator;
  List<File> files=new ArrayList<>();enumerate(project,files);files.sort(Comparator.comparing(File::getPath));
  if(files.size()>4096)throw new IOException("Too many project files");
  long total=0;
  try(ZipOutputStream zip=new ZipOutputStream(output)){
   byte[] buffer=new byte[16384];
   for(File f:files){
    if(!f.getCanonicalPath().startsWith(root))throw new IOException("File outside project");
    String path=project.toPath().relativize(f.toPath()).toString().replace(File.separatorChar,'/');
    zip.putNextEntry(new ZipEntry(path));
    try(InputStream in=new FileInputStream(f)){int n;while((n=in.read(buffer))!=-1){total+=n;if(total>MAX_BYTES)throw new IOException("Project exceeds size limit");zip.write(buffer,0,n);}}
    zip.closeEntry();
   }
  }
 }
 private static void enumerate(File dir,List<File> files)throws IOException{
  File[] entries=dir.listFiles();if(entries==null)throw new IOException("Cannot read project");
  for(File f:entries){
   if(f.getName().startsWith(".leaf-save-"))continue;
   if(f.isDirectory())enumerate(f,files);else files.add(f);
  }
 }
 static void delete(File f){File[] children=f.listFiles();if(children!=null)for(File c:children)delete(c);f.delete();}
}
