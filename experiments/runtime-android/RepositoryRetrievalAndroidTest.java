package app.leaf.editor;
import android.content.Context;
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
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.*;

@RunWith(AndroidJUnit4.class)
public class RepositoryRetrievalAndroidTest {
 @Test public void importedPacksCompileWithoutBundledTexTree()throws Exception{
  Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();
  Context tests=InstrumentationRegistry.getInstrumentation().getContext();
  RuntimePacks store=new RuntimePacks(app.getFilesDir());
  assertFalse("This must be a clean test install",store.enabled());
  String[] bundled=app.getAssets().list("compiler/texlive");assertTrue("Test build must not contain a TeX tree",bundled==null||bundled.length==0);
  // A random ZIP must fail without publishing a pack.
  ByteArrayOutputStream invalid=new ByteArrayOutputStream();
  try(ZipOutputStream zip=new ZipOutputStream(invalid)){
   zip.putNextEntry(new ZipEntry("../outside"));zip.write(1);zip.closeEntry();
  }
  try{store.install(new ByteArrayInputStream(invalid.toByteArray()));fail("Untrusted archive accepted");}catch(IOException expected){}
  assertFalse(store.ready());
  try(InputStream in=tests.getAssets().open("runtime.zip")){assertTrue(store.install(in).contains("installed"));}
  assertTrue(store.installed("runtime"));assertFalse(store.ready());
  try{store.setEnabled(true);fail("Incomplete catalog activated");}catch(IOException expected){}
  try(InputStream in=tests.getAssets().open("fonts.zip")){assertTrue(store.install(in).contains("installed"));}
  assertTrue(store.ready());store.setEnabled(true);
  assertNotNull(store.snapshot());
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   File project=new File(app.getCacheDir(),"pack-test-"+UUID.randomUUID());assertTrue(project.mkdir());
   File main=new File(project,"main.tex"),pdf=new File(project,"output.pdf");
   Files.write(main.toPath(),("\\documentclass{article}\\usepackage[T1]{fontenc}\\usepackage{textcomp,amsmath,tikz}\\begin{document}"+
     "Test \\textdegree, \\textmu, \\textperthousand. {\\font\\leaf=tcrm1000 at 10pt\\leaf\\char176}"+
     "\\[x^2=1\\]\\begin{tikzpicture}\\draw (0,0)--(1,1);\\end{tikzpicture}\\end{document}").getBytes(StandardCharsets.UTF_8));
   compile(scenario,project,main,pdf,true);
   Files.write(main.toPath(),("\\documentclass{beamer}\\usetheme{Madrid}\\begin{document}\\begin{frame}{Test}"+
    "A presentation with $x^2$.\\end{frame}\\end{document}").getBytes(StandardCharsets.UTF_8));
   compile(scenario,project,main,pdf,false);
   Files.write(main.toPath(),("\\documentclass{article}\\usepackage[T1]{fontenc}\\usepackage[english,french,ngerman]{babel}"+
    "\\begin{document}\\selectlanguage{french}Bonjour.\\selectlanguage{ngerman}Guten Tag.\\end{document}").getBytes(StandardCharsets.UTF_8));
   compile(scenario,project,main,pdf,false);
   assertFalse(store.installed("fonts-extra"));
   Files.write(main.toPath(),("\\documentclass{article}\\usepackage[T1]{fontenc}\\usepackage{lmodern}\\begin{document}Latin Modern text and $x^2$.\\end{document}").getBytes(StandardCharsets.UTF_8));
   CountDownLatch failed=new CountDownLatch(1);AtomicReference<File> bad=new AtomicReference<>();AtomicReference<String> why=new AtomicReference<>();AtomicReference<LocalCompiler> engine=new AtomicReference<>();
   scenario.onActivity(a->{try{LocalCompiler job=new LocalCompiler(a,project,main,pdf,(file,message)->{bad.set(file);why.set(message);failed.countDown();});engine.set(job);job.start();}
    catch(Exception e){why.set(e.toString());failed.countDown();}});
   assertTrue("Optional font test timed out",failed.await(195,TimeUnit.SECONDS));
   assertNull("Latin Modern should need its package",bad.get());
   assertTrue(why.get(),why.get()!=null&&why.get().contains("Optional font resources requested"));
   assertTrue(engine.get().missingPacks().toString(),engine.get().missingPacks().containsKey("fonts-extra"));
   assertTrue(engine.get().missingPacks().toString(),engine.get().missingPacks().get("fonts-extra").contains("lmodern.sty"));
   try(InputStream in=tests.getAssets().open("fonts.zip")){
    try{store.install(in,"fonts-extra");fail("Wrong pack accepted");}catch(IOException expected){}
   }
   assertFalse(store.installed("fonts-extra"));
   byte[] unchanged=Files.readAllBytes(main.toPath());
   PackageRepository repository=PackageRepository.load(app);
   java.util.List<PackageRepository.Package> plan=repository.plan(engine.get().missingPacks().get("fonts-extra"));
   assertEquals("lm",PackageRepository.names(plan));
   assertTrue(PackageRepository.bytes(plan)<20L*1024*1024);
   try{PackageRepository.https("http://example.com/");fail("HTTP accepted");}catch(IOException expected){}
   try{PackageRepository.https("https://user:password@example.com/");fail("Credentials accepted");}catch(IOException expected){}
   try{repository.install(plan,path->new ByteArrayInputStream(new byte[]{1,2,3}),store,app.getCacheDir());fail("Corrupted download accepted");}catch(IOException expected){}
   assertNotNull(store.snapshot().missingPack("lmodern.sty"));
   // Same transport contract as HTTPS, deterministic local assets in CI.
   repository.install(plan,path->tests.getAssets().open(path),store,app.getCacheDir());
   assertArrayEquals(unchanged,Files.readAllBytes(main.toPath()));
   assertFalse("Full optional extension must remain absent",store.installed("fonts-extra"));
   assertNull(store.snapshot().missingPack("lmodern.sty"));
   try(InputStream in=store.snapshot().open("lmodern.sty")){assertTrue(in.read()>=0);}
   repository.install(plan,path->tests.getAssets().open(path),store,app.getCacheDir());
   assertTrue(store.enabled());
   compile(scenario,project,main,pdf,false);
  }finally{store.setEnabled(false);}
  assertNull(store.snapshot());assertTrue(store.ready());
 }
 private static void compile(ActivityScenario<MainActivity> scenario,File project,File main,File pdf,boolean font)throws Exception{
  CountDownLatch latch=new CountDownLatch(1);AtomicReference<File> result=new AtomicReference<>();AtomicReference<String> log=new AtomicReference<>();
  scenario.onActivity(a->{try{new LocalCompiler(a,project,main,pdf,(file,message)->{result.set(file);log.set(message);latch.countDown();}).start();}
   catch(Exception e){log.set(e.toString());latch.countDown();}});
  assertTrue("Compilation timed out",latch.await(195,TimeUnit.SECONDS));
  assertNotNull(log.get(),result.get());
  assertTrue(log.get(),log.get().contains("Runtime: installed packs"));
  if(font)assertTrue(log.get(),log.get().replace("\r","").replace("\n","").contains("sfrm1000.pfb"));
  assertTrue(pdf.length()>100);
 }
}
