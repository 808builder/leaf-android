package app.leaf.editor;
import android.content.Context;
import java.io.*;

/** Self-contained release bootstrap, invoked off the UI thread. */
final class OfflineSetup {
 private static final Object LOCK=new Object();
 static boolean available(Context context){
  try(InputStream in=context.getAssets().open("offline/runtime.zip")){return true;}
  catch(IOException e){return false;}
 }
 static void prepare(Context context)throws Exception{
  synchronized(LOCK){
   RuntimePacks store=new RuntimePacks(context.getFilesDir());
   for(String owner:new String[]{"runtime","fonts"}){
    if(!store.installed(owner)){
     try(InputStream in=context.getAssets().open("offline/"+owner+".zip")){
      store.install(in,owner);
     }
    }
   }
   store.setEnabled(true);
  }
 }
 static PackageRepository.Source source(Context context){
  return path->{
   if(!path.matches("packages/[a-z0-9-]{1,120}\\.zip"))throw new IOException("Invalid bundled package path");
   return context.getAssets().open(path);
  };
 }
}
