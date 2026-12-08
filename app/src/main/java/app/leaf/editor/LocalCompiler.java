package app.leaf.editor;
import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.webkit.*;
import android.net.Uri;
import android.util.Base64;
import java.io.*;
import java.util.*;
import org.json.*;

final class LocalCompiler {
 interface Callback { void done(File pdf,String log); }
 private static final String HOST="appassets.androidplatform.net";
 private final Activity activity;
 private final Handler handler=new Handler(Looper.getMainLooper());
 private final File project,output,temp;
 private File workingRoot;
 private final Callback callback;
 private final List<File> files=new ArrayList<>();
 private final String job;
 private final RuntimePacks.Snapshot runtime;
 private final Map<String,Set<String>> missingByPack=new TreeMap<>();
 private boolean texFailed;
 Map<String,List<String>> missingPacks(){
  Map<String,List<String>> result=new TreeMap<>();
  synchronized(missingByPack){if(texFailed)for(Map.Entry<String,Set<String>> e:missingByPack.entrySet())result.put(e.getKey(),new ArrayList<>(e.getValue()));}
  return result;
 }
 private NativePreviewCompiler nativePreview;
 private WebView web;
 private FileOutputStream stream;
 private long written;
 private volatile boolean stopped;
 private final Runnable timeout=()->complete(false,"Compilation timed out after 180 seconds.");

 LocalCompiler(Activity a,File project,File main,File output,Callback callback)throws Exception {
  this.activity=a;this.project=project;this.output=output;this.callback=callback;
  runtime=BuildConfig.NATIVE_PREVIEW?null:new RuntimePacks(a.getFilesDir()).snapshot();
  temp=new File(output.getParentFile(),"compile-"+UUID.randomUUID()+".tmp");
  collect(project);
  // Finder/ZIP metadata must not change the effective LaTeX working directory.
  files.removeIf(f->archiveMetadata(project.toPath().relativize(f.toPath()).toString()));
  workingRoot=project;
  // A ZIP often contains a single enclosing folder. Compile from that folder.
  File parent=main.getParentFile();
  if(parent!=null&&!parent.equals(project)&&files.stream().allMatch(f->f.toPath().startsWith(parent.toPath())))workingRoot=parent;
  JSONArray array=new JSONArray();
  long size=0;
  for(File f:files){
   size+=f.length();if(size>128L*1024*1024||files.size()>4096)throw new IOException("Project exceeds compiler limit");
   JSONObject entry=new JSONObject();entry.put("path",relative(f));entry.put("size",f.length());array.put(entry);
  }
  JSONObject data=new JSONObject();data.put("files",array);data.put("main",relative(main));job=data.toString();
 }
 static boolean archiveMetadata(String path){
  for(String part:path.split("/"))if(part.equals("__MACOSX")||part.equals(".DS_Store")||part.equals("Thumbs.db"))return true;
  return false;
 }
 private String figureDiagnostics(String log){
  if(log==null)log="";
  String lower=log.toLowerCase(Locale.ROOT);
  if(!lower.contains("not found")&&!lower.contains("cannot find")&&!lower.contains("unable to load")&&!lower.contains("unknown graphics extension"))return log;
  StringBuilder extra=new StringBuilder("\n\n--- Leaf local file diagnostics ---\nCompile directory: ");
  String dir=project.toPath().relativize(workingRoot.toPath()).toString();extra.append(dir.isEmpty()?"(project root)":dir).append("\nMain source: ").append(jobMain()).append("\nFiles supplied: ").append(files.size()).append("\nGraphics files supplied (compiler-relative, case-sensitive):\n");
  int count=0;
  for(File f:files)if(f.getName().matches("(?i).*\\.(pdf|png|jpe?g|eps|svg|tiff?|bmp|webp|mps)$")){
   if(count<100)extra.append("  ").append(relative(f)).append(" (").append(f.length()).append(" bytes)\n");count++;
  }
  if(count==0)extra.append("  (none)\n");else if(count>100)extra.append("  ... ").append(count-100).append(" more\n");
  extra.append("Check exact folder, filename case and extension. Offline pdfTeX supports PDF, PNG and JPEG directly; EPS/SVG may require conversion.\n");
  return log+extra;
 }
 private String jobMain(){try{return new JSONObject(job).optString("main");}catch(JSONException e){return "(unknown)";}}
 private String relative(File f){return workingRoot.toPath().relativize(f.toPath()).toString();}
 private void collect(File dir)throws IOException{
  File[] entries=dir.listFiles();if(entries==null)throw new IOException("Cannot read project directory");
  for(File f:entries){if(f.isDirectory())collect(f);else if(!f.getName().startsWith(".leaf-save-"))files.add(f);}
 }
 void start()throws IOException{
  if(BuildConfig.NATIVE_PREVIEW){
   nativePreview=new NativePreviewCompiler(activity.getApplicationContext(),workingRoot,jobMain(),new ArrayList<>(files));
   handler.postDelayed(timeout,180000);
   new Thread(()->{
    try{
     String log=nativePreview.run(temp);
     handler.post(()->complete(true,log));
    }catch(Exception e){handler.post(()->complete(false,"Leaf native preview: FAILED\n"+e.getMessage()));}
   },"LeafNativeCompiler").start();
   return;
  }
  stream=new FileOutputStream(temp);
  web=new WebView(activity);
  WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);
  s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
  s.setDomStorageEnabled(false);
  web.addJavascriptInterface(new Bridge(),"LeafCompiler");
  web.setWebViewClient(new WebViewClient(){
   @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){return true;}
   @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest req){
    Uri u=req.getUrl();
    if("https".equals(u.getScheme())&&HOST.equals(u.getHost())&&"GET".equals(req.getMethod())){
     String path=u.getPath();
     if(path!=null&&path.startsWith("/compiler/texlive/"))return packageFile(path);
     if(path!=null&&path.startsWith("/compiler/")){
      String file=path.substring("/compiler/".length());
      if(file.matches("[A-Za-z0-9_.-]+")&&!file.equals(".")&&!file.equals("..")){
       try{
        String mime=file.endsWith(".js")?"application/javascript":file.endsWith(".wasm")?"application/wasm":file.endsWith(".html")?"text/html":"application/octet-stream";
        Map<String,String> headers=new HashMap<>();
        headers.put("Content-Security-Policy","default-src 'none'; script-src 'self' 'wasm-unsafe-eval' 'unsafe-eval'; worker-src 'self'; connect-src 'self'");
        headers.put("X-Content-Type-Options","nosniff");
        return new WebResourceResponse(mime,file.endsWith(".js")||file.endsWith(".html")?"UTF-8":null,200,"OK",headers,activity.getAssets().open("compiler/"+file));
       }catch(IOException ignored){}
      }
     }
    }
    return new WebResourceResponse("text/plain","UTF-8",403,"Forbidden",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
   }
   @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail){complete(false,"Compiler WebView stopped.");return true;}
  });
  handler.postDelayed(timeout,180000);
  web.loadUrl("https://"+HOST+"/compiler/index.html");
 }
 private WebResourceResponse packageFile(String path){
  String[] parts=path.split("/");
  if(parts.length==6&&parts[3].equals("pdftex")&&parts[4].matches("[0-9]+")){
   String name=parts[5];
   if(name.matches("[A-Za-z0-9_.+ -]{1,200}")&&!name.equals(".")&&!name.equals("..")){
    String[] ext;
    switch(parts[4]){
     case "3":ext=new String[]{".tfm"};break;
     case "4":ext=new String[]{".afm"};break;
     case "6":ext=new String[]{".bib"};break;
     case "7":ext=new String[]{".bst"};break;
     case "10":ext=new String[]{".fmt"};break;
     case "11":ext=new String[]{".map"};break;
     case "26":ext=new String[]{".tex",".sty",".cls"};break;
     case "32":ext=new String[]{".pfb",".pfa"};break;
     case "33":ext=new String[]{".vf"};break;
     case "36":ext=new String[]{".ttf"};break;
     case "44":ext=new String[]{".enc"};break;
     case "47":ext=new String[]{".otf"};break;
     case "48":ext=new String[]{".cfg"};break;
     default:ext=new String[]{};
    }
    ArrayList<String> candidates=new ArrayList<>();
    if(!name.contains("."))for(String suffix:ext)candidates.add(name+suffix);
    candidates.add(name);
    if(name.contains("."))for(String suffix:ext)if(!name.endsWith(suffix))candidates.add(name+suffix);
    for(String candidate:candidates)try{
     InputStream stream=runtime==null?activity.getAssets().open("compiler/texlive/"+candidate):runtime.open(candidate);
     Map<String,String> headers=new HashMap<>();headers.put("fileid",candidate);headers.put("Cache-Control","no-store");
     return new WebResourceResponse("application/octet-stream",null,200,"OK",headers,stream);
    }catch(IOException ignored){
     String owner=runtime==null?null:runtime.missingPack(candidate);
     if(owner!=null)synchronized(missingByPack){
      Set<String> names=missingByPack.computeIfAbsent(owner,k->new TreeSet<>());
      if(names.size()<200)names.add(candidate);
     }
    }
   }
  }
  return new WebResourceResponse("text/plain","UTF-8",404,"Not Found",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
 }
 final class Bridge {
  @JavascriptInterface public String job(){return stopped?"{}":job;}
  @JavascriptInterface public String read(int index,int offset){
   if(stopped||index<0||index>=files.size()||offset<0)return "";
   try(RandomAccessFile f=new RandomAccessFile(files.get(index),"r")){
    if(offset>=f.length())return "";
    byte[] b=new byte[(int)Math.min(65536,f.length()-offset)];f.seek(offset);f.readFully(b);return Base64.encodeToString(b,Base64.NO_WRAP);
   }catch(IOException e){return "";}
  }
  @JavascriptInterface public synchronized boolean append(String b64){
   if(stopped||b64.length()>50000)return false;
   try{byte[] b=Base64.decode(b64,Base64.DEFAULT);if(written+b.length>64L*1024*1024)return false;stream.write(b);written+=b.length;return true;}catch(Exception e){return false;}
  }
  @JavascriptInterface public void finish(boolean ok,String log){handler.post(()->complete(ok,log));}
 }
 void cancel(){complete(false,"Compilation cancelled.");}
 private synchronized void complete(boolean ok,String log){
  if(stopped)return;stopped=true;handler.removeCallbacks(timeout);
  if(nativePreview!=null)nativePreview.cancel();
  if(web!=null){web.removeJavascriptInterface("LeafCompiler");web.stopLoading();web.destroy();web=null;}
  try{
   if(stream!=null)stream.close();
   if(ok){
    try(RandomAccessFile f=new RandomAccessFile(temp,"r")){byte[] signature=new byte[5];f.readFully(signature);if(!"%PDF-".equals(new String(signature,java.nio.charset.StandardCharsets.US_ASCII)))throw new IOException("Engine did not return a PDF");}
    // Validate with Android itself before replacing the last readable output.
    android.os.ParcelFileDescriptor fd=android.os.ParcelFileDescriptor.open(temp,android.os.ParcelFileDescriptor.MODE_READ_ONLY);
    android.graphics.pdf.PdfRenderer check;
    try{check=new android.graphics.pdf.PdfRenderer(fd);}catch(Exception e){fd.close();throw e;}
    try(android.graphics.pdf.PdfRenderer verified=check){if(verified.getPageCount()<1)throw new IOException("Compiled PDF contains no pages");}
    java.nio.file.Files.move(temp.toPath(),output.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);
   }
  }catch(Exception e){ok=false;log=e.toString();}
  synchronized(missingByPack){
   texFailed=!ok&&log!=null&&log.contains("Leaf compiler: FAILED");
   if(texFailed)for(Map.Entry<String,Set<String>> entry:missingByPack.entrySet()){
    log+="\n\nOptional font resources requested: "+String.join(", ",entry.getValue())+"\nInstall "+entry.getKey()+".zip from the matching runtime catalog and compile again.\n";
   }
  }
  temp.delete();callback.done(ok?output:null,(BuildConfig.NATIVE_BIBER?"Runtime: native Tectonic + Biber (experimental limited offline cache)\n":BuildConfig.NATIVE_PREVIEW?"Runtime: native Tectonic preview (limited offline cache)\n":runtime==null?"Runtime: bundled\n":"Runtime: installed packs\n")+(ok?log:figureDiagnostics(log)));
 }
}
