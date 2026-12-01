package app.leaf.editor;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.*;

@RunWith(AndroidJUnit4.class)
public class UpstreamExtensionAndroidTest {
 @Test public void cleanInstallCompileAndRecoverOffline()throws Exception{
  Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();
  assertEquals(PackageManager.PERMISSION_DENIED,app.checkSelfPermission(android.Manifest.permission.INTERNET));
  assertTrue(OfflineSetup.available(app));
  RuntimePacks store=new RuntimePacks(app.getFilesDir());
  assertFalse("Run first on a clean install",store.ready());
  String text="\\documentclass{article}\\usepackage[T1]{fontenc}\\usepackage{lmodern}\\usepackage{epsf}\\usepackage{color}\\begin{document}Latin Modern and $x^2$.\\end{document}";
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   AtomicReference<File> source=new AtomicReference<>(),pdf=new AtomicReference<>();
   scenario.onActivity(a->{a.editor.setText(text);source.set(a.main);pdf.set(a.pdfFile());a.compileButton.performClick();});
   awaitSuccess(scenario,pdf.get(),420);
   assertTrue(store.enabled());
   assertFalse(store.installed("fonts-extra"));
   assertNull(store.snapshot().missingPack("lmodern.sty"));
   assertNull(store.snapshot().missingPack("epsf.sty"));
   try(InputStream in=store.snapshot().open("epsf.tex")){assertTrue(in.read()>=0);}
   try(InputStream in=store.snapshot().open("epsf.sty")){assertTrue(in.read()>=0);}
   assertEquals(text,new String(Files.readAllBytes(source.get().toPath()),StandardCharsets.UTF_8));
   scenario.onActivity(a->{assertTrue(a.compileLog.contains("Runtime: installed packs"));assertTrue(a.automaticRecoveries>=1);});
   // A second document exercises a different optional package.
   String second="\\documentclass{article}\\usepackage{mathpazo}\\begin{document}Palatino and $x^2$.\\end{document}";
   scenario.onActivity(a->{a.showEditor();a.editor.setText(second);a.compileButton.performClick();});
   awaitSuccess(scenario,pdf.get(),300);
   assertNull(store.snapshot().missingPack("uplr8a.pfb"));
   assertEquals(second,new String(Files.readAllBytes(source.get().toPath()),StandardCharsets.UTF_8));
   assertFalse(store.installed("fonts-extra"));
   // The user can close/reopen the app without reinstalling resources.
   scenario.recreate();
   scenario.onActivity(a->{a.showEditor();a.compileButton.performClick();});
   awaitSuccess(scenario,pdf.get(),220);
   scenario.onActivity(a->assertEquals(0,a.automaticRecoveries));
   // Real biblatex bibliography: do not count merely loading the .sty as support.
   Files.write(new File(source.get().getParentFile(),"leafrefs.bib").toPath(),
    "@article{leafref,author={Author, Alice},title={Bibliography Regression},journal={Journal of Testing},year={2020}}".getBytes(StandardCharsets.UTF_8));
   String bibtex="\\documentclass{article}\\usepackage[backend=bibtex,style=numeric]{biblatex}\\addbibresource{leafrefs.bib}\\begin{document}A citation \\cite{leafref}.\\printbibliography\\end{document}";
   scenario.onActivity(a->{a.showEditor();a.editor.setText(bibtex);a.compileButton.performClick();});
   awaitSuccess(scenario,pdf.get(),420);
   assertNull(store.snapshot().missingPack("biblatex.sty"));
   assertEquals(bibtex,new String(Files.readAllBytes(source.get().toPath()),StandardCharsets.UTF_8));
   scenario.onActivity(a->{
    String log=a.compileLog;
    assertFalse(log,log.matches("(?is).*Citation\\s+[^\\n]*undefined.*"));
    assertFalse(log,log.contains("There were undefined references"));
    assertFalse(log,log.contains("Empty bibliography"));
    assertFalse(log,log.contains("Please (re)run BibTeX"));
   });
   byte[] previous=Files.readAllBytes(pdf.get().toPath());
   // Default biblatex backend is Biber. A missing processor must not be reported
   // as a successful complete PDF, and must retain the last good output.
   String biber=bibtex.replace("backend=bibtex,","");
   scenario.onActivity(a->{a.showEditor();a.editor.setText(biber);a.compileButton.performClick();});
   long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(240);
   AtomicReference<String> failure=new AtomicReference<>();
   while(System.nanoTime()<until){
    scenario.onActivity(a->{if(a.compiler==null&&a.compileLog.contains("This document requires Biber"))failure.set(a.compileLog);});
    if(failure.get()!=null)break;
    Thread.sleep(500);
   }
   assertNotNull("Missing explicit unsupported-Biber diagnostic",failure.get());
   assertArrayEquals(previous,Files.readAllBytes(pdf.get().toPath()));

  }
 }
 static void awaitSuccess(ActivityScenario<MainActivity> scenario,File pdf,int seconds)throws Exception{
  long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);
  AtomicReference<String> state=new AtomicReference<>(),log=new AtomicReference<>();
  while(System.nanoTime()<deadline){
   scenario.onActivity(a->{state.set(a.status.getText().toString());log.set(a.compileLog);});
   if("Compilation successful".equals(state.get())){
    assertTrue(pdf.isFile());
    try(PdfRenderer renderer=new PdfRenderer(ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY))){assertTrue(renderer.getPageCount()>0);}
    return;
   }
   if(state.get()!=null&&(state.get().contains("setup failed")||state.get().contains("retrieval failed")))fail(state.get()+"\n"+log.get());
   Thread.sleep(500);
  }
  fail("Compilation did not succeed: "+state.get()+"\n"+log.get());
 }
}
