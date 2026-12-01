package app.leaf.editor;

import java.io.*;
import java.nio.file.*;
import java.util.*;

final class ProjectFiles {
 static final long MAX_PROJECT=128L*1024*1024;
 static final int MAX_FILES=4096;
 static File add(File root,String path,InputStream data)throws IOException{
  if(path==null||path.length()>240||path.startsWith("/")||path.contains("\\")||path.indexOf('\0')>=0)throw new IOException("Invalid relative path");
  String[] parts=path.split("/",-1);if(parts.length>24)throw new IOException("Folder nesting too deep");
  for(String part:parts)if(part.isEmpty()||part.equals(".")||part.equals("..")||part.startsWith(".")||part.chars().anyMatch(Character::isISOControl))throw new IOException("Invalid path component");
  File target=new File(root,path);
  if(!target.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator))throw new IOException("Path outside project");
  if(target.exists())throw new IOException("A file already exists at this path");
  long[] totals={0,0};measure(root,totals);
  if(totals[1]>=MAX_FILES)throw new IOException("Too many project files");
  File parent=target.getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Cannot create directory");
  File tmp=File.createTempFile(".leaf-save-",".tmp",parent);
  try{
   try(OutputStream out=new FileOutputStream(tmp)){
    byte[] buffer=new byte[16384];int n;while((n=data.read(buffer))!=-1){totals[0]+=n;if(totals[0]>MAX_PROJECT)throw new IOException("Project exceeds 128 MB");out.write(buffer,0,n);}
   }
   // No replacement: an existing source is never silently overwritten.
   Files.move(tmp.toPath(),target.toPath());return target;
  }finally{tmp.delete();}
 }
 private static void measure(File root,long[] totals)throws IOException{
  File[] files=root.listFiles();if(files==null)throw new IOException("Cannot read project");
  for(File f:files){if(f.isDirectory())measure(f,totals);else{totals[0]+=f.length();totals[1]++;}}
 }
}
