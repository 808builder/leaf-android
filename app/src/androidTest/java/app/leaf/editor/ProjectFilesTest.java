package app.leaf.editor;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.Files;
import java.util.UUID;
@RunWith(AndroidJUnit4.class)
public class ProjectFilesTest {
 @Test public void addAndRejectOverwriteAndTraversal()throws Exception{
  File root=new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir(),"files-"+UUID.randomUUID());assertTrue(root.mkdir());
  byte[] original={0,1,2,3};
  File f=ProjectFiles.add(root,"figures/plot.png",new ByteArrayInputStream(original));assertArrayEquals(original,Files.readAllBytes(f.toPath()));
  for(String invalid:new String[]{"figures/plot.png","../escape.tex","/absolute.tex","x/../escape.tex",".hidden"}){
   try{ProjectFiles.add(root,invalid,new ByteArrayInputStream(new byte[]{9}));fail("Accepted "+invalid);}catch(IOException expected){}
  }
  assertArrayEquals(original,Files.readAllBytes(f.toPath()));assertFalse(new File(root.getParentFile(),"escape.tex").exists());
 }
}
