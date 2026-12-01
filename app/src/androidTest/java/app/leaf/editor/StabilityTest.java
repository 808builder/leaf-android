package app.leaf.editor;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.util.UUID;
import java.util.zip.*;
@RunWith(AndroidJUnit4.class)
public class StabilityTest {
 @Test public void sourceEditMarksPdfStale(){
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   scenario.onActivity(a->{
    String key="stale:"+a.project.getName();
    a.getPreferences(0).edit().putBoolean(key,false).apply();
    a.editor.append("\n% Revision test");
    assertTrue(a.getPreferences(0).getBoolean(key,false));assertTrue(a.save());
    a.refreshStatus();
   });
  }
 }
 @Test public void invalidArchivePathsAreRejectedAndCleaned()throws Exception{
  File parent=InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir();
  for(String invalid:new String[]{"../escape.tex","/absolute.tex","sub/../main.tex","sub\\main.tex",String.join("/",java.util.Collections.nCopies(25,"a"))+"/main.tex"}){
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(ZipOutputStream zip=new ZipOutputStream(bytes)){zip.putNextEntry(new ZipEntry(invalid));zip.write(1);zip.closeEntry();}
   File dest=new File(parent,"archive-"+UUID.randomUUID());
   try{ProjectArchive.extract(new ByteArrayInputStream(bytes.toByteArray()),dest);fail("Accepted "+invalid);}catch(IOException expected){}
   assertFalse(dest.exists());
  }
 }
}
