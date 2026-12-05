package app.leaf.biberprobe;
import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
public class MainActivity extends Activity {
 private TextView result;
 @Override public void onCreate(Bundle state){
  super.onCreate(state);
  LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setPadding(32,32,32,32);
  TextView title=new TextView(this);title.setTextSize(22);title.setText("Leaf • Offline Biber test");layout.addView(title);
  TextView description=new TextView(this);description.setText("Runs a bundled two-reference bibliography fixture locally. No Internet permission. This is a diagnostic, not the Leaf editor.");layout.addView(description);
  Button run=new Button(this);run.setText("Run bibliography test");layout.addView(run);
  Button copy=new Button(this);copy.setText("Copy result");layout.addView(copy);
  ScrollView scroll=new ScrollView(this);result=new TextView(this);result.setTextIsSelectable(true);result.setText("Ready");scroll.addView(result);layout.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(layout);
  copy.setOnClickListener(v->{android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cm.setPrimaryClip(android.content.ClipData.newPlainText("Leaf Biber test",result.getText()));});
  run.setOnClickListener(v->{run.setEnabled(false);result.setText("Running local test…");new Thread(()->{
   String message;File root=new File(getCacheDir(),"biber-test-"+java.util.UUID.randomUUID());
   try{message=BiberProbe.run(getApplicationContext(),root);}catch(Exception e){message="FAIL: "+android.os.Build.SUPPORTED_ABIS[0]+"\n"+e;}
   finally{delete(root);}
   final String report=message;runOnUiThread(()->{result.setText(report);run.setEnabled(true);});
  }).start();});
 }
 private static void delete(File f){if(java.nio.file.Files.isSymbolicLink(f.toPath())){f.delete();return;}File[] children=f.listFiles();if(children!=null)for(File child:children)delete(child);f.delete();}
}
