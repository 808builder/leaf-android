package app.leaf.editor;
import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@RunWith(AndroidJUnit4.class)
public class CompilerSmokeTest {
 @Test public void importCompileEditAndRender() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> base=new AtomicReference<>();
   scenario.onActivity(a->base.set(a.getCacheDir()));
   File dir=new File(base.get(),"test-"+UUID.randomUUID());
   assertTrue(dir.mkdir());
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(ZipOutputStream zip=new ZipOutputStream(bytes)){
    entry(zip,"main.tex","\\documentclass{article}\n\\begin{document}\n\\input{sections/content}\n\\end{document}\n");
    entry(zip,"sections/content.tex","First revision. $x^2+1$.");
   }
   File project=new File(dir,"project");
   File main=ProjectArchive.extract(new ByteArrayInputStream(bytes.toByteArray()),project);
   assertEquals("main.tex",main.getName());
   File pdf=new File(dir,"compiled.pdf");
   compile(scenario,project,main,pdf);
   byte[] before=renderHash(pdf);
   Files.write(new File(project,"sections/content.tex").toPath(),"Second revision. $y^3+7$.".getBytes(StandardCharsets.UTF_8));
   compile(scenario,project,main,pdf);
   assertFalse("Rendered page did not change after source edit",java.util.Arrays.equals(before,renderHash(pdf)));
   byte[] saved=Files.readAllBytes(pdf.toPath());
   Files.write(main.toPath(),"\\documentclass{article}\n\\begin{document}\n\\nonexistentcommandleaf\n".getBytes(StandardCharsets.UTF_8));
   assertNull("Invalid source should fail",runCompiler(scenario,project,main,pdf,false));
   assertArrayEquals("Failed compile replaced last good PDF",saved,Files.readAllBytes(pdf.toPath()));
  }
 }
 @Test public void wrappedProjectWithMathAndBibliography() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> base=new AtomicReference<>();scenario.onActivity(a->base.set(a.getCacheDir()));
   File dir=new File(base.get(),"wrapped-"+UUID.randomUUID());assertTrue(dir.mkdir());
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(ZipOutputStream zip=new ZipOutputStream(bytes)){
    entry(zip,"paper/main.tex","\\documentclass{article}\n\\usepackage{amsmath,amssymb}\n\\begin{document}\n\\input{sections/model}\n\\bibliographystyle{plain}\n\\bibliography{refs}\n\\end{document}");
    entry(zip,"paper/sections/model.tex","\\begin{equation}\\label{eq:one}\\Delta u=f\\end{equation}\nEquation~\\eqref{eq:one}. A reference~\\cite{sample}.");
    entry(zip,"paper/refs.bib","@book{sample,author={Example, A.},title={Mathematics},publisher={Example Press},year={2022}}");
   }
   File project=new File(dir,"project");File main=ProjectArchive.extract(new ByteArrayInputStream(bytes.toByteArray()),project);
   assertEquals("paper",main.getParentFile().getName());File pdf=new File(dir,"compiled.pdf");
   compile(scenario,project,main,pdf);assertNotNull(renderHash(pdf));
  }
 }
 @Test public void archiveTraversalRejected() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> base=new AtomicReference<>();scenario.onActivity(a->base.set(a.getCacheDir()));
   File target=new File(base.get(),"bad-"+UUID.randomUUID());
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(ZipOutputStream zip=new ZipOutputStream(bytes)){entry(zip,"../escaped.tex","not allowed");}
   try{ProjectArchive.extract(new ByteArrayInputStream(bytes.toByteArray()),target);fail("Unsafe ZIP accepted");}catch(IOException expected){}
   assertFalse(target.exists());
  }
 }
 private static void entry(ZipOutputStream zip,String name,String content)throws IOException{
  zip.putNextEntry(new ZipEntry(name));zip.write(content.getBytes(StandardCharsets.UTF_8));zip.closeEntry();
 }
 private static void compile(ActivityScenario<MainActivity> scenario,File project,File main,File pdf)throws Exception{
  assertNotNull(runCompiler(scenario,project,main,pdf,true));
 }
 private static File runCompiler(ActivityScenario<MainActivity> scenario,File project,File main,File pdf,boolean expected)throws Exception{
  CountDownLatch latch=new CountDownLatch(1);AtomicReference<File> output=new AtomicReference<>();AtomicReference<String> log=new AtomicReference<>();AtomicReference<LocalCompiler> engine=new AtomicReference<>();
  scenario.onActivity(a->{try{
   LocalCompiler c=new LocalCompiler(a,project,main,pdf,(file,message)->{output.set(file);log.set(message);latch.countDown();});
   engine.set(c);c.start();
  }catch(Exception e){log.set(e.toString());latch.countDown();}});
  if(!latch.await(195,TimeUnit.SECONDS)){scenario.onActivity(a->{if(engine.get()!=null)engine.get().cancel();});fail("Compiler did not finish");}
  if(expected)assertNotNull("Compiler log: "+log.get(),output.get());
  return output.get();
 }
 private static byte[] renderHash(File pdf)throws Exception{
  try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(fd)){
   assertTrue(renderer.getPageCount()>0);
   try(PdfRenderer.Page page=renderer.openPage(0)){
    Bitmap bitmap=Bitmap.createBitmap(page.getWidth(),page.getHeight(),Bitmap.Config.ARGB_8888);
    bitmap.eraseColor(0xffffffff);
    page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.PNG,100,bytes);bitmap.recycle();
    return MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray());
   }
  }
 }
}
