package app.leaf.editor;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.*;
@RunWith(AndroidJUnit4.class)
public class SourceNavigationTest {
 @Test public void searchAndDiagnosticLocations()throws Exception{
  File root=new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir(),"navigation-"+UUID.randomUUID());assertTrue(root.mkdir());
  File sub=new File(root,"sections");assertTrue(sub.mkdir());
  File main=new File(root,"main.tex"),child=new File(sub,"model.tex");
  Files.write(main.toPath(),"Intro\nModel".getBytes(StandardCharsets.UTF_8));
  Files.write(child.toPath(),"Equation\nThe model is linear.".getBytes(StandardCharsets.UTF_8));
  List<SourceNavigation.Hit> hits=SourceNavigation.search(root,"MODEL",true);
  assertEquals(2,hits.size());assertEquals(child,hits.get(1).file);assertEquals(2,hits.get(1).line);assertEquals(4,hits.get(1).column);
  assertEquals(13,SourceNavigation.offset("Equation\nThe model",2,4));
  List<SourceNavigation.Diagnostic> errors=SourceNavigation.diagnostics(root,main,"./sections/model.tex:2: Undefined control sequence.\n! Missing brace.\nl.8 abc");
  assertEquals(2,errors.size());assertEquals(child,errors.get(0).file);assertEquals(2,errors.get(0).line);assertNull(errors.get(1).file);assertEquals(8,errors.get(1).line);
 }
}
