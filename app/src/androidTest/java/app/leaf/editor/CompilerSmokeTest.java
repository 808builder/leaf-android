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
 @org.junit.Before public void prepareOfflineRelease()throws Exception{
  android.content.Context context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext();
  if(OfflineSetup.available(context))OfflineSetup.prepare(context);
 }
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
   AtomicReference<String> failedLog=new AtomicReference<>();
   assertNull("Invalid source should fail",runCompiler(scenario,project,main,pdf,false,failedLog));
   assertTrue(failedLog.get(),failedLog.get().contains("Leaf compiler: FAILED | pass 1/3 | engine status"));
   assertTrue(failedLog.get(),failedLog.get().contains("Undefined control sequence"));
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
 @Test public void binaryFigureAndResolvedReferencesCompileOffline() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> base=new AtomicReference<>();scenario.onActivity(a->{
    base.set(a.getCacheDir());
    assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED,a.checkSelfPermission(android.Manifest.permission.INTERNET));
   });
   File dir=new File(base.get(),"figure-"+UUID.randomUUID());assertTrue(dir.mkdir());
   File project=new File(dir,"project");assertTrue(project.mkdir());
   File main=new File(project,"main.tex"),pdf=new File(dir,"compiled.pdf");
   Files.write(main.toPath(),("\\documentclass{article}\n\\usepackage{graphicx,amsmath}\n\\begin{document}\n"+
    "\\begin{equation}\\label{eq:test}x^2=1\\end{equation}\nEquation~\\eqref{eq:test}; see~\\cite{example}.\n"+
    "\\includegraphics[width=2cm]{figures/plot.png}\n\\bibliographystyle{plain}\\bibliography{refs}\n\\end{document}").getBytes(StandardCharsets.UTF_8));
   Files.write(new File(project,"refs.bib").toPath(),"@book{example,author={Example, A.},title={Mathematics},year={2022},publisher={Press}}".getBytes(StandardCharsets.UTF_8));
   File figures=new File(project,"figures");assertTrue(figures.mkdir());
   Bitmap image=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);image.eraseColor(android.graphics.Color.BLUE);
   try(FileOutputStream out=new FileOutputStream(new File(figures,"plot.png"))){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));}finally{image.recycle();}
   AtomicReference<String> lastLog=new AtomicReference<>();
   assertNotNull(runCompiler(scenario,project,main,pdf,true,lastLog));
   String log=lastLog.get();assertNotNull(log);
   assertFalse("Undefined citation: "+log,log.matches("(?is).*Citation\\s+[^\\n]*undefined.*"));
   assertFalse("Undefined reference: "+log,log.matches("(?is).*Reference\\s+[^\\n]*undefined.*"));
   assertFalse("Unresolved references: "+log,log.contains("There were undefined references"));
   assertNotNull(renderHash(pdf));
  }
 }
 @Test public void theoremPackageFromPhysicalPhoneReport() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> base=new AtomicReference<>();scenario.onActivity(a->base.set(a.getCacheDir()));
   File dir=new File(base.get(),"theorem-"+UUID.randomUUID());assertTrue(dir.mkdir());
   File main=new File(dir,"main.tex"),pdf=new File(dir,"result.pdf");
   Files.write(main.toPath(),("\\documentclass{article}\n"+
    "\\usepackage{amsmath}\n\\usepackage{hyperref}\n"+
    "\\usepackage[amsmath,thmmarks,hyperref]{ntheorem}[1.33]\n"+
    "\\theorembodyfont{\\itshape}\\newtheorem{theorem}{Theorem}\n"+
    "\\begin{document}\\begin{theorem}$x^2\\geq0$.\\end{theorem}\\end{document}").getBytes(StandardCharsets.UTF_8));
   compile(scenario,dir,main,pdf);assertNotNull(renderHash(pdf));
  }
 }
 @Test public void modernKernelEnvironmentHooks() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> base=new AtomicReference<>();scenario.onActivity(a->base.set(a.getCacheDir()));
   File dir=new File(base.get(),"kernel-hook-"+UUID.randomUUID());assertTrue(dir.mkdir());
   File main=new File(dir,"main.tex"),pdf=new File(dir,"out.pdf");
   Files.write(main.toPath(),("\\documentclass{article}\n"+
    "\\usepackage{amsmath,ntheorem,hyperref,cleveref}\n"+
    "\\newtheorem{lemma}{Lemma}\n"+
    "\\AddToHook{env/lemma/begin}{\\typeout{LEAF-ENV-HOOK-OK}}\n"+
    "\\begin{document}\\begin{lemma}A test.\\label{lem:test}\\end{lemma} See \\cref{lem:test}.\\end{document}").getBytes(StandardCharsets.UTF_8));
   AtomicReference<String> log=new AtomicReference<>();assertNotNull(runCompiler(scenario,dir,main,pdf,true,log));
   assertTrue("Environment hook did not run: "+log.get(),log.get().contains("LEAF-ENV-HOOK-OK"));
   assertNotNull(renderHash(pdf));
  }
 }
 @Test public void importedZipPreservesAndCompilesNestedPngAndPdfFigures() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> base=new AtomicReference<>();scenario.onActivity(a->base.set(a.getCacheDir()));
   File dir=new File(base.get(),"zip-figures-"+UUID.randomUUID());assertTrue(dir.mkdir());
   ByteArrayOutputStream png=new ByteArrayOutputStream(),vector=new ByteArrayOutputStream(),archive=new ByteArrayOutputStream();
   Bitmap image=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);image.eraseColor(android.graphics.Color.BLUE);
   try{assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,png));}finally{image.recycle();}
   android.graphics.pdf.PdfDocument figure=new android.graphics.pdf.PdfDocument();
   try{
    android.graphics.pdf.PdfDocument.Page page=figure.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(100,100,1).create());
    page.getCanvas().drawColor(android.graphics.Color.RED);figure.finishPage(page);figure.writeTo(vector);
   }finally{figure.close();}
   try(ZipOutputStream zip=new ZipOutputStream(archive)){
    entry(zip,"paper/main.tex","\\documentclass{article}\n\\usepackage{graphicx}\n\\graphicspath{{figs/}}\n\\begin{document}\\includegraphics[width=2cm]{plot}\\includegraphics[width=2cm]{sub/diagram.pdf}\\end{document}");
    entry(zip,"__MACOSX/._paper","Finder metadata");
    zip.putNextEntry(new ZipEntry("paper/figs/plot.png"));zip.write(png.toByteArray());zip.closeEntry();
    zip.putNextEntry(new ZipEntry("paper/figs/sub/diagram.pdf"));zip.write(vector.toByteArray());zip.closeEntry();
   }
   File project=new File(dir,"project"),main=ProjectArchive.extract(new ByteArrayInputStream(archive.toByteArray()),project);
   assertArrayEquals(png.toByteArray(),Files.readAllBytes(new File(project,"paper/figs/plot.png").toPath()));
   assertArrayEquals(vector.toByteArray(),Files.readAllBytes(new File(project,"paper/figs/sub/diagram.pdf").toPath()));
   File pdf=new File(dir,"compiled.pdf");compile(scenario,project,main,pdf);assertNotNull(renderHash(pdf));
  }
 }
 @Test public void missingFigureLogShowsSuppliedPaths() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> base=new AtomicReference<>();scenario.onActivity(a->base.set(a.getCacheDir()));
   File dir=new File(base.get(),"missing-figure-"+UUID.randomUUID());assertTrue(dir.mkdir());
   File main=new File(dir,"main.tex"),pdf=new File(dir,"out.pdf");
   Files.write(main.toPath(),"\\documentclass{article}\\usepackage{graphicx}\\begin{document}\\includegraphics{figs/missing.png}\\end{document}".getBytes(StandardCharsets.UTF_8));
   File figs=new File(dir,"figs");assertTrue(figs.mkdir());
   Files.write(new File(figs,"Actual.PNG").toPath(),new byte[]{1,2,3});
   AtomicReference<String> log=new AtomicReference<>();
   assertNull(runCompiler(scenario,dir,main,pdf,false,log));
   assertTrue(log.get(),log.get().contains("Leaf local file diagnostics"));
   assertTrue(log.get(),log.get().contains("figs/Actual.PNG"));
  }
 }
 @Test public void epsFigureConvertsAutomaticallyWithoutEditingProject() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> base=new AtomicReference<>();scenario.onActivity(a->base.set(a.getCacheDir()));
   File dir=new File(base.get(),"eps-"+UUID.randomUUID());assertTrue(dir.mkdir());
   File main=new File(dir,"main.tex"),pdf=new File(dir,"out.pdf");
   File figs=new File(dir,"figs");assertTrue(figs.mkdir());
   byte[] eps=("%!PS-Adobe-3.0 EPSF-3.0\n%%BoundingBox: 0 0 100 80\n%%EndComments\n1 0 0 setrgbcolor 10 10 80 60 rectfill\nshowpage\n%%EOF\n").getBytes(StandardCharsets.US_ASCII);
   File fig=new File(figs,"fig12.eps");Files.write(fig.toPath(),eps);
   Files.write(main.toPath(),"\\documentclass{article}\\usepackage{graphicx}\\graphicspath{{figs/}}\\begin{document}\\includegraphics[width=3cm]{fig12}\\end{document}".getBytes(StandardCharsets.UTF_8));
   AtomicReference<String> log=new AtomicReference<>();assertNotNull(runCompiler(scenario,dir,main,pdf,true,log));
   assertTrue(log.get(),log.get().contains("Converted figs/fig12.eps -> figs/fig12-eps-converted-to.pdf"));
   assertArrayEquals(eps,Files.readAllBytes(fig.toPath()));
   assertFalse(new File(figs,"fig12-eps-converted-to.pdf").exists());
   assertFalse(new File(figs,"fig12.pdf").exists());
   Files.write(main.toPath(),"\\documentclass{article}\\usepackage{graphicx,epstopdf}\\graphicspath{{figs/}}\\begin{document}\\includegraphics[width=3cm]{fig12.eps}\\end{document}".getBytes(StandardCharsets.UTF_8));
   compile(scenario,dir,main,pdf);
   assertArrayEquals(eps,Files.readAllBytes(fig.toPath()));
   assertNotNull(renderHash(pdf));
  }
 }
 @Test public void textCompanionFontFromPhysicalPhoneReport() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> base=new AtomicReference<>();scenario.onActivity(a->base.set(a.getCacheDir()));
   File dir=new File(base.get(),"ts1-font-"+UUID.randomUUID());assertTrue(dir.mkdir());
   File main=new File(dir,"main.tex"),pdf=new File(dir,"out.pdf");
   Files.write(main.toPath(),("\\documentclass{article}\n\\usepackage[T1]{fontenc}\\usepackage{textcomp}\n"+
    "\\begin{document}\\normalsize Text symbols: \\textdegree, \\textmu, \\textperthousand, \\textcopyright, \\textbullet.\n"+
    "{\\font\\leaf=tcrm1000 at 10pt\\leaf\\char176}\\end{document}").getBytes(StandardCharsets.UTF_8));
   AtomicReference<String> log=new AtomicReference<>();
   assertNotNull(runCompiler(scenario,dir,main,pdf,true,log));
   assertTrue("Scalable TS1 font not embedded: "+log.get(),log.get().replace("\r","").replace("\n","").contains("sfrm1000.pfb"));
   assertFalse(log.get(),log.get().contains("Font tcrm1000 at 600 not found"));
   assertNotNull(renderHash(pdf));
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
  return runCompiler(scenario,project,main,pdf,expected,null);
 }
 private static File runCompiler(ActivityScenario<MainActivity> scenario,File project,File main,File pdf,boolean expected,AtomicReference<String> capturedLog)throws Exception{
  CountDownLatch latch=new CountDownLatch(1);AtomicReference<File> output=new AtomicReference<>();AtomicReference<String> log=new AtomicReference<>();AtomicReference<LocalCompiler> engine=new AtomicReference<>();
  scenario.onActivity(a->{try{
   LocalCompiler c=new LocalCompiler(a,project,main,pdf,(file,message)->{output.set(file);log.set(message);latch.countDown();});
   engine.set(c);c.start();
  }catch(Exception e){log.set(e.toString());latch.countDown();}});
  if(!latch.await(195,TimeUnit.SECONDS)){scenario.onActivity(a->{if(engine.get()!=null)engine.get().cancel();});fail("Compiler did not finish");}
  if(capturedLog!=null)capturedLog.set(log.get());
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
