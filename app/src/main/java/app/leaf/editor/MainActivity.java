package app.leaf.editor;
import android.app.*;import android.os.*;import android.content.*;import android.widget.*;import android.graphics.Typeface;import java.io.*;import java.nio.charset.StandardCharsets;
public class MainActivity extends Activity {
 EditText editor; File source;
 @Override public void onCreate(Bundle b){super.onCreate(b);source=new File(getFilesDir(),"main.tex");
 LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(20,40,20,20);root.setBackgroundColor(0xffe8efe7);
 TextView title=new TextView(this);title.setText("leaf.  /  main.tex");title.setTextSize(24);root.addView(title);
 Button open=new Button(this);open.setText("Import .tex");root.addView(open);open.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,1);});
 editor=new EditText(this);editor.setTypeface(Typeface.MONOSPACE);editor.setTextSize(15);editor.setGravity(48);editor.setInputType(131073);root.addView(editor,new LinearLayout.LayoutParams(-1,0,1));
 try{editor.setText(new String(java.nio.file.Files.readAllBytes(source.toPath()),StandardCharsets.UTF_8));}catch(Exception e){editor.setText("\\documentclass{article}\n\\begin{document}\nHello Leaf!\n\\end{document}");}
 Button save=new Button(this);save.setText("Save source");root.addView(save);save.setOnClickListener(v->save());
 TextView status=new TextView(this);status.setText("Compiler not integrated yet");root.addView(status);setContentView(root);}
 void save(){try{java.nio.file.Files.write(source.toPath(),editor.getText().toString().getBytes(StandardCharsets.UTF_8));}catch(Exception e){Toast.makeText(this,"Save failed",0).show();}}
 @Override protected void onPause(){save();super.onPause();}
 @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(r==1&&c==RESULT_OK&&d!=null){try(InputStream in=getContentResolver().openInputStream(d.getData());ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>4000000)throw new IOException("File too large");out.write(buf,0,n);}editor.setText(out.toString("UTF-8"));save();}catch(Exception e){Toast.makeText(this,"Import failed",0).show();}}}
}
