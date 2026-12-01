package app.leaf.editor;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** A build-pinned repository index. Network transport is never called from TeX. */
final class PackageRepository {
 static final long MAX_BATCH=110L*1024*1024;
 static final int MAX_PACKAGES=12;
 interface Source { InputStream open(String path)throws IOException; }
 static final class Package {
  final String id,path,hash;final long bytes;
  Package(String id,String path,String hash,long bytes){this.id=id;this.path=path;this.hash=hash;this.bytes=bytes;}
 }
 private final Map<String,Package> packages=new TreeMap<>();
 private final Map<String,String> resources=new HashMap<>();
 private static void require(boolean b,String msg)throws IOException{if(!b)throw new IOException(msg);}
 static PackageRepository load(Context context)throws Exception{
  try(InputStream in=context.getAssets().open("repository.json")){
   return new PackageRepository(in);
  }
 }
 PackageRepository(InputStream in)throws Exception{
  ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
  while((n=in.read(buffer))!=-1){require(out.size()+n<=2*1024*1024,"Repository index too large");out.write(buffer,0,n);}
  JSONObject index=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
  require(index.getInt("schema")==1&&RuntimePacks.TRUSTED.equals(index.getString("catalog_sha256")),"Repository does not match installed runtime version");
  JSONObject rows=index.getJSONObject("packages");Iterator<String> ids=rows.keys();
  while(ids.hasNext()){
   String id=ids.next();JSONObject row=rows.getJSONObject(id);
   String path=row.getString("path"),hash=row.getString("sha256");long bytes=row.getLong("bytes");
   require(id.matches("[a-z0-9-]{1,120}")&&path.equals("packages/"+id+".zip")&&hash.matches("[a-f0-9]{64}")&&bytes>0&&bytes<=MAX_BATCH,"Invalid repository package");
   packages.put(id,new Package(id,path,hash,bytes));
  }
  JSONObject names=index.getJSONObject("resources");Iterator<String> aliases=names.keys();
  while(aliases.hasNext()){
   String name=aliases.next(),id=names.getString(name);
   require(packages.containsKey(id),"Unknown resource owner");resources.put(name,id);
  }
 }
 List<Package> plan(Collection<String> missing)throws IOException{
  TreeMap<String,Package> chosen=new TreeMap<>();long size=0;
  for(String name:missing){
   String id=resources.get(name);if(id==null||chosen.containsKey(id))continue;
   Package p=packages.get(id);chosen.put(id,p);size+=p.bytes;
   require(chosen.size()<=MAX_PACKAGES&&size<=MAX_BATCH,"Requested package batch exceeds limit");
  }
  return new ArrayList<>(chosen.values());
 }
 static long bytes(List<Package> plan){long size=0;for(Package p:plan)size+=p.bytes;return size;}
 static String names(List<Package> plan){List<String> names=new ArrayList<>();for(Package p:plan)names.add(p.id);return String.join(", ",names);}
 // HTTPS only, no credentials, no query/fragment, no redirects. Each request
 // contains a package archive path, never project files or the compiler log.
 static Source https(String base)throws Exception{
  URI uri=new URI(base.trim());
  require("https".equalsIgnoreCase(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null&&uri.getQuery()==null&&uri.getFragment()==null,"Enter an HTTPS repository directory URL without credentials or query parameters");
  String prefix=uri.toASCIIString();if(!prefix.endsWith("/"))prefix+="/";
  final String root=prefix;
  return path->{
   require(path.matches("packages/[a-z0-9-]{1,120}\\.zip"),"Invalid package path");
   HttpsURLConnection connection=(HttpsURLConnection)new URL(root+path).openConnection();
   connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(15000);connection.setReadTimeout(20000);
   connection.setRequestProperty("Accept-Encoding","identity");connection.setRequestMethod("GET");
   try{
    require(connection.getResponseCode()==200,"Repository returned HTTP "+connection.getResponseCode());
    InputStream in=connection.getInputStream();
    return new FilterInputStream(in){@Override public void close()throws IOException{try{super.close();}finally{connection.disconnect();}}};
   }catch(IOException e){connection.disconnect();throw e;}
  };
 }
 void install(List<Package> plan,Source source,RuntimePacks store,File cache)throws Exception{
  require(!plan.isEmpty()&&plan.size()<=MAX_PACKAGES&&bytes(plan)<=MAX_BATCH,"Invalid package plan");
  for(Package p:plan){
   require(packages.get(p.id)==p,"Package not selected from this repository");
   File tmp=File.createTempFile("leaf-repository-",".zip",cache);
   try{
    MessageDigest digest=MessageDigest.getInstance("SHA-256");
    long count=0;long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.MINUTES.toNanos(5);byte[] buf=new byte[65536];
    try(InputStream in=source.open(p.path);OutputStream out=new BufferedOutputStream(new FileOutputStream(tmp))){
     int n;while((n=in.read(buf))!=-1){
      count+=n;require(count<=p.bytes&&System.nanoTime()<deadline,"Package download exceeds size or time limit");
      digest.update(buf,0,n);out.write(buf,0,n);
     }
    }
    StringBuilder hex=new StringBuilder();for(byte x:digest.digest())hex.append(String.format(Locale.ROOT,"%02x",x&255));
    require(count==p.bytes&&hex.toString().equals(p.hash),"Package archive checksum mismatch");
    try(InputStream in=new FileInputStream(tmp)){store.install(in,"fonts-extra");}
   }finally{tmp.delete();}
  }
 }
}
