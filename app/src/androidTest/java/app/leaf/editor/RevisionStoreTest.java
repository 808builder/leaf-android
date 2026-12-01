package app.leaf.editor;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
@RunWith(AndroidJUnit4.class)
public class RevisionStoreTest {
 @Test public void checkpointsAreDistinctBoundedAndOutsideProject()throws Exception{
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   java.util.concurrent.atomic.AtomicReference<File> base=new java.util.concurrent.atomic.AtomicReference<>();
   scenario.onActivity(a->base.set(a.getCacheDir()));
   File sandbox=new File(base.get(),"history-test-"+UUID.randomUUID());assertTrue(sandbox.mkdir());
   File project=new File(sandbox,"project");assertTrue(project.mkdir());File source=new File(project,"main.tex");
   RevisionStore history=new RevisionStore(sandbox);
   for(int i=0;i<15;i++){Files.write(source.toPath(),("Revision "+i).getBytes(StandardCharsets.UTF_8));history.checkpoint("project","main.tex",source,true);Thread.sleep(5);}
   List<File> files=history.list("project","main.tex");assertEquals(12,files.size());
   assertEquals("Revision 14",new String(Files.readAllBytes(files.get(0).toPath()),StandardCharsets.UTF_8));
   history.checkpoint("project","main.tex",source,true);assertEquals(12,history.list("project","main.tex").size());
   assertFalse(files.get(0).toPath().startsWith(project.toPath()));assertTrue(history.list("other","main.tex").isEmpty());
  }
 }
}
