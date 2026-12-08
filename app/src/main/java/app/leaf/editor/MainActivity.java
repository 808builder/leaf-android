package app.leaf.editor;
import android.app.*;
import android.os.*;
import android.content.*;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.widget.*;
import android.view.*;
import android.graphics.Typeface;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
public class MainActivity extends Activity {
 EditText editor; TextView title,status; File project,source,main; boolean loading; LocalCompiler compiler; String compileLog=""; Button compileButton; PdfPane pdfPane; LinearLayout keys; LinearLayout bar; LinearLayout navigation; TextView filename; Button editorTab,pdfTab; boolean pdfMode;
 final int LIMIT=4*1024*1024;
 final Handler editHandler=new Handler(Looper.getMainLooper());
 boolean dirty=false;
 RevisionStore revisions;
 final Runnable autosave=()->{if(dirty&&compiler==null&&save())refreshStatus();};
 final Runnable recolor=()->SourceColors.apply(editor.getText());
 int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 @Override public void onCreate(Bundle b){super.onCreate(b);revisions=new RevisionStore(getFilesDir());
 LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(12),dp(8),dp(12),dp(8));root.setBackgroundColor(0xffe8efe7);
 root.setOnApplyWindowInsetsListener((v,i)->{
  v.setPadding(dp(12)+i.getSystemWindowInsetLeft(),dp(8)+i.getSystemWindowInsetTop(),dp(12)+i.getSystemWindowInsetRight(),dp(8)+i.getSystemWindowInsetBottom());return i.consumeSystemWindowInsets();});
 title=new TextView(this);title.setTextSize(22);title.setTypeface(Typeface.DEFAULT_BOLD);title.setTextColor(0xff20372b);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);root.addView(title);
 filename=new TextView(this);filename.setTextSize(12);filename.setTextColor(0xff52665a);filename.setSingleLine(true);filename.setEllipsize(android.text.TextUtils.TruncateAt.START);root.addView(filename);
 bar=new LinearLayout(this);root.addView(bar);
 button(bar,"Projects",()->library());button(bar,"Import",()->pick());button(bar,"Files",()->files());button(bar,"Export",()->export());button(bar,"Packs",()->packs());
 editor=new EditText(this);editor.setTypeface(Typeface.MONOSPACE);editor.setTextSize(15);editor.setGravity(Gravity.TOP);editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
 editor.setTypeface(Typeface.MONOSPACE);editor.setTextColor(0xff202b25);editor.setBackgroundColor(0xfffafbf8);editor.setPadding(dp(10),dp(10),dp(10),dp(10));
 editor.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
 root.addView(editor,new LinearLayout.LayoutParams(-1,0,1));
 editor.addTextChangedListener(new android.text.TextWatcher(){
  public void beforeTextChanged(CharSequence s,int start,int count,int after){}
  public void onTextChanged(CharSequence s,int start,int before,int count){}
  public void afterTextChanged(android.text.Editable e){
   if(loading)return;
   dirty=true;markPdfStale();editHandler.removeCallbacks(autosave);editHandler.postDelayed(autosave,700);
   editHandler.removeCallbacks(recolor);editHandler.postDelayed(recolor,180);
  }
 });
 navigation=new LinearLayout(this);root.addView(navigation);
 button(navigation,"Find",()->findText());button(navigation,"Search all",()->searchProject());button(navigation,"Outline",()->outline());button(navigation,"History",()->history());
 keys=new LinearLayout(this);root.addView(keys);for(String k:new String[]{"\\","{","}","$","_","^","&"})button(keys,k,()->{int a=Math.max(0,editor.getSelectionStart()),z=Math.max(0,editor.getSelectionEnd());editor.getText().replace(Math.min(a,z),Math.max(a,z),k);});
 pdfPane=new PdfPane(this);root.addView(pdfPane,new LinearLayout.LayoutParams(-1,0,1));pdfPane.setVisibility(View.GONE);
 LinearLayout tools=new LinearLayout(this);root.addView(tools);
 button(tools,"Editor",()->showEditor());editorTab=(Button)tools.getChildAt(0);button(tools,"PDF",()->showPdf());pdfTab=(Button)tools.getChildAt(1);button(tools,"Compile",()->compile());compileButton=(Button)tools.getChildAt(2);button(tools,"Log",()->showLog());
 compileButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff315a42));compileButton.setTextColor(0xffffffff);updateTabs();
 status=new TextView(this);status.setTextSize(12);status.setTextColor(0xff41564a);status.setMaxLines(2);root.addView(status);setContentView(root);
 try{String dir=getPreferences(0).getString("project","");project=new File(getFilesDir(),dir);String m=getPreferences(0).getString("main","");main=new File(project,m);if(dir.isEmpty()||!main.isFile())newExample();File last=new File(project,getPreferences(0).getString("last:"+project.getName(),relative(main)));open(last.isFile()?last:main);}catch(Exception e){error(e);}
 if(source!=null)refreshStatus();
 }
 void button(LinearLayout bar,String label,Runnable action){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(2),0,dp(2),0);b.setTextSize(12);b.setMinimumHeight(dp(44));bar.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->action.run());}
 void newExample()throws IOException{project=new File(getFilesDir(),"project-"+UUID.randomUUID());if(!project.mkdir())throw new IOException("Cannot create project");main=new File(project,"main.tex");Files.write(main.toPath(),"\\documentclass{article}\n\\begin{document}\nHello Leaf!\n\\end{document}\n".getBytes(StandardCharsets.UTF_8));getPreferences(0).edit().putString("name:"+project.getName(),"Example project").apply();remember();}
 void remember(){getPreferences(0).edit().putString("project",project.getName()).putString("main",relative(main)).putString("root:"+project.getName(),relative(main)).apply();}
 String relative(File f){return project.toPath().relativize(f.toPath()).toString();}
 void open(File f)throws IOException{String s=SourceStorage.read(f);editHandler.removeCallbacks(autosave);editHandler.removeCallbacks(recolor);source=f;loading=true;
 try{editor.setText(s);SourceColors.apply(editor.getText());dirty=false;}finally{loading=false;}
 editor.setSelection(Math.min(s.length(),Math.max(0,getPreferences(0).getInt("cursor:"+project.getName()+":"+relative(f),0))));title.setText(getPreferences(0).getString("name:"+project.getName(),"Leaf"));filename.setText(relative(f));getPreferences(0).edit().putString("last:"+project.getName(),relative(f)).apply();}
 boolean save(){editHandler.removeCallbacks(autosave);if(source==null||compiler!=null)return true;getPreferences(0).edit().putInt("cursor:"+project.getName()+":"+relative(source),Math.max(0,editor.getSelectionStart())).apply();if(!dirty)return true;try{try{revisions.checkpoint(project.getName(),relative(source),source,false);}catch(IOException e){android.util.Log.w("Leaf","Revision checkpoint unavailable",e);}SourceStorage.write(source,editor.getText().toString());dirty=false;return true;}catch(Exception e){error(e);return false;}}
 File pdfFile(){return new File(getFilesDir(),project.getName()+".pdf");}
 void updateTabs(){if(editorTab==null||pdfTab==null)return;editorTab.setSelected(!pdfMode);pdfTab.setSelected(pdfMode);editorTab.setText(pdfMode?"Editor":"✓ Editor");pdfTab.setText(pdfMode?"✓ PDF":"PDF");}
 void markPdfStale(){if(project!=null)getPreferences(0).edit().putBoolean("stale:"+project.getName(),true).apply();}
 void refreshStatus(){if(project==null)return;status.setText(!pdfFile().isFile()?"Saved locally • compile to typeset":getPreferences(0).getBoolean("stale:"+project.getName(),false)?"Saved locally • PDF is from an earlier revision":"Saved locally • PDF up to date");}
 void showEditor(){pdfPane.rememberPosition();pdfPane.setVisibility(View.GONE);editor.setVisibility(View.VISIBLE);keys.setVisibility(View.VISIBLE);navigation.setVisibility(View.VISIBLE);pdfMode=false;updateTabs();}
 void showPdf(){if(project==null||!pdfFile().isFile()){status.setText("Compile a document first.");return;}try{if(!save())return;editor.setVisibility(View.GONE);keys.setVisibility(View.GONE);navigation.setVisibility(View.GONE);pdfPane.setVisibility(View.VISIBLE);pdfMode=true;updateTabs();pdfPane.open(pdfFile());((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(editor.getWindowToken(),0);}catch(Exception e){showEditor();error(e);}}
 boolean importingPack;
 String requestedPack;
 File retryProject,retryMain;
 boolean destroying;
 int automaticRecoveries;
 void compile(){
  if(BuildConfig.NATIVE_BIBER&&compiler==null&&project!=null&&!getPreferences(0).getBoolean("native-biber-trusted:"+project.getName(),false)){
   final String trustKey="native-biber-trusted:"+project.getName();
   new AlertDialog.Builder(this).setTitle("Experimental native compiler").setMessage("Only compile projects you trust. This preview runs native code under Leaf’s app identity, not a separate isolated worker. Offline package coverage is limited.").setNegativeButton("Cancel",null).setPositiveButton("Trust this project and compile",(dialog,which)->{getPreferences(0).edit().putBoolean(trustKey,true).apply();compile();}).show();return;
  }
  if(!importingPack&&compiler==null)automaticRecoveries=0;
  compileAttempt();
 }
 void compileAttempt(){
  if(importingPack)return;
  if(compiler!=null){compiler.cancel();return;}
  if(project==null||!save())return;
  if(!BuildConfig.NATIVE_PREVIEW&&OfflineSetup.available(this)&&!new RuntimePacks(getFilesDir()).enabled()){
   prepareOfflineRuntime();return;
  }
  try{
   if(source!=null)try{revisions.checkpoint(project.getName(),relative(source),source,true);}catch(IOException e){android.util.Log.w("Leaf","Revision checkpoint unavailable",e);}
   editor.setEnabled(false);keys.setEnabled(false);for(int i=0;i<keys.getChildCount();i++)keys.getChildAt(i).setEnabled(false);
   for(int i=0;i<bar.getChildCount();i++)bar.getChildAt(i).setEnabled(false);
   compileButton.setText("Cancel");status.setText(BuildConfig.NATIVE_BIBER?"Compiling with native XeTeX + Biber…":BuildConfig.NATIVE_PREVIEW?"Compiling with experimental native XeTeX…":"Compiling locally…");
   compiler=new LocalCompiler(this,project,main,pdfFile(),(pdf,log)->{
    Map<String,List<String>> missing=compiler==null?Collections.emptyMap():compiler.missingPacks();
    compiler=null;compileLog=log;unlock();
    if(destroying||isFinishing())return;
    if(pdf!=null){getPreferences(0).edit().putBoolean("stale:"+project.getName(),false).apply();status.setText("Compilation successful");showPdf();}else {status.setText("Compilation failed • view Log. Previous PDF retained.");if(!missing.isEmpty()&&!recoverOffline(missing))offerMissingPack(missing);}
   });
   compiler.start();
  }catch(Exception e){if(compiler!=null)compiler.cancel();compiler=null;unlock();error(e);}
 }
 void prepareOfflineRuntime(){
  if(importingPack||compiler!=null)return;
  final File retry=project,retryRoot=main;
  final android.content.Context app=getApplicationContext();
  importingPack=true;compileButton.setEnabled(false);editor.setEnabled(false);
  for(int i=0;i<keys.getChildCount();i++)keys.getChildAt(i).setEnabled(false);
  for(int i=0;i<bar.getChildCount();i++)bar.getChildAt(i).setEnabled(false);
  status.setText("First-use setup • verifying offline LaTeX resources…");
  new Thread(()->{
   String failure=null;
   try{OfflineSetup.prepare(app);}catch(Exception e){failure=e.getMessage()==null?e.toString():e.getMessage();}
   final String message=failure;
   runOnUiThread(()->{
    if(destroying||isDestroyed())return;
    importingPack=false;compileButton.setEnabled(true);unlock();
    if(message==null&&retry.equals(project)&&retryRoot.equals(main)){compileAttempt();return;}
    status.setText(message==null?"Offline compiler ready":"Runtime setup failed");
    if(message!=null)new AlertDialog.Builder(this).setTitle("Offline setup failed")
      .setMessage(message+"\n\nCheck available storage and tap Compile to retry. Your project is unchanged.").setPositiveButton("OK",null).show();
   });
  },"leaf-offline-setup").start();
 }
 boolean recoverOffline(Map<String,List<String>> missing){
  if(!OfflineSetup.available(this)||automaticRecoveries>=4)return false;
  try{
   PackageRepository repo=PackageRepository.load(this);
   Set<String> names=new TreeSet<>();for(List<String> list:missing.values())names.addAll(list);
   List<PackageRepository.Package> plan=repo.plan(names);
   if(plan.isEmpty())return false;
   automaticRecoveries++;
   retrievePackages(repo,plan,OfflineSetup.source(getApplicationContext()),project,main);
   return true;
  }catch(Exception e){android.util.Log.w("Leaf","Bundled package recovery unavailable",e);return false;}
 }
 void unlock(){editor.setEnabled(true);keys.setEnabled(true);for(int i=0;i<keys.getChildCount();i++)keys.getChildAt(i).setEnabled(true);for(int i=0;i<bar.getChildCount();i++)bar.getChildAt(i).setEnabled(true);compileButton.setText("Compile");}
 @Override protected void onDestroy(){destroying=true;editHandler.removeCallbacks(autosave);editHandler.removeCallbacks(recolor);if(compiler!=null)compiler.cancel();pdfPane.dispose();super.onDestroy();}
 @Override protected void onPause(){save();pdfPane.rememberPosition();super.onPause();}
 void history(){
  if(compiler!=null||source==null||!save())return;showEditor();
  try{
   final File active=source;final String projectName=project.getName(),path=relative(active);
   List<File> list=revisions.list(projectName,path);
   if(list.isEmpty()){status.setText("No earlier revisions of this file yet");return;}
   String[] labels=list.stream().map(f->java.text.DateFormat.getDateTimeInstance().format(new Date(f.lastModified()))+" • "+f.length()+" bytes").toArray(String[]::new);
   new AlertDialog.Builder(this).setTitle("Local history · "+active.getName()).setItems(labels,(d,n)->{
    try{
     String old=new String(Files.readAllBytes(list.get(n).toPath()),StandardCharsets.UTF_8);
     ScrollView scroll=new ScrollView(this);TextView preview=new TextView(this);preview.setTypeface(Typeface.MONOSPACE);preview.setTextIsSelectable(true);preview.setPadding(dp(12),dp(12),dp(12),dp(12));preview.setText(old);scroll.addView(preview);
     new AlertDialog.Builder(this).setTitle("Preview revision").setView(scroll).setPositiveButton("Restore",(dialog,w)->{
      if(!active.equals(source)||!save())return;
      try{revisions.checkpoint(projectName,path,active,true);editor.setText(old);editor.setSelection(0);if(save())status.setText("Revision restored • compile to update PDF");}
      catch(IOException e){error(e);}
     }).setNegativeButton("Keep current",null).show();
    }catch(IOException e){error(e);}
   }).setPositiveButton("Close",null).show();
  }catch(IOException e){error(e);}
 }
 void searchProject(){
  if(compiler!=null||project==null||!save())return;
  final EditText query=new EditText(this);query.setSingleLine(true);query.setHint("Search all source files");
  new AlertDialog.Builder(this).setTitle("Project search").setView(query).setPositiveButton("Search",(d,w)->{
   String q=query.getText().toString();if(q.isEmpty())return;
   final File searchedProject=project;
   status.setText("Searching local files…");
   new Thread(()->{
    try{
     List<SourceNavigation.Hit> hits=SourceNavigation.search(searchedProject,q,true);
     runOnUiThread(()->{
      if(isFinishing()||isDestroyed()||!searchedProject.equals(project)||compiler!=null)return;
      if(hits.isEmpty()){status.setText("No project matches");return;}
      String[] labels=hits.stream().map(h->relative(h.file)+":"+h.line+"\n"+h.snippet).toArray(String[]::new);
      status.setText(hits.size()+(hits.size()==SourceNavigation.MAX_MATCHES?"+":"")+" matches");
      new AlertDialog.Builder(this).setTitle("Project matches").setItems(labels,(dialog,n)->{
       SourceNavigation.Hit h=hits.get(n);goToSource(h.file,h.line,h.column,q.length());
      }).setPositiveButton("Close",null).show();
     });
    }catch(IOException e){runOnUiThread(()->{if(!isDestroyed())error(e);});}
   },"leaf-project-search").start();
  }).setNegativeButton("Cancel",null).show();
 }
 void goToSource(File file,int line,int column,int length){
  if(compiler!=null||!save())return;
  try{
   showEditor();if(!file.equals(source))open(file);
   int offset=SourceNavigation.offset(editor.getText(),line,column);
   editor.requestFocus();editor.setSelection(offset,Math.min(editor.length(),offset+Math.max(0,length)));
   status.setText(relative(file)+" • line "+line);
  }catch(Exception e){error(e);}
 }
 void showLog(){
  final String contents=compileLog.isEmpty()?"No compilation yet":compileLog;
  ScrollView scroll=new ScrollView(this);TextView log=new TextView(this);log.setTextIsSelectable(true);log.setTypeface(Typeface.MONOSPACE);log.setPadding(dp(12),dp(8),dp(12),dp(8));log.setText(contents);scroll.addView(log);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Compilation log").setView(scroll).setNeutralButton("Error locations",(d,w)->showDiagnostics()).setNegativeButton("Copy log",null).setPositiveButton("Close",null).create();
  dialog.show();
  dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v->{
   android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
   clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Leaf compilation log",contents));
   status.setText("Compilation log copied");
   Toast.makeText(this,"Full log copied",Toast.LENGTH_SHORT).show();
  });
  if(contents.contains("Leaf compiler: FAILED"))scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
 }

 void showDiagnostics(){
  if(project==null||main==null||compiler!=null)return;
  try{
   List<SourceNavigation.Diagnostic> errors=SourceNavigation.diagnostics(project,main,compileLog);
   if(errors.isEmpty()){status.setText("No source line reported in the log");return;}
   String[] labels=errors.stream().map(e->(e.file==null?"File unspecified":relative(e.file))+":"+e.line+"\n"+e.message).toArray(String[]::new);
   new AlertDialog.Builder(this).setTitle("Reported error locations").setItems(labels,(d,n)->{
    SourceNavigation.Diagnostic e=errors.get(n);
    if(e.file!=null){goToSource(e.file,e.line,0,0);return;}
    List<File> choices=new ArrayList<>();SourceNavigation.collect(project,choices);choices.sort(Comparator.comparing(File::getPath));
    new AlertDialog.Builder(this).setTitle("TeX did not identify the file. Choose a source.").setItems(choices.stream().map(this::relative).toArray(String[]::new),(dialog,i)->goToSource(choices.get(i),e.line,0,0)).setNegativeButton("Cancel",null).show();
   }).setPositiveButton("Close",null).show();
  }catch(IOException e){error(e);}
 }
 void findText(){
  if(compiler!=null||source==null)return;showEditor();
  EditText field=new EditText(this);field.setSingleLine(true);field.setHint("Text or LaTeX command");
  new AlertDialog.Builder(this).setTitle("Find in "+source.getName()).setView(field).setPositiveButton("Find next",(d,w)->{
   String q=field.getText().toString();if(q.isEmpty())return;String text=editor.getText().toString();
   int i=text.indexOf(q,Math.max(0,editor.getSelectionEnd()));if(i<0)i=text.indexOf(q);
   if(i<0){status.setText("No match");return;}editor.requestFocus();editor.setSelection(i,i+q.length());status.setText("Match at character "+(i+1));
  }).setNegativeButton("Cancel",null).show();
 }
 void outline(){
  if(compiler!=null||source==null)return;showEditor();
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("\\\\(chapter|section|subsection|subsubsection)\\*?\\s*\\{([^{}\\n]{1,200})\\}").matcher(editor.getText());
  ArrayList<String> labels=new ArrayList<>();ArrayList<Integer> positions=new ArrayList<>();
  while(m.find()&&labels.size()<1000){labels.add(("subsection".equals(m.group(1))?"  ":"subsubsection".equals(m.group(1))?"    ":"")+m.group(2));positions.add(m.start());}
  if(labels.isEmpty()){status.setText("No sections in this source file");return;}
  new AlertDialog.Builder(this).setTitle("File outline").setItems(labels.toArray(new String[0]),(d,n)->{editor.requestFocus();editor.setSelection(positions.get(n));}).setPositiveButton("Close",null).show();
 }
 void error(Exception e){status.setText("Error: "+e.getMessage());}
 void library(){
  if(compiler!=null||!save())return;
  File[] dirs=getFilesDir().listFiles(f->f.isDirectory()&&f.getName().startsWith("project-"));
  ArrayList<File> projects=new ArrayList<>();ArrayList<File> roots=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();
  if(dirs!=null){Arrays.sort(dirs,Comparator.comparingLong(File::lastModified).reversed());
   for(File dir:dirs){String rootName=getPreferences(0).getString("root:"+dir.getName(),"");
    File candidate=rootName.isEmpty()?new File(dir,"main.tex"):new File(dir,rootName);
    if(dir.equals(project))candidate=main;
    if(!candidate.isFile())continue;
    projects.add(dir);roots.add(candidate);String label=getPreferences(0).getString("name:"+dir.getName(),candidate.getName());labels.add(label+(dir.equals(project)?" • current":""));
   }
  }
  new AlertDialog.Builder(this).setTitle("Local projects").setItems(labels.toArray(new String[0]),(d,n)->{
   try{switchProject(projects.get(n),roots.get(n));refreshStatus();}catch(Exception e){error(e);}
  }).setNeutralButton("New example",(d,w)->{try{pdfPane.close();showEditor();newExample();open(main);status.setText("New project");}catch(Exception e){error(e);}}).setPositiveButton("Close",null).show();
 }
 void switchProject(File dir,File root)throws IOException{
  File last=new File(dir,getPreferences(0).getString("last:"+dir.getName(),dir.toPath().relativize(root.toPath()).toString()));
  if(!last.isFile()||last.length()>LIMIT)last=root;
  if(last.length()>LIMIT)throw new IOException("Source file too large");
  File previousProject=project,previousMain=main,previousSource=source;
  project=dir;main=root;
  try{open(last);}catch(IOException|RuntimeException e){project=previousProject;main=previousMain;source=previousSource;throw e;}
  pdfPane.close();showEditor();remember();compileLog="";
 }
 void packs(){
  if(compiler!=null||importingPack)return;
  RuntimePacks store=new RuntimePacks(getFilesDir());
  if(OfflineSetup.available(this)){
   new AlertDialog.Builder(this).setTitle("Offline compiler").setMessage(store.status()+"\n\nDefault resources are prepared automatically on first compilation. Available optional packages are installed locally when requested. No network connection is required.").setPositiveButton("Close",null).show();return;
  }
  new AlertDialog.Builder(this).setTitle("Offline runtime packs")
   .setMessage(store.status()+"\n\nImport runtime.zip and fonts.zip from the matching Leaf build. Both are required before activation. If provided by this build, fonts-extra.zip or individual resource archives add extended fonts. The bundled compiler remains available in full builds.")
   .setPositiveButton("Import pack",(d,w)->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,5);})
   .setNeutralButton(store.enabled()?"Use bundled":"Use packs",(d,w)->{
    try{store.setEnabled(!store.enabled());status.setText(store.enabled()?"Installed runtime enabled":"Bundled runtime enabled");markPdfStale();}catch(Exception e){error(e);}
   }).setNegativeButton("Close",null).show();
 }
 void offerMissingPack(Map<String,List<String>> missing){
  String pack=missing.keySet().iterator().next();
  List<String> resources=missing.get(pack);
  String names=String.join(", ",resources.subList(0,Math.min(5,resources.size())));
  AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("Additional runtime resources requested")
   .setMessage("TeX requested optional resources:\n"+names+(resources.size()>5?" …":"")+
      "\n\nImport the matching pack or an individual resource archive, and Leaf will retry this project. This may not resolve other compilation errors.")
   .setPositiveButton("Import and retry",(d,w)->{
    requestedPack=pack;retryProject=project;retryMain=main;
    Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,6);
   }).setNegativeButton("Not now",null);
  try{
   PackageRepository repository=PackageRepository.load(this);
   List<PackageRepository.Package> plan=repository.plan(resources);
   if(!plan.isEmpty()&&!OfflineSetup.available(this)){
    dialog.setNeutralButton("Get packages",(d,w)->chooseRepository(repository,plan,project,main));
   }else dialog.setNeutralButton("View log",(d,w)->showLog());
  }catch(Exception unavailable){dialog.setNeutralButton("View log",(d,w)->showLog());}
  dialog.show();
 }
 void chooseRepository(PackageRepository repository,List<PackageRepository.Package> plan,File retry,File retryRoot){
  if(compiler!=null||importingPack)return;
  EditText address=new EditText(this);address.setSingleLine(true);address.setHint("https://your-repository.example/leaf/");
  address.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
  address.setText(getPreferences(0).getString("packageRepositoryUrl",""));
  new AlertDialog.Builder(this).setTitle("Retrieve "+PackageRepository.names(plan))
   .setMessage("Download "+android.text.format.Formatter.formatFileSize(this,PackageRepository.bytes(plan))+" from an HTTPS repository you trust. Only package archive names are requested. No project files are uploaded.")
   .setView(address).setPositiveButton("Review download",(d,w)->{
    try{
     String url=address.getText().toString().trim();
     PackageRepository.Source transport=PackageRepository.https(url);
     String host=new java.net.URI(url).getHost();
     new AlertDialog.Builder(this).setTitle("Download packages?")
      .setMessage("Source: "+host+"\nPackages: "+PackageRepository.names(plan)+"\nSize: "+android.text.format.Formatter.formatFileSize(this,PackageRepository.bytes(plan))+"\nLeaf verifies archive hashes before installing.")
      .setPositiveButton("Download and retry",(dd,ww)->{
       getPreferences(0).edit().putString("packageRepositoryUrl",url).apply();
       retrievePackages(repository,plan,transport,retry,retryRoot);
      }).setNegativeButton("Cancel",null).show();
    }catch(Exception e){error(e);}
   }).setNegativeButton("Cancel",null).show();
 }
 void retrievePackages(PackageRepository repository,List<PackageRepository.Package> plan,PackageRepository.Source transport,File retry,File retryRoot){
  if(compiler!=null||importingPack||!retry.equals(project)||!retryRoot.equals(main))return;
  importingPack=true;compileButton.setEnabled(false);editor.setEnabled(false);
  for(int i=0;i<keys.getChildCount();i++)keys.getChildAt(i).setEnabled(false);
  for(int i=0;i<bar.getChildCount();i++)bar.getChildAt(i).setEnabled(false);
  status.setText(OfflineSetup.available(this)?"Installing offline packages: "+PackageRepository.names(plan):"Downloading and verifying runtime packages…");
  RuntimePacks store=new RuntimePacks(getFilesDir());File cache=getCacheDir();
  new Thread(()->{
   String failure=null;
   try{repository.install(plan,transport,store,cache);}catch(Exception e){failure=e.getMessage()==null?e.toString():e.getMessage();}
   final String result=failure;
   runOnUiThread(()->{
    if(isDestroyed()||destroying)return;
    importingPack=false;compileButton.setEnabled(true);unlock();
    if(result==null&&store.enabled()&&retry.equals(project)&&retryRoot.equals(main)){compileAttempt();return;}
    status.setText(result==null?"Packages installed":"Package retrieval failed");
    if(result!=null)new AlertDialog.Builder(this).setTitle("Package retrieval failed").setMessage(result).setPositiveButton("OK",null).show();
   });
  },"leaf-repository-download").start();
 }
 void installPack(android.net.Uri uri,String expected,File retry,File retryRoot){
  if(compiler!=null||importingPack)return;
  importingPack=true;compileButton.setEnabled(false);editor.setEnabled(false);
  for(int i=0;i<keys.getChildCount();i++)keys.getChildAt(i).setEnabled(false);
  for(int i=0;i<bar.getChildCount();i++)bar.getChildAt(i).setEnabled(false);
  status.setText("Verifying and installing runtime pack…");
  final android.content.ContentResolver resolver=getApplicationContext().getContentResolver();
  final RuntimePacks store=new RuntimePacks(getFilesDir());
  new Thread(()->{
   String message;boolean success=false;
   try(InputStream in=resolver.openInputStream(uri)){
    if(in==null)throw new IOException("Cannot read runtime pack");
    message=store.install(in,expected)+(store.enabled()?" • runtime active":store.ready()?" • both packs ready; enable in Packs":" • import the other pack");
    success=true;
   }catch(Exception e){message="Pack installation failed: "+e.getMessage();}
   final String result=message;final boolean installed=success;
   runOnUiThread(()->{if(isDestroyed()||destroying)return;importingPack=false;compileButton.setEnabled(true);unlock();status.setText(result);
    if(installed&&expected!=null&&store.enabled()&&retry!=null&&retry.equals(project)&&retryRoot!=null&&retryRoot.equals(main)){
     compile();return;
    }
    new AlertDialog.Builder(this).setTitle("Runtime packs").setMessage(result).setPositiveButton("OK",null).show();
   });
  },"leaf-pack-import").start();
 }
 void pick(){if(compiler!=null||!save())return;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,1);}
 String name(android.net.Uri u){try(Cursor c=getContentResolver().query(u,null,null,null,null)){if(c!=null&&c.moveToFirst()){int idx=c.getColumnIndex(OpenableColumns.DISPLAY_NAME);if(idx>=0)return c.getString(idx);}}return "main.tex";}
 void files(){
  if(compiler!=null||!save()||project==null)return;
  ArrayList<File> list=new ArrayList<>();collect(project,list);
  list.removeIf(f->f.getName().startsWith(".leaf-save-"));
  list.sort(Comparator.comparing(File::getPath));
  String[] labels=list.stream().map(f->relative(f)+(SourceNavigation.EDITABLE.matcher(f.getName()).matches()?"":"  [asset · "+android.text.format.Formatter.formatFileSize(this,f.length())+"]")).toArray(String[]::new);
  new AlertDialog.Builder(this).setTitle("Project files ("+list.size()+")").setItems(labels,(d,n)->{
   File file=list.get(n);
   if(SourceNavigation.EDITABLE.matcher(file.getName()).matches()){try{open(file);showEditor();}catch(Exception e){error(e);}}
   else new AlertDialog.Builder(this).setTitle(file.getName()).setMessage("Project path: "+relative(file)+"\nSize: "+android.text.format.Formatter.formatFileSize(this,file.length())+"\n\nThis supporting file is stored in your project and supplied to the compiler. Binary files are not opened in the source editor.").setPositiveButton("Close",null).setNeutralButton("Copy path",(dd,w)->{
    android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Project path",relative(file)));
   }).show();
  }).setNeutralButton("Main document",(d,w)->chooseMain()).setPositiveButton("Add file",(d,w)->addFileMenu()).setNegativeButton("Close",null).show();
 }
 void addFileMenu(){
  if(compiler!=null||project==null||!save())return;
  new AlertDialog.Builder(this).setTitle("Add to project").setItems(new String[]{"Create LaTeX source","Import a file or figure"},(d,n)->{
   if(n==0)createSource();else{
    Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,4);
   }
  }).setNegativeButton("Cancel",null).show();
 }
 String suggestedPath(String name){File dir=main.getParentFile();return dir.equals(project)?name:relative(dir)+"/"+name;}
 void createSource(){
  EditText field=new EditText(this);field.setSingleLine(true);field.setText(suggestedPath("section.tex"));field.selectAll();
  new AlertDialog.Builder(this).setTitle("New project-relative source path").setView(field).setPositiveButton("Create",(d,w)->{
   try{
    String path=field.getText().toString().trim();
    if(!SourceNavigation.EDITABLE.matcher(path).matches())throw new IOException("Choose a supported source extension");
    File added=ProjectFiles.add(project,path,new ByteArrayInputStream(new byte[0]));open(added);showEditor();markPdfStale();status.setText("Created "+relative(added));
   }catch(Exception e){error(e);}
  }).setNegativeButton("Cancel",null).show();
 }
 void importAsset(android.net.Uri uri){
  final File destinationProject=project;
  String basename=name(uri);if(basename==null||basename.isEmpty())basename="figure";
  basename=new File(basename).getName();
  EditText field=new EditText(this);field.setSingleLine(true);field.setText(suggestedPath(basename));field.selectAll();
  new AlertDialog.Builder(this).setTitle("Import to project-relative path").setView(field).setPositiveButton("Import",(d,w)->{
   if(compiler!=null||!destinationProject.equals(project)||!save())return;
   try(InputStream in=getContentResolver().openInputStream(uri)){
    if(in==null)throw new IOException("Cannot read selected file");
    File added=ProjectFiles.add(project,field.getText().toString().trim(),in);
    markPdfStale();status.setText("Imported "+relative(added));
   }catch(Exception e){error(e);}
  }).setNegativeButton("Cancel",null).show();
 }
 void chooseMain(){
  if(compiler!=null||!save())return;
  ArrayList<File> candidates=new ArrayList<>();collect(project,candidates);
  candidates.removeIf(f->!f.getName().toLowerCase(Locale.ROOT).endsWith(".tex"));
  candidates.sort(Comparator.comparing(File::getPath));
  String[] labels=candidates.stream().map(this::relative).toArray(String[]::new);
  new AlertDialog.Builder(this).setTitle("Main document to compile").setSingleChoiceItems(labels,candidates.indexOf(main),(d,n)->{
   main=candidates.get(n);markPdfStale();remember();d.dismiss();status.setText("Main document: "+relative(main));
  }).setNegativeButton("Cancel",null).show();
 }
 void collect(File dir,List<File> out){File[] fs=dir.listFiles();if(fs!=null)for(File f:fs){if(f.isDirectory())collect(f,out);else out.add(f);}}
 void export(){
  if(compiler!=null||!save()||project==null)return;
  String[] options=pdfFile().isFile()?new String[]{"Source project (.zip)","Compiled PDF (.pdf)"}:new String[]{"Source project (.zip)"};
  new AlertDialog.Builder(this).setTitle("Export").setItems(options,(d,n)->{
   Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(n==0?"application/zip":"application/pdf");
   i.putExtra(Intent.EXTRA_TITLE,n==0?"leaf-project.zip":"leaf-document.pdf");startActivityForResult(i,n==0?2:3);
  }).show();
 }
 @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);
 if(r==6){
  String expected=requestedPack;File retry=retryProject,retryRoot=retryMain;requestedPack=null;retryProject=null;retryMain=null;
  if(c==RESULT_OK&&d!=null&&d.getData()!=null&&expected!=null)installPack(d.getData(),expected,retry,retryRoot);
  return;
 }
 if(c!=RESULT_OK||d==null||d.getData()==null)return;
 if(r==5){installPack(d.getData(),null,null,null);return;}
 File pendingImport=null;
 try{if(r==1){String n=name(d.getData());File next=new File(getFilesDir(),"project-"+UUID.randomUUID());pendingImport=next;File m;
 try(InputStream in=getContentResolver().openInputStream(d.getData())){if(in==null)throw new IOException("Cannot read document");if(n.toLowerCase(Locale.ROOT).endsWith(".zip"))m=ProjectArchive.extract(in,next);else{if(!n.toLowerCase(Locale.ROOT).endsWith(".tex"))throw new IOException("Select a .tex or .zip file");if(!next.mkdir())throw new IOException("Cannot create project");m=new File(next,"main.tex");ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buf=new byte[8192];int k;while((k=in.read(buf))!=-1){if(bytes.size()+k>LIMIT)throw new IOException("Source too large");bytes.write(buf,0,k);}Files.write(m.toPath(),bytes.toByteArray());}}
 if(m.length()>LIMIT)throw new IOException("Main source too large");getPreferences(0).edit().putString("name:"+next.getName(),n).apply();switchProject(next,m);pendingImport=null;ArrayList<File> imported=new ArrayList<>();collect(next,imported);long assets=imported.stream().filter(f->!SourceNavigation.EDITABLE.matcher(f.getName()).matches()).count();status.setText("Imported "+imported.size()+" files ("+assets+" supporting assets)");
 }else if(r==2){try(OutputStream out=getContentResolver().openOutputStream(d.getData())){if(out==null)throw new IOException("Cannot open export destination");ProjectArchive.export(project,out);}status.setText("Project exported");}
 else if(r==4){importAsset(d.getData());}
 else if(r==3){try(OutputStream out=getContentResolver().openOutputStream(d.getData())){if(out==null)throw new IOException("Cannot open export destination");Files.copy(pdfFile().toPath(),out);}status.setText("PDF exported");}
 }catch(Exception e){if(pendingImport!=null&&!pendingImport.equals(project))ProjectArchive.delete(pendingImport);error(e);}}
}
