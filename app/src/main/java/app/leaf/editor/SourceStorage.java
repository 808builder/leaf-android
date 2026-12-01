package app.leaf.editor;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;

final class SourceStorage {
 static final int LIMIT=4*1024*1024;
 static String read(File file)throws IOException{
  if(file.length()>LIMIT)throw new IOException("Source file exceeds the 4 MB editor limit");
  byte[] bytes=Files.readAllBytes(file.toPath());
  if(bytes.length>LIMIT)throw new IOException("Source file exceeds the 4 MB editor limit");
  try{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();}
  catch(CharacterCodingException e){throw new IOException("Source is not valid UTF-8. Convert its encoding before editing; original file is unchanged.",e);}
 }
 static void write(File file,String text)throws IOException{
  if(text.length()>LIMIT)throw new IOException("Source exceeds the 4 MB editor limit");
  ByteBuffer encoded;
  try{encoded=StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(text));}
  catch(CharacterCodingException e){throw new IOException("Invalid Unicode source; original file is unchanged",e);}
  if(encoded.remaining()>LIMIT)throw new IOException("Source exceeds the 4 MB editor limit");
  byte[] bytes=new byte[encoded.remaining()];encoded.get(bytes);
  File temporary=File.createTempFile(".leaf-save-",".tmp",file.getParentFile());
  try{
   try(FileOutputStream out=new FileOutputStream(temporary)){out.write(bytes);out.getFD().sync();}
   Files.move(temporary.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
  }finally{temporary.delete();}
 }
}
