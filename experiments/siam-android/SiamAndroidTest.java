package app.leaf.editor;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.content.pm.PackageManager;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.*;

@RunWith(AndroidJUnit4.class)
public class SiamAndroidTest {
 @Test public void exactSiamClassImportsAndCompilesOffline() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> cache=new AtomicReference<>();
   scenario.onActivity(a->{
    assertEquals("app.leaf.editor.siamtest",a.getPackageName());
    assertEquals(PackageManager.PERMISSION_DENIED,a.checkSelfPermission(android.Manifest.permission.INTERNET));
    cache.set(a.getCacheDir());
   });
   File root=new File(cache.get(),"siam-"+UUID.randomUUID());assertTrue(root.mkdir());
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(ZipOutputStream zip=new ZipOutputStream(bytes)){
    zip.putNextEntry(new ZipEntry("paper/siamart250211.cls"));
    try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("siamart250211.cls")){
     byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)zip.write(buf,0,n);
    }
    zip.closeEntry();
    entry(zip,"paper/main.tex","\\documentclass[review]{siamart250211}\n\\usepackage{graphicx,textcomp,tikz,subcaption}\\graphicspath{{figs/}}\n\\title{Leaf compatibility test}\\author{Test Author}\n\\begin{document}\\maketitle\\begin{abstract}A synthetic test.\\end{abstract}\\input{sections/model}\\bibliographystyle{plain}\\bibliography{refs}\\end{document}");
    entry(zip,"paper/sections/model.tex","\\section{Test}\\begin{equation}\\label{eq:one}x^2=1\\end{equation}\\begin{lemma}\\label{lem:one}A test lemma.\\end{lemma}See \\cref{lem:one} and \\cref{eq:one}, and \\cite{example}.\\begin{figure}[ht]\\centering\\includegraphics[width=3cm]{fig12}\\caption{EPS test figure.}\\label{fig:eps}\\end{figure}See \\cref{fig:eps}. Text symbols: \\textdegree, \\textmu, \\textperthousand. {\\font\\leaf=tcrm1000 at 10pt\\leaf\\char176}");
    entry(zip,"paper/figs/fig12.eps","%!PS-Adobe-3.0 EPSF-3.0\n%%BoundingBox: 0 0 100 80\n%%EndComments\n0 0 1 setrgbcolor 10 10 80 60 rectfill\nshowpage\n%%EOF\n");
    entry(zip,"paper/refs.bib","@book{example,author={Example, A.},title={Mathematics},year={2022},publisher={Press}}");
   }
   File project=new File(root,"project"), main=ProjectArchive.extract(new ByteArrayInputStream(bytes.toByteArray()),project),pdf=new File(root,"result.pdf");
   CountDownLatch done=new CountDownLatch(1);AtomicReference<File> result=new AtomicReference<>();AtomicReference<String> log=new AtomicReference<>();AtomicReference<LocalCompiler> engine=new AtomicReference<>();
   scenario.onActivity(a->{try{
    LocalCompiler c=new LocalCompiler(a,project,main,pdf,(file,message)->{result.set(file);log.set(message);done.countDown();});
    engine.set(c);c.start();
   }catch(Exception e){log.set(e.toString());done.countDown();}});
   if(!done.await(195,TimeUnit.SECONDS)){scenario.onActivity(a->{if(engine.get()!=null)engine.get().cancel();});fail("SIAM compile timed out");}
   assertNotNull("SIAM log: "+log.get(),result.get());
   String messages=log.get();
   assertTrue(messages.contains("siamart250211"));
   assertTrue(messages,messages.replace("\r","").replace("\n","").contains("sfrm1000.pfb"));
   assertTrue(messages,messages.contains("Converted figs/fig12.eps -> figs/fig12-eps-converted-to.pdf"));
   assertTrue(new File(project,"paper/figs/fig12.eps").isFile());
   assertFalse(new File(project,"paper/figs/fig12-eps-converted-to.pdf").exists());
   assertFalse(messages,messages.contains("There were undefined references"));
   assertFalse(messages,messages.matches("(?is).*Citation\\s+[^\\n]*undefined.*"));
   assertFalse(messages,messages.matches("(?is).*Reference\\s+[^\\n]*undefined.*"));
   try(PdfRenderer renderer=new PdfRenderer(ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY))){assertTrue(renderer.getPageCount()>0);}
  }
 }
 private static void entry(ZipOutputStream zip,String path,String text)throws IOException{
  zip.putNextEntry(new ZipEntry(path));zip.write(text.getBytes(StandardCharsets.UTF_8));zip.closeEntry();
 }
}
