package app.leaf.biberprobe;
import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.File;
@RunWith(AndroidJUnit4.class)
public class BiberSandboxTest {
 @Test public void genuineBiberWithoutInternetPermission() throws Exception {
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
  assertTrue(BiberProbe.run(c,new File(c.getFilesDir(),"biber-fixture")).startsWith("PASS:"));
 }
}
