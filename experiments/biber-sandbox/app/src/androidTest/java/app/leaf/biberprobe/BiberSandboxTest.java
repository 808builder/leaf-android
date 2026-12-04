package app.leaf.biberprobe;
import android.content.Context;
import android.content.pm.PackageManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;
@RunWith(AndroidJUnit4.class)
public class BiberSandboxTest {
 @Test public void genuineBiberWithoutInternetPermission() throws Exception {
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
  assertEquals(PackageManager.PERMISSION_DENIED,c.checkSelfPermission(android.Manifest.permission.INTERNET));
  File root=new File(c.getFilesDir(),"biber-fixture");assertTrue(root.mkdir());
  try(ZipInputStream z=new ZipInputStream(c.getAssets().open("biber-fixture.zip"))){
   long total=0;int entries=0;
   for(ZipEntry e;(e=z.getNextEntry())!=null;){
    assertTrue(++entries<=20000);
    File f=new File(root,e.getName());
    assertTrue(f.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator));
    if(e.isDirectory()){assertTrue(f.isDirectory()||f.mkdirs());continue;}
    assertTrue(f.getParentFile().isDirectory()||f.getParentFile().mkdirs());
    try(OutputStream out=new FileOutputStream(f)){
     byte[] buf=new byte[8192];for(int n;(n=z.read(buf))!=-1;){total+=n;assertTrue(total<=256L*1024*1024);out.write(buf,0,n);}
    }
    // The staged Perl runtime and fixed fixture inputs are immutable.
    assertTrue("Could not make staged input read-only",f.setReadOnly());
   }
  }
  File project=new File(root,"project");
  File bcf=new File(project,"paper.bcf"),bib=new File(project,"refs.bib"),tex=new File(project,"paper.tex");
  byte[] bcfBytes=Files.readAllBytes(bcf.toPath()),bibBytes=Files.readAllBytes(bib.toPath()),texBytes=Files.readAllBytes(tex.toPath());
  File output=new File(project,"paper.bbl");assertFalse(output.exists());
  File executable=new File(c.getApplicationInfo().nativeLibraryDir,"libleaf_perl.so");
  assertTrue("Perl executable must be APK-installed",executable.canExecute());
  File core=new File(root,"lib/perl5/5.36.3/x86_64-android");
  File log=new File(root,"biber-output.txt");
  ProcessBuilder pb=new ProcessBuilder(executable.getAbsolutePath(),new File(root,"payload/bin/biber").getAbsolutePath(),"paper");
  pb.directory(project).redirectErrorStream(true).redirectOutput(log);
  pb.environment().put("HOME",root.getAbsolutePath());
  pb.environment().put("TMPDIR",c.getCacheDir().getAbsolutePath());
  pb.environment().put("LD_LIBRARY_PATH",c.getApplicationInfo().nativeLibraryDir);
  pb.environment().put("PERL5LIB",new File(root,"payload/vendor").getAbsolutePath()+":"+core.getAbsolutePath()+":"+core.getParentFile().getAbsolutePath());
  Process p=pb.start();
  if(!p.waitFor(90,TimeUnit.SECONDS)){p.destroyForcibly();fail("Biber timeout");}
  String message=new String(Files.readAllBytes(log.toPath()),StandardCharsets.UTF_8);
  assertEquals(message,0,p.exitValue());
  assertTrue(message,output.isFile()&&output.length()>100);
  assertArrayEquals(bcfBytes,Files.readAllBytes(bcf.toPath()));
  assertArrayEquals(bibBytes,Files.readAllBytes(bib.toPath()));
  assertArrayEquals(texBytes,Files.readAllBytes(tex.toPath()));
 }
}
