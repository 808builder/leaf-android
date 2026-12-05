package app.leaf.editor;
import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;

/** Preview only: restricted offline fixture cache; no Biber or automatic fallback. */
final class NativePreviewCompiler {
 private final Context context;
 private final File root;
 private final String main;
 private final List<File> files;
 private volatile boolean cancelled;
 private volatile Process process;
 NativePreviewCompiler(Context c,File root,String main,List<File> files){
  context=c;this.root=root;this.main=main;this.files=files;
 }
 synchronized void cancel(){cancelled=true;if(process!=null)process.destroyForcibly();}
 private void check()throws IOException{if(cancelled)throw new IOException("Compilation cancelled");}
 private static void mkdir(File f)throws IOException{if(!f.isDirectory()&&!f.mkdirs())throw new IOException("Cannot create "+f.getName());}
 private static File inside(File base,String name)throws IOException{
  File f=new File(base,name);
  if(!f.getCanonicalPath().startsWith(base.getCanonicalPath()+File.separator))throw new IOException("Unsafe path");
  return f;
 }
 private void unpack(File job)throws IOException{
  try(ZipInputStream zip=new ZipInputStream(context.getAssets().open("native-fixture.zip"))){
   long total=0;int entries=0;
   for(ZipEntry e;(e=zip.getNextEntry())!=null;){
    check();if(++entries>12000)throw new IOException("Native cache entry limit");
    if(!e.getName().startsWith("cache/"))continue;
    File f=inside(job,e.getName());
    if(e.isDirectory()){mkdir(f);continue;}mkdir(f.getParentFile());
    try(OutputStream out=new FileOutputStream(f)){
     byte[] b=new byte[8192];for(int n;(n=zip.read(b))!=-1;){total+=n;if(total>96L*1024*1024)throw new IOException("Native cache size limit");out.write(b,0,n);}
    }
   }
  }
  if(!new File(job,"cache").isDirectory())throw new IOException("Native cache unavailable");
 }
 private static String readLog(File f)throws IOException{
  if(!f.isFile())return "";
  try(RandomAccessFile r=new RandomAccessFile(f,"r")){
   int n=(int)Math.min(r.length(),1024*1024L);byte[] b=new byte[n];r.seek(r.length()-n);r.readFully(b);
   return new String(b,StandardCharsets.UTF_8);
  }
 }
 String run(File destination)throws Exception{
  File job=Files.createTempDirectory(context.getCacheDir().toPath(),"native-job-").toFile();
  try{
   File project=new File(job,"project");mkdir(project);unpack(job);
   long bytes=0;
   for(File source:files){
    check();String rel=root.toPath().relativize(source.toPath()).toString();
    if(!source.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator)||Files.isSymbolicLink(source.toPath()))throw new IOException("Unsafe source");
    bytes+=source.length();if(bytes>128L*1024*1024)throw new IOException("Project size limit");
    File target=inside(project,rel);mkdir(target.getParentFile());Files.copy(source.toPath(),target.toPath());
   }
   File source=inside(project,main);if(!source.isFile()||!source.getName().endsWith(".tex"))throw new IOException("Invalid main source");
   String stem=source.getName().substring(0,source.getName().length()-4);
   // Remove only same-job generated outputs from our private copy, never
   // the user's project. Keep BBL and other intentional source inputs.
   for(File dir:new File[]{source.getParentFile(),project}){
    for(String suffix:new String[]{".pdf",".log",".bcf"}){
     File stale=new File(dir,stem+suffix);
     if(stale.isFile())Files.delete(stale.toPath());
     else if(stale.exists())throw new IOException("Generated output path is not a regular file: "+stale.getName());
    }
   }
   File executable=new File(context.getApplicationInfo().nativeLibraryDir,"libleaf_tectonic.so");
   if(!executable.canExecute())throw new IOException("Native engine is not installed for this device");
   File fonts=new File(job,"fonts.conf");
   Files.write(fonts.toPath(),("<fontconfig><dir>/system/fonts</dir><cachedir>"+new File(job,"fontcache").getAbsolutePath()+"</cachedir></fontconfig>").getBytes(StandardCharsets.UTF_8));
   File output=new File(job,"compiler-output.txt");
   // Never interpret main as a command-line switch; do not execute a shell.
   ProcessBuilder pb=new ProcessBuilder(executable.getAbsolutePath(),"-X","compile","--untrusted","--bundle","https://relay.fullyjustified.net/default_bundle_v33.tar","--only-cached","--keep-logs","--keep-intermediates","./"+main);
   pb.directory(project).redirectErrorStream(true).redirectOutput(output);
   Map<String,String> env=pb.environment();env.put("HOME",job.getAbsolutePath());
   env.put("TECTONIC_CACHE_DIR",new File(job,"cache").getAbsolutePath());env.put("XDG_CACHE_HOME",new File(job,"cache").getAbsolutePath());
   env.put("TECTONIC_UNTRUSTED_MODE","1");env.put("FONTCONFIG_FILE",fonts.getAbsolutePath());env.put("LD_LIBRARY_PATH",context.getApplicationInfo().nativeLibraryDir);
   synchronized(this){check();process=pb.start();}
   long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(150);
   while(!process.waitFor(250,TimeUnit.MILLISECONDS)){
    check();if(System.nanoTime()>deadline||output.length()>8L*1024*1024){process.destroyForcibly();throw new IOException("Native compiler timeout or log limit");}
   }
   check();String log=readLog(output);
   File pdf=new File(source.getParentFile(),stem+".pdf");
   // Tectonic may put the output at the working directory instead.
   if(!pdf.isFile())pdf=new File(project,stem+".pdf");
   File texLog=new File(pdf.getParentFile(),stem+".log");log+="\n"+readLog(texLog);
   if(process.exitValue()!=0)throw new IOException(log);
   if(new File(pdf.getParentFile(),stem+".bcf").exists()||new File(project,stem+".bcf").exists()||log.contains("There were undefined references")||log.contains("undefined citations"))throw new IOException("Biber/unresolved references are not supported by this preview.\n"+log);
   if(!pdf.isFile()||pdf.length()<5||pdf.length()>64L*1024*1024)throw new IOException("Missing or oversized PDF\n"+log);
   synchronized(this){check();Files.copy(pdf.toPath(),destination.toPath(),StandardCopyOption.REPLACE_EXISTING);}
   return "Leaf native preview: SUCCESS\n"+log;
  }finally{if(process!=null&&process.isAlive())process.destroyForcibly();if(cancelled)destination.delete();delete(job);}
 }
 private static void delete(File f){if(Files.isSymbolicLink(f.toPath())){f.delete();return;}File[] children=f.listFiles();if(children!=null)for(File child:children)delete(child);f.delete();}
}
