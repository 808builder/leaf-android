package app.leaf.editor;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import android.text.style.ForegroundColorSpan;
import java.io.File;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class EditorWorkflowTest {
 @Test public void autosaveAndRestoreSourceAndCursor() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   final String source="\\documentclass{article}\n\\begin{document}\nLeaf editor test $x^2$.\n\\end{document}\n";
   AtomicReference<File> file=new AtomicReference<>();
   CountDownLatch saved=new CountDownLatch(1);
   scenario.onActivity(a->{
    a.editor.setText(source);a.editor.setSelection(20);file.set(a.source);
    a.editHandler.postDelayed(saved::countDown,1400);
   });
   assertTrue("Autosave delay exceeded",saved.await(10,TimeUnit.SECONDS));
   assertEquals(source,new String(Files.readAllBytes(file.get().toPath()),StandardCharsets.UTF_8));
   scenario.onActivity(a->assertTrue(a.editor.getText().getSpans(0,a.editor.length(),ForegroundColorSpan.class).length>0));
   scenario.recreate();
   scenario.onActivity(a->{
    assertEquals(source,a.editor.getText().toString());
    assertEquals(20,a.editor.getSelectionStart());
    assertEquals(file.get(),a.source);
   });
  }
 }
}
