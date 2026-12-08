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
 @Test public void nativeBiberEditorCompilesFreshBibliography()throws Exception{
  Assume.assumeTrue(BuildConfig.NATIVE_BIBER);
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> dir=new AtomicReference<>();
   scenario.onActivity(a->{
    assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED,a.checkSelfPermission(android.Manifest.permission.INTERNET));
    try{
     File root=Files.createTempDirectory(a.getCacheDir().toPath(),"editor-biber-").toFile();
     File project=new File(root,"project");assertTrue(project.mkdir());
     try(InputStream in=a.getAssets().open("biber-editor-fixture/paper.tex")){Files.copy(in,new File(project,"manuscript.tex").toPath());}
     try(InputStream in=a.getAssets().open("biber-editor-fixture/refs.bib")){Files.copy(in,new File(project,"refs.bib").toPath());}
     dir.set(root);
    }catch(IOException e){throw new AssertionError(e);}
   });
   File project=new File(dir.get(),"project"),main=new File(project,"manuscript.tex"),bib=new File(project,"refs.bib"),pdf=new File(dir.get(),"result.pdf");
   byte[] source=Files.readAllBytes(main.toPath()),refs=Files.readAllBytes(bib.toPath());
   assertNotNull("Native editor bibliography compile failed",compile(scenario,project,main,pdf));
   assertArrayEquals(source,Files.readAllBytes(main.toPath()));assertArrayEquals(refs,Files.readAllBytes(bib.toPath()));
   assertFalse(new File(project,"manuscript.bcf").exists());assertFalse(new File(project,"manuscript.bbl").exists());
   try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer r=new PdfRenderer(fd)){assertEquals(1,r.getPageCount());}
   assertPdfText(pdf,"Unicode Bibliography Test","Numerical Regression Test","Journal of Testing");
  }
 }
 @Test public void nativeEditorAcademicPackagesAndGraphics()throws Exception{
  Assume.assumeTrue(BuildConfig.NATIVE_BIBER);
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> dir=new AtomicReference<>();
   scenario.onActivity(a->{
    try{
     File root=Files.createTempDirectory(a.getCacheDir().toPath(),"academic-test-").toFile();
     File project=new File(root,"project");assertTrue(project.mkdir());
     for(String name:new String[]{"paper.tex","refs.bib","sections/method.tex","figures/sample.png"}){
      File file=new File(project,name);file.getParentFile().mkdirs();
      try(InputStream in=a.getAssets().open("academic-fixture/"+name)){Files.copy(in,file.toPath());}
     }
     dir.set(root);
    }catch(IOException e){throw new AssertionError(e);}
   });
   File project=new File(dir.get(),"project"),main=new File(project,"paper.tex"),pdf=new File(dir.get(),"result.pdf");
   java.util.Map<String,byte[]> originals=new java.util.HashMap<>();
   for(String name:new String[]{"paper.tex","refs.bib","sections/method.tex","figures/sample.png"})originals.put(name,Files.readAllBytes(new File(project,name).toPath()));
   assertNotNull("Academic project compilation failed",compile(scenario,project,main,pdf));
   for(java.util.Map.Entry<String,byte[]> e:originals.entrySet())assertArrayEquals(e.getKey(),e.getValue(),Files.readAllBytes(new File(project,e.getKey()).toPath()));
   assertFalse(new File(project,"paper.bbl").exists());
   try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer r=new PdfRenderer(fd)){assertTrue(r.getPageCount()>=1);}
   assertPdfText(pdf,"Academic compilation regression","Raster figure","Unicode Bibliography Test","Numerical Regression Test");
  }
 }
 // The CI emulator runs API 35. Do not rely on text extraction APIs on
 // older phones, and do not count a blank but renderable PDF as success.
 private void assertPdfText(File pdf,String... expected)throws Exception{
  assertTrue("Content-level regression requires Android API 35",android.os.Build.VERSION.SDK_INT>=35);
  StringBuilder extracted=new StringBuilder();
  try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(fd)){
   for(int i=0;i<renderer.getPageCount();i++)try(PdfRenderer.Page page=renderer.openPage(i)){
    for(android.graphics.pdf.content.PdfPageTextContent content:page.getTextContents())extracted.append(content.getText()).append(' ');
   }
  }
  String actual=normalizePdfText(extracted.toString());
  assertFalse("PDF text extraction returned no content",actual.isEmpty());
  for(String phrase:expected)assertTrue("Missing PDF text: "+phrase+"\n"+extracted,actual.contains(normalizePdfText(phrase)));
 }
 private static String normalizePdfText(String value){
  // Ignore layout breaks, punctuation, and compatibility ligatures.
  return java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFKC).toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]","");
 }
 private File compile(ActivityScenario<MainActivity> scenario,File project,File main,File pdf)throws Exception{
  CountDownLatch latch=new CountDownLatch(1);AtomicReference<File> result=new AtomicReference<>();AtomicReference<String> log=new AtomicReference<>();
  scenario.onActivity(a->{try{new LocalCompiler(a,project,main,pdf,(file,message)->{result.set(file);log.set(message);latch.countDown();}).start();}catch(Exception e){throw new AssertionError(e);}});
  assertTrue("Compile timeout",latch.await(200,TimeUnit.SECONDS));android.util.Log.i("LeafNativePreviewTest",String.valueOf(log.get()));return result.get();
 }
}
