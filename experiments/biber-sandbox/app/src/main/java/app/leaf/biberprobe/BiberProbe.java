package app.leaf.biberprobe;
import android.content.Context;
import android.content.pm.PackageManager;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;
import java.util.zip.*;

final class BiberProbe {
 private static void require(boolean b,String m)throws IOException{if(!b)throw new IOException(m);}
 private static String text(File f)throws IOException{return new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8);}
 private static List<String> entries(String text){
  List<String> result=new ArrayList<>();
  Matcher matcher=Pattern.compile("\\\\entry\\{.*?\\\\endentry",Pattern.DOTALL).matcher(text);
  while(matcher.find())result.add(matcher.group().replaceAll("\\s+"," ").trim());
  return result;
 }
 static String run(Context c,File root)throws Exception {return run(c,root,false);}
 static String run(Context c,File root,boolean pipeline)throws Exception {
  require(c.checkSelfPermission(android.Manifest.permission.INTERNET)==PackageManager.PERMISSION_DENIED,"Internet permission unexpectedly granted");
  String cpu=System.getProperty("os.arch","");
  String abi,arch;
  if(cpu.equals("aarch64")||cpu.equals("arm64")){abi="arm64-v8a";arch="aarch64-android";}
  else if(cpu.equals("x86_64")||cpu.equals("amd64")){abi="x86_64";arch="x86_64-android";}
  else throw new IOException("Unsupported architecture: "+cpu);
  require(root.mkdir(),"Could not create fresh test directory");
  try(ZipInputStream z=new ZipInputStream(c.getAssets().open("biber-fixture-"+abi+".zip"))){
   long total=0;int count=0;
   for(ZipEntry e;(e=z.getNextEntry())!=null;){
    require(++count<=20000,"Too many entries");
    File f=new File(root,e.getName());
    require(f.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator),"Unsafe path");
    if(e.isDirectory()){require(f.isDirectory()||f.mkdirs(),"Cannot create directory");continue;}
    require(f.getParentFile().isDirectory()||f.getParentFile().mkdirs(),"Cannot create parent");
    try(OutputStream out=new FileOutputStream(f)){
     byte[] buf=new byte[8192];for(int n;(n=z.read(buf))!=-1;){total+=n;require(total<=256L*1024*1024,"Fixture exceeds size limit");out.write(buf,0,n);}
    }
    require(f.setReadOnly(),"Cannot protect staged input");
   }
  }
  File project=new File(root,"project");
  File bcf=new File(project,"paper.bcf"),bib=new File(project,"refs.bib"),tex=new File(project,"paper.tex");
  byte[] bibBytes=Files.readAllBytes(bib.toPath()),texBytes=Files.readAllBytes(tex.toPath());
  if(pipeline){
   // No host-generated control file or bibliography may be used by the
   // pipeline. The reference BBL is outside the TeX working directory.
   Files.delete(bcf.toPath());
   unpackCache(c,root);
   texPass(c,root,project,"first");
   require(bcf.isFile()&&bcf.length()>100,"TeX did not generate fresh BCF");
  }
  byte[] bcfBytes=Files.readAllBytes(bcf.toPath());
  File output=new File(project,"paper.bbl");require(!output.exists(),"Stale output");
  File executable=new File(c.getApplicationInfo().nativeLibraryDir,"libleaf_perl.so");
  require(executable.canExecute(),"APK-installed Perl not executable");
  File core=new File(root,"lib/perl5/5.36.3/"+arch);
  File log=new File(root,"biber-output.txt");
  ProcessBuilder pb=new ProcessBuilder(executable.getAbsolutePath(),new File(root,"payload/bin/biber").getAbsolutePath(),"paper");
  pb.directory(project).redirectErrorStream(true).redirectOutput(log);
  pb.environment().put("HOME",root.getAbsolutePath());
  pb.environment().put("TMPDIR",c.getCacheDir().getAbsolutePath());
  pb.environment().put("LD_LIBRARY_PATH",c.getApplicationInfo().nativeLibraryDir);
  pb.environment().put("PERL5LIB",new File(root,"payload/vendor").getAbsolutePath()+":"+core.getAbsolutePath()+":"+core.getParentFile().getAbsolutePath());
  Process proc=pb.start();
  long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(90);
  while(!proc.waitFor(250,TimeUnit.MILLISECONDS)){
   if(System.nanoTime()>deadline||log.length()>4L*1024*1024){proc.destroyForcibly();throw new IOException("Biber timeout or log limit");}
  }
  String message=text(log);
  require(proc.exitValue()==0,message);
  require(output.isFile()&&output.length()>100&&output.length()<4L*1024*1024,"Missing/oversized BBL");
  require(Arrays.equals(bcfBytes,Files.readAllBytes(bcf.toPath()))&&Arrays.equals(bibBytes,Files.readAllBytes(bib.toPath()))&&Arrays.equals(texBytes,Files.readAllBytes(tex.toPath())),"Source changed");
  List<String> expected=entries(text(new File(root,"reference.bbl"))),actual=entries(text(output));
  require(expected.size()==2&&expected.equals(actual),"Bibliography entries differ from Linux reference");
  require(actual.get(0).startsWith("\\entry{alpha}{article}")&&actual.get(1).startsWith("\\entry{zeta}{article}")&&actual.get(0).contains("García"),"Wrong order or Unicode");
  if(pipeline){
   // The TeX-only pass emits XDV, not PDF. Run the default driver in a
   // separate clean directory with its supported tectonic-biber override.
   File fresh=new File(root,"full-project");require(fresh.mkdir(),"Cannot create fresh project");
   Files.copy(tex.toPath(),new File(fresh,"paper.tex").toPath());
   Files.copy(bib.toPath(),new File(fresh,"refs.bib").toPath());
   File launcher=new File(c.getApplicationInfo().nativeLibraryDir,"libleaf_biber_launcher.so");
   require(launcher.canExecute(),"APK-installed Biber launcher not executable");
   File tools=new File(root,"tools");require(tools.mkdir(),"Cannot create tool directory");
   Files.createSymbolicLink(new File(tools,"tectonic-biber").toPath(),launcher.toPath());
   File marker=new File(root,"biber-invoked.txt");
   require(!marker.exists(),"Stale launcher marker");
   texPass(c,root,fresh,"full");
   require(marker.isFile()&&text(marker).contains("native fixture Biber"),"Tectonic did not invoke native launcher");
   require(Arrays.equals(bibBytes,Files.readAllBytes(new File(fresh,"refs.bib").toPath()))&&Arrays.equals(texBytes,Files.readAllBytes(new File(fresh,"paper.tex").toPath())),"Source changed during TeX passes");
   require(expected.equals(entries(text(new File(fresh,"paper.bbl")))),"Bibliography differs in full TeX pipeline");
   String finalLog=text(new File(fresh,"paper.log"));
   require(!Pattern.compile("Citation.*undefined|There were undefined references|Empty bibliography|Please \\(re\\)run Biber",Pattern.CASE_INSENSITIVE).matcher(finalLog).find(),finalLog);
   File pdf=new File(fresh,"paper.pdf");
   require(pdf.isFile()&&pdf.length()>1000,"Missing final PDF");
   try(android.os.ParcelFileDescriptor fd=android.os.ParcelFileDescriptor.open(pdf,android.os.ParcelFileDescriptor.MODE_READ_ONLY);android.graphics.pdf.PdfRenderer renderer=new android.graphics.pdf.PdfRenderer(fd)){
    require(renderer.getPageCount()==1,"Unexpected PDF page count");
   }
   return "PASS: "+abi+" complete local TeX → Biber → TeX PDF pipeline\n"+message;
  }
  return "PASS: "+abi+"\nBiber generated both reference-matching entries offline.\nSource files unchanged.\n\n"+message;
 }

 private static void unpackCache(Context c,File root)throws IOException{
  try(ZipInputStream z=new ZipInputStream(c.getAssets().open("pipeline-cache.zip"))){
   long total=0;int entries=0;
   for(ZipEntry e;(e=z.getNextEntry())!=null;){
    require(++entries<=12000,"Cache entry limit");
    require(e.getName().startsWith("cache/"),"Unexpected cache entry");
    File f=new File(root,e.getName());
    require(f.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator),"Unsafe cache entry");
    if(e.isDirectory()){require(f.isDirectory()||f.mkdirs(),"Cache directory");continue;}
    require(f.getParentFile().isDirectory()||f.getParentFile().mkdirs(),"Cache parent");
    try(OutputStream out=new FileOutputStream(f)){
     byte[] buf=new byte[8192];for(int n;(n=z.read(buf))!=-1;){total+=n;require(total<=96L*1024*1024,"Cache size limit");out.write(buf,0,n);}
    }
   }
  }
 }
 private static void texPass(Context c,File root,File project,String label)throws Exception{
  File exe=new File(c.getApplicationInfo().nativeLibraryDir,"libleaf_tectonic.so");
  require(exe.canExecute(),"Missing APK-installed Tectonic");
  File fonts=new File(root,"fonts.conf");
  Files.write(fonts.toPath(),("<fontconfig><dir>/system/fonts</dir><cachedir>"+new File(root,"fontcache").getAbsolutePath()+"</cachedir></fontconfig>").getBytes(StandardCharsets.UTF_8));
  File log=new File(root,"tex-"+label+".txt");
  File pdf=new File(project,"paper.pdf");
  Files.deleteIfExists(pdf.toPath());
  Files.deleteIfExists(new File(project,"paper.log").toPath());
  boolean full=label.equals("full");
  ProcessBuilder pb=new ProcessBuilder(exe.getAbsolutePath(),"-X","compile","--pass",full?"default":"tex","--untrusted","--only-cached","--bundle","https://relay.fullyjustified.net/default_bundle_v33.tar","--keep-logs","--keep-intermediates","paper.tex");
  if(full){
   String arch=System.getProperty("os.arch","").equals("aarch64")?"aarch64-android":"x86_64-android";
   File core=new File(root,"lib/perl5/5.36.3/"+arch);
   pb.environment().put("PATH",new File(root,"tools").getAbsolutePath()+":/system/bin");
   pb.environment().put("PERL5LIB",new File(root,"payload/vendor").getAbsolutePath()+":"+core.getAbsolutePath()+":"+core.getParentFile().getAbsolutePath());
   pb.environment().put("LEAF_FIXTURE_PERL",new File(c.getApplicationInfo().nativeLibraryDir,"libleaf_perl.so").getAbsolutePath());
   pb.environment().put("LEAF_FIXTURE_BIBER",new File(root,"payload/bin/biber").getAbsolutePath());
   pb.environment().put("LEAF_FIXTURE_MARKER",new File(root,"biber-invoked.txt").getAbsolutePath());
   pb.environment().put("TMPDIR",c.getCacheDir().getAbsolutePath());
  }
  pb.directory(project).redirectErrorStream(true).redirectOutput(log);
  pb.environment().put("HOME",root.getAbsolutePath());
  pb.environment().put("TECTONIC_CACHE_DIR",new File(root,"cache").getAbsolutePath());
  pb.environment().put("XDG_CACHE_HOME",new File(root,"cache").getAbsolutePath());
  pb.environment().put("TECTONIC_UNTRUSTED_MODE","1");
  pb.environment().put("FONTCONFIG_FILE",fonts.getAbsolutePath());
  pb.environment().put("LD_LIBRARY_PATH",c.getApplicationInfo().nativeLibraryDir);
  Process proc=pb.start();
  long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(120);
  while(!proc.waitFor(250,TimeUnit.MILLISECONDS)){
   if(System.nanoTime()>deadline||log.length()>4L*1024*1024){proc.destroyForcibly();throw new IOException("TeX "+label+" timeout/log limit");}
  }
  if(proc.exitValue()!=0){String report="TeX "+label+": "+text(log);android.util.Log.e("LeafBiberPipeline",report);throw new IOException(report); }
 }
}
