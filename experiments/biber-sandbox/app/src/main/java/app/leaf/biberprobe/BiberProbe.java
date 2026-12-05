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
 static String run(Context c,File root)throws Exception {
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
  byte[] bcfBytes=Files.readAllBytes(bcf.toPath()),bibBytes=Files.readAllBytes(bib.toPath()),texBytes=Files.readAllBytes(tex.toPath());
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
  return "PASS: "+abi+"\nBiber generated both reference-matching entries offline.\nSource files unchanged.\n\n"+message;
 }
}
