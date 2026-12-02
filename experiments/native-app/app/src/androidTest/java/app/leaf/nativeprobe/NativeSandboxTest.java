package app.leaf.nativeprobe;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;

@RunWith(AndroidJUnit4.class)
public class NativeSandboxTest {
 @Test public void compileInAppWithoutInternet() throws Exception {
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
  assertEquals(PackageManager.PERMISSION_DENIED,c.checkSelfPermission(android.Manifest.permission.INTERNET));
  File root=new File(c.getFilesDir(),"native-fixture");assertTrue(root.mkdir());
  // Fixed, checksummed synthetic test fixture, never a user project.
  try(ZipInputStream z=new ZipInputStream(c.getAssets().open("fixture.zip"))){
   int entries=0;long total=0;
   for(ZipEntry e;(e=z.getNextEntry())!=null;){
    assertTrue(++entries<=12000);
    File f=new File(root,e.getName());
    assertTrue(f.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator));
    if(e.isDirectory()){assertTrue(f.isDirectory()||f.mkdirs());continue;}
    assertTrue(f.getParentFile().isDirectory()||f.getParentFile().mkdirs());
    try(OutputStream out=new FileOutputStream(f)){
     byte[] buf=new byte[8192];for(int n;(n=z.read(buf))!=-1;){total+=n;assertTrue(total<=96L*1024*1024);out.write(buf,0,n);}
    }
   }
  }
  File main=new File(root,"base.tex");byte[] source=Files.readAllBytes(main.toPath());
  File executable=new File(c.getApplicationInfo().nativeLibraryDir,"libleaf_tectonic.so");
  assertTrue("Native executable must be APK-installed, not copied to writable data",executable.canExecute());
  File fontConfig=new File(root,"fonts.conf");
  Files.write(fontConfig.toPath(),("<fontconfig><dir>/system/fonts</dir><cachedir>"+new File(root,"fontcache").getAbsolutePath()+"</cachedir></fontconfig>").getBytes("UTF-8"));
  File log=new File(root,"compiler-output.txt");
  ProcessBuilder pb=new ProcessBuilder(executable.getAbsolutePath(),"-X","compile","--bundle","https://relay.fullyjustified.net/default_bundle_v33.tar","--only-cached","--keep-logs","--keep-intermediates","base.tex");
  pb.directory(root).redirectErrorStream(true).redirectOutput(log);
  pb.environment().put("HOME",root.getAbsolutePath());
  pb.environment().put("TECTONIC_CACHE_DIR",new File(root,"cache").getAbsolutePath());
  pb.environment().put("XDG_CACHE_HOME",new File(root,"cache").getAbsolutePath());
  pb.environment().put("FONTCONFIG_FILE",fontConfig.getAbsolutePath());
  pb.environment().put("LD_LIBRARY_PATH",c.getApplicationInfo().nativeLibraryDir);
  Process proc=pb.start();
  if(!proc.waitFor(180,TimeUnit.SECONDS)){proc.destroyForcibly();fail("Native compile timed out");}
  String output=new String(Files.readAllBytes(log.toPath()),"UTF-8");
  assertEquals(output,0,proc.exitValue());
  assertArrayEquals(source,Files.readAllBytes(main.toPath()));
  File pdf=new File(root,"base.pdf");
  assertTrue(pdf.isFile()&&pdf.length()>1000);
  String texLog=new String(Files.readAllBytes(new File(root,"base.log").toPath()),"UTF-8");
  assertFalse(texLog,texLog.contains("There were undefined references"));
  assertFalse(texLog,texLog.contains("Undefined control sequence"));
  try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(fd)){
   assertEquals(1,renderer.getPageCount());
  }
 }
}
