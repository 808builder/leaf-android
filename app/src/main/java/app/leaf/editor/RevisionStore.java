package app.leaf.editor;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Local, bounded source checkpoints. Never included in exported projects. */
final class RevisionStore {
 private static final int MAX_PER_FILE=12;
 private static final long MAX_TOTAL=64L*1024*1024, MAX_FILE=4L*1024*1024;
 private final File root;
 RevisionStore(File appFiles){root=new File(appFiles,"leaf-revisions");}
 private File folder(String project,String path)throws IOException{
  try{
   byte[] hash=MessageDigest.getInstance("SHA-256").digest((project+"\n"+path).getBytes(java.nio.charset.StandardCharsets.UTF_8));
   StringBuilder key=new StringBuilder();for(byte b:hash)key.append(String.format(Locale.ROOT,"%02x",b&255));
   return new File(root,key.toString());
  }catch(NoSuchAlgorithmException e){throw new IOException(e);}
 }
 List<File> list(String project,String path)throws IOException{
  File[] files=folder(project,path).listFiles(f->f.isFile()&&f.getName().endsWith(".rev"));
  ArrayList<File> result=new ArrayList<>();if(files!=null)Collections.addAll(result,files);
  result.sort(Comparator.comparingLong(File::lastModified).reversed().thenComparing(File::getName));return result;
 }
 void checkpoint(String project,String path,File source,boolean force)throws IOException{
  if(!source.isFile()||source.length()>MAX_FILE)return;
  File dir=folder(project,path);if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create revision storage");
  List<File> previous=list(project,path);
  if(!previous.isEmpty()){
   File latest=previous.get(0);
   if(!force&&System.currentTimeMillis()-latest.lastModified()<300000)return;
   if(source.length()==latest.length()&&Arrays.equals(Files.readAllBytes(source.toPath()),Files.readAllBytes(latest.toPath())))return;
  }
  File target=new File(dir,System.currentTimeMillis()+"-"+UUID.randomUUID()+".rev");
  File temp=File.createTempFile("revision-",".tmp",dir);
  try{Files.copy(source.toPath(),temp.toPath(),StandardCopyOption.REPLACE_EXISTING);Files.move(temp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE);}finally{temp.delete();}
  List<File> all=list(project,path);for(int i=MAX_PER_FILE;i<all.size();i++)all.get(i).delete();
  prune(target);
 }
 private void prune(File newest){
  ArrayList<File> all=new ArrayList<>();File[] dirs=root.listFiles(File::isDirectory);
  if(dirs!=null)for(File d:dirs){File[] fs=d.listFiles(f->f.isFile()&&f.getName().endsWith(".rev"));if(fs!=null)Collections.addAll(all,fs);}
  all.sort(Comparator.comparingLong(File::lastModified));long bytes=0;for(File f:all)bytes+=f.length();
  for(File f:all){if(bytes<=MAX_TOTAL)break;if(f.equals(newest))continue;long size=f.length();if(f.delete())bytes-=size;}
 }
}
