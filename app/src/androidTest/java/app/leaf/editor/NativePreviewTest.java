package app.leaf.editor;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.zip.*;
@RunWith(AndroidJUnit4.class)
public class NativePreviewTest {
 @Test public void actualEditorCompilerPreservesProjectAndLastPdf()throws Exception{
  Assume.assumeTrue(BuildConfig.NATIVE_PREVIEW);
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> dir=new AtomicReference<>();
   scenario.onActivity(a->{
    assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED,a.checkSelfPermission(android.Manifest.permission.INTERNET));
    try{
     File root=Files.createTempDirectory(a.getCacheDir().toPath(),"preview-test-").toFile();
     File project=new File(root,"project");assertTrue(project.mkdir());
     try(ZipInputStream z=new ZipInputStream(a.getAssets().open("native-fixture.zip"))){
      for(ZipEntry e;(e=z.getNextEntry())!=null;)if(e.getName().equals("base.tex")){Files.copy(z,new File(project,"base.tex").toPath());break;}
     }
     dir.set(root);
    }catch(IOException e){throw new AssertionError(e);}
   });
   File project=new File(dir.get(),"project"),main=new File(project,"base.tex"),pdf=new File(dir.get(),"result.pdf");
   byte[] source=Files.readAllBytes(main.toPath());
   assertNotNull(compile(scenario,project,main,pdf));
   assertArrayEquals(source,Files.readAllBytes(main.toPath()));
   try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer r=new PdfRenderer(fd)){assertEquals(1,r.getPageCount());}
   byte[] previous=Files.readAllBytes(pdf.toPath());
   File importedPdf=new File(project,"base.pdf");
   Files.write(importedPdf.toPath(),previous);
   Files.write(main.toPath(),"\\documentclass{article}\\begin{document}\\leafnotacommand\\end{document}".getBytes("UTF-8"));
   assertNull(compile(scenario,project,main,pdf));
   assertArrayEquals(previous,Files.readAllBytes(pdf.toPath()));
   assertArrayEquals(previous,Files.readAllBytes(importedPdf.toPath()));
  }
 }
 private File compile(ActivityScenario<MainActivity> scenario,File project,File main,File pdf)throws Exception{
  CountDownLatch latch=new CountDownLatch(1);AtomicReference<File> result=new AtomicReference<>();AtomicReference<String> log=new AtomicReference<>();
  scenario.onActivity(a->{try{new LocalCompiler(a,project,main,pdf,(file,message)->{result.set(file);log.set(message);latch.countDown();}).start();}catch(Exception e){throw new AssertionError(e);}});
  assertTrue("Compile timeout",latch.await(200,TimeUnit.SECONDS));android.util.Log.i("LeafNativePreviewTest",String.valueOf(log.get()));return result.get();
 }
}
