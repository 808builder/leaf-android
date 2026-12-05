package app.leaf.biberprobe;
import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.Assume;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.File;
import java.util.Arrays;
@RunWith(AndroidJUnit4.class)
public class BiberPipelineTest {
 @Test public void compileFreshTexAndBibToPdfOffline()throws Exception{
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
  Assume.assumeTrue("Pipeline asset is only included in the dedicated build",Arrays.asList(c.getAssets().list("")).contains("pipeline-cache.zip"));
  String report=BiberProbe.run(c,new File(c.getFilesDir(),"pipeline-fixture"),true);
  android.util.Log.i("LeafBiberPipeline",report);
  assertTrue(report,report.contains("complete local TeX"));
 }
}
