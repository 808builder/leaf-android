package app.leaf.editor;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;

/** Private, explicitly installed immutable TeX resources. No network access. */
final class RuntimePacks {
 static final String RUNTIME="texlive-2021-swiftlatex-20220220";
 // Trust only the catalog from the successful compatibility experiment.
 static final String TRUSTED="deadb5f1d54a088062a127a54753f22d9ed4a52112287fea972f3524cca2f424";
 private static final long MIB=1024L*1024;
 private static final long ARCHIVE_LIMIT=220*MIB, TOTAL_LIMIT=512*MIB, BLOB_LIMIT=32*MIB;
 private static final int METADATA_LIMIT=12*1024*1024, ENTRY_LIMIT=45000;
 private static final Object LOCK=new Object();
 private final File root;
 private final String trusted;
 RuntimePacks(File appFiles){this(appFiles,TRUSTED);}
 // Separate trust root used only by tests with synthetic fixtures.
 RuntimePacks(File appFiles,String trusted){
  if(!digestName(trusted))throw new IllegalArgumentException("Invalid trust root");
  this.root=new File(new File(appFiles,"tex-runtime-v1"),trusted);this.trusted=trusted;
 }
 private static boolean digestName(String s){return s!=null&&s.matches("[0-9a-f]{64}");}
 private static boolean aliasName(String s){return s.matches("[A-Za-z0-9_.+ -]{1,200}")&&!s.equals(".")&&!s.equals("..");}
 private static boolean ownerName(String s){return "runtime".equals(s)||"fonts".equals(s)||"fonts-extra".equals(s);}
 private static MessageDigest sha(){try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
 private static String hex(byte[] bytes){char[] alphabet="0123456789abcdef".toCharArray(),out=new char[bytes.length*2];for(int i=0;i<bytes.length;i++){int n=bytes[i]&255;out[2*i]=alphabet[n>>>4];out[2*i+1]=alphabet[n&15];}return new String(out);}
 private static String hash(byte[] data){return hex(sha().digest(data));}
 private static void require(boolean ok,String message)throws IOException{if(!ok)throw new IOException(message);}
 private static void mkdir(File f)throws IOException{require(f.isDirectory()||f.mkdirs(),"Cannot create runtime directory");}
 private static void remove(File f){File[] children=f.listFiles();if(children!=null)for(File child:children)remove(child);f.delete();}
 private static byte[] small(InputStream in,int max)throws IOException{
  try(InputStream input=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){
   byte[] buf=new byte[32768];int n;while((n=input.read(buf))!=-1){require(out.size()+n<=max,"Runtime metadata too large");out.write(buf,0,n);}return out.toByteArray();
  }
 }
 private static byte[] entry(ZipFile z,String name)throws IOException{
  ZipEntry e=z.getEntry(name);require(e!=null&&!e.isDirectory(),"Missing "+name);return small(z.getInputStream(e),METADATA_LIMIT);
 }
 private static final class Resource{
  final String digest,owner;final long size;
  Resource(String digest,String owner,long size){this.digest=digest;this.owner=owner;this.size=size;}
 }
 private static Map<String,Resource> catalog(byte[] data,String expected)throws Exception{
  require(hash(data).equals(expected),"Untrusted runtime catalog; use the matching Leaf pack");
  JSONObject c=new JSONObject(new String(data,StandardCharsets.UTF_8));
  require(c.getInt("schema")==1&&RUNTIME.equals(c.getString("runtime")),"Incompatible runtime version");
  JSONObject files=c.getJSONObject("files");require(files.length()>0&&files.length()<=ENTRY_LIMIT,"Invalid catalog size");
  Map<String,Resource> out=new HashMap<>();
  Iterator<String> names=files.keys();
  while(names.hasNext()){
   String name=names.next();JSONObject row=files.getJSONObject(name);
   String digest=row.getString("sha256"),owner=row.getString("pack");long size=row.getLong("size");
   require(aliasName(name)&&digestName(digest)&&ownerName(owner)&&size>=0&&size<=BLOB_LIMIT,"Invalid catalog resource");
   out.put(name,new Resource(digest,owner,size));
  }
  return Collections.unmodifiableMap(out);
 }
 boolean installed(String owner){return ownerName(owner)&&new File(root,owner+"/index.json").isFile();}
 boolean ready(){return installed("runtime")&&installed("fonts");}
 boolean enabled(){return ready()&&new File(root,"active").isFile();}
 String status(){return "Runtime pack: "+(installed("runtime")?"installed":"missing")+"\nFont pack: "+(installed("fonts")?"installed":"missing")+"\nExtended fonts: "+(installed("fonts-extra")?"installed":"not installed")+"\nIndividual optional resources: "+subsetBlobs().size()+"\nCompiler: "+(enabled()?"installed packs":"bundled runtime");}
 void setEnabled(boolean enabled)throws IOException{
  synchronized(LOCK){
   File marker=new File(root,"active");
   if(enabled){require(ready(),"Install both matching packs first");mkdir(root);Files.write(marker.toPath(),new byte[]{1});}
   else if(marker.exists())require(marker.delete(),"Cannot disable runtime");
  }
 }
 String install(InputStream source)throws Exception{return install(source,null);}
 String install(InputStream source,String requestedOwner)throws Exception{
  require(requestedOwner==null||ownerName(requestedOwner),"Invalid requested pack");
  synchronized(LOCK){
   mkdir(root);
   File staging=new File(root,"staging-"+UUID.randomUUID());mkdir(staging);
   try{
    File archive=new File(staging,"incoming.zip");
    try(OutputStream out=new BufferedOutputStream(new FileOutputStream(archive))){
     byte[] buf=new byte[65536];long total=0;int n;
     while((n=source.read(buf))!=-1){total+=n;require(total<=ARCHIVE_LIMIT,"Runtime archive exceeds size limit");out.write(buf,0,n);}
    }
    try(ZipFile z=new ZipFile(archive)){
     require(z.size()<=ENTRY_LIMIT,"Too many archive entries");
     JSONObject manifest=new JSONObject(new String(entry(z,"manifest.json"),StandardCharsets.UTF_8));
     if("resource-subset".equals(manifest.optString("kind")))return installSubset(z,manifest,requestedOwner,staging);
     byte[] index=entry(z,"index.json");
     Map<String,Resource> aliases=catalog(index,trusted);
     String owner=manifest.getString("pack");
     require(manifest.getInt("schema")==1&&ownerName(owner)&&trusted.equals(manifest.getString("catalog_sha256")),"Incompatible pack manifest");
     require(requestedOwner==null||requestedOwner.equals(owner),"Select "+requestedOwner+".zip, not "+owner+".zip");
     Map<String,Long> expected=new HashMap<>();
     for(Resource row:aliases.values())if(owner.equals(row.owner)){
      Long prev=expected.put(row.digest,row.size);require(prev==null||prev==row.size,"Inconsistent blob length");
     }
     JSONObject declared=manifest.getJSONObject("blobs");require(declared.length()==expected.size(),"Incomplete blob manifest");
     long total=0;
     for(Map.Entry<String,Long> row:expected.entrySet()){
      require(declared.has(row.getKey())&&declared.getLong(row.getKey())==row.getValue(),"Wrong blob declaration");
      total+=row.getValue();require(total<=TOTAL_LIMIT,"Runtime pack exceeds size limit");
     }
     Set<String> seen=new HashSet<>();Enumeration<? extends ZipEntry> es=z.entries();
     while(es.hasMoreElements()){
      ZipEntry e=es.nextElement();String name=e.getName();
      require(seen.add(name)&&!e.isDirectory(),"Duplicate or directory archive entry");
      boolean allowed=name.equals("index.json")||name.equals("manifest.json")||
        (name.startsWith("blobs/")&&expected.containsKey(name.substring(6)))||
        name.matches("notices/[A-Za-z0-9_.+-]{1,180}copyright\\.txt");
      require(allowed,"Unexpected runtime archive entry: "+name);
     }
     File dest=new File(root,owner);
     if(installed(owner))return owner+" pack already installed";
     require(!dest.exists(),"Incomplete installed pack; remove it before retrying");
     File unpack=new File(staging,"unpack"),blobs=new File(unpack,"blobs");mkdir(blobs);
     byte[] buf=new byte[65536];
     for(Map.Entry<String,Long> row:expected.entrySet()){
      String digest=row.getKey();long size=row.getValue();ZipEntry e=z.getEntry("blobs/"+digest);
      require(e!=null&&e.getSize()==size,"Missing or wrong-sized blob");
      MessageDigest md=sha();long count=0;
      try(InputStream in=z.getInputStream(e);OutputStream out=new BufferedOutputStream(new FileOutputStream(new File(blobs,digest)))){
       int n;while((n=in.read(buf))!=-1){count+=n;require(count<=size,"Oversized runtime resource");md.update(buf,0,n);out.write(buf,0,n);}
      }
      require(count==size&&digest.equals(hex(md.digest())),"Runtime resource checksum mismatch");
     }
     File notices=new File(unpack,"notices");mkdir(notices);long noticeBytes=0;
     for(String name:seen)if(name.startsWith("notices/")){
      byte[] data=small(z.getInputStream(z.getEntry(name)),1024*1024);
      noticeBytes+=data.length;require(noticeBytes<=16*MIB,"Too much license metadata");
      Files.write(new File(notices,name.substring(8)).toPath(),data);
     }
     Files.write(new File(unpack,"index.json").toPath(),index);
     Files.write(new File(unpack,"manifest.json").toPath(),entry(z,"manifest.json"));
     Files.move(unpack.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE);
     return owner+" pack installed";
    }
   }finally{remove(staging);}
  }
 }
 // A subset can install only bytes already authorized by the immutable
 // catalog. It cannot change a resource alias, a font map, or the format.
 private String installSubset(ZipFile z,JSONObject manifest,String requestedOwner,File staging)throws Exception{
  require(ready(),"Install both default packs before individual resources");
  require(manifest.getInt("schema")==1&&"fonts-extra".equals(manifest.getString("pack"))&&trusted.equals(manifest.getString("catalog_sha256")),"Incompatible resource package");
  require(requestedOwner==null||"fonts-extra".equals(requestedOwner),"Wrong package type");
  String label=manifest.getString("package");
  require(label.matches("[a-z0-9-]{1,120}"),"Invalid package name");
  byte[] index=small(new FileInputStream(new File(root,"runtime/index.json")),METADATA_LIMIT);
  Map<String,Resource> aliases=catalog(index,trusted);
  Map<String,Long> allowed=new HashMap<>();
  for(Resource r:aliases.values())if("fonts-extra".equals(r.owner))allowed.put(r.digest,r.size);
  JSONObject declared=manifest.getJSONObject("blobs");
  require(declared.length()>0&&declared.length()<=allowed.size(),"Invalid resource package size");
  TreeMap<String,Long> expected=new TreeMap<>();
  Iterator<String> keys=declared.keys();long total=0;
  while(keys.hasNext()){
   String digest=keys.next();long size=declared.getLong(digest);
   require(allowed.containsKey(digest)&&allowed.get(digest)==size,"Resource not authorized by catalog");
   total+=size;require(total<=TOTAL_LIMIT,"Resource package exceeds size limit");
   expected.put(digest,size);
  }
  Set<String> seen=new HashSet<>();Enumeration<? extends ZipEntry> es=z.entries();
  while(es.hasMoreElements()){
   ZipEntry e=es.nextElement();String name=e.getName();
   require(seen.add(name)&&!e.isDirectory(),"Duplicate or directory archive entry");
   require(name.equals("manifest.json")||(name.startsWith("blobs/")&&expected.containsKey(name.substring(6)))||
     name.matches("notices/[A-Za-z0-9_.+-]{1,180}copyright\\.txt"),"Unexpected resource package entry: "+name);
  }
  // All selected blobs are validated before publishing the immutable package directory.
  // Its identity is the sorted set of authorized content digests, not a supplied label.
  String id=hash(String.join("\n",expected.keySet()).getBytes(StandardCharsets.UTF_8));
  File subsets=new File(root,"subsets");mkdir(subsets);
  File dest=new File(subsets,id);
  if(dest.isDirectory())return label+" already installed";
  File unpack=new File(staging,"subset"),blobs=new File(unpack,"blobs");mkdir(blobs);
  byte[] buf=new byte[65536];
  for(Map.Entry<String,Long> row:expected.entrySet()){
   String digest=row.getKey();long size=row.getValue();ZipEntry e=z.getEntry("blobs/"+digest);
   require(e!=null&&e.getSize()==size,"Missing or wrong-sized resource blob");
   MessageDigest md=sha();long count=0;
   try(InputStream in=z.getInputStream(e);OutputStream out=new BufferedOutputStream(new FileOutputStream(new File(blobs,digest)))){
    int n;while((n=in.read(buf))!=-1){count+=n;require(count<=size,"Oversized resource blob");md.update(buf,0,n);out.write(buf,0,n);}
   }
   require(count==size&&digest.equals(hex(md.digest())),"Resource checksum mismatch");
  }
  File notices=new File(unpack,"notices");mkdir(notices);long noticeBytes=0;
  for(String name:seen)if(name.startsWith("notices/")){
   byte[] data=small(z.getInputStream(z.getEntry(name)),1024*1024);
   noticeBytes+=data.length;require(noticeBytes<=16*MIB,"Too much license metadata");
   Files.write(new File(notices,name.substring(8)).toPath(),data);
  }
  // Limit aggregate installed subset storage and duplicate-content abuse.
  // No overlapping blobs may be published in two subset directories.
  Map<String,File> existing=subsetBlobs();
  for(String digest:expected.keySet())require(!existing.containsKey(digest),"Package overlaps an installed resource package; use the full extension instead");
  Files.write(new File(unpack,"manifest.json").toPath(),entry(z,"manifest.json"));
  Files.move(unpack.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE);
  return label+" resource package installed";
 }
 private Map<String,File> subsetBlobs(){
  Map<String,File> result=new HashMap<>();
  File[] dirs=new File(root,"subsets").listFiles(File::isDirectory);
  if(dirs!=null)for(File dir:dirs){
   if(!digestName(dir.getName()))continue;
   File[] files=new File(dir,"blobs").listFiles(File::isFile);
   if(files!=null)for(File f:files)if(digestName(f.getName()))result.put(f.getName(),f);
  }
  return result;
 }
 Snapshot snapshot()throws Exception{
  synchronized(LOCK){
   if(!enabled())return null;
   byte[] bytes=small(new FileInputStream(new File(root,"runtime/index.json")),METADATA_LIMIT);
   require(hash(small(new FileInputStream(new File(root,"fonts/index.json")),METADATA_LIMIT)).equals(trusted),"Font catalog mismatch");
   return new Snapshot(root,catalog(bytes,trusted),installed("fonts-extra"),subsetBlobs());
  }
 }
 static final class Snapshot{
  final File root;final Map<String,Resource> aliases;final boolean extraFonts;final Map<String,File> subsets;
  Snapshot(File root,Map<String,Resource> aliases,boolean extraFonts,Map<String,File> subsets){this.root=root;this.aliases=aliases;this.extraFonts=extraFonts;this.subsets=Collections.unmodifiableMap(new HashMap<>(subsets));}
  String missingPack(String name){Resource r=aliases.get(name);return r!=null&&"fonts-extra".equals(r.owner)&&!extraFonts&&!subsets.containsKey(r.digest)?r.owner:null;}
  InputStream open(String name)throws IOException{
   Resource r=aliases.get(name);if(r==null||missingPack(name)!=null)throw new FileNotFoundException(name);
   File f="fonts-extra".equals(r.owner)&&!extraFonts?subsets.get(r.digest):new File(root,r.owner+"/blobs/"+r.digest);
   if(f==null||!f.isFile()||f.length()!=r.size)throw new FileNotFoundException("Missing installed runtime resource: "+name);
   return new FileInputStream(f);
  }
 }
}
