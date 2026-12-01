package app.leaf.editor;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RunWith(AndroidJUnit4.class)
public class ProjectRoundTripTest {
 private File folder(){File f=new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir(),"roundtrip-"+UUID.randomUUID());assertTrue(f.mkdir());return f;}
 @Test public void preservesExactSourcesAndAssets()throws Exception{
  File root=folder(),project=new File(root,"project");assertTrue(project.mkdir());
  File main=new File(project,"main.tex");
  String text="\\documentclass{article}\r\n\\begin{document}\r\nCafé, λ, $x^2$.\r\n\\end{document}\r\n";
  SourceStorage.write(main,text);assertEquals(text,SourceStorage.read(main));
  byte[] image={0,1,2,(byte)255};ProjectFiles.add(project,"figures/raw.bin",new ByteArrayInputStream(image));
  Files.write(new File(project,".leaf-save-leftover").toPath(),new byte[]{99});
  ByteArrayOutputStream archive=new ByteArrayOutputStream();ProjectArchive.export(project,archive);
  File restored=new File(root,"restored");File result=ProjectArchive.extract(new ByteArrayInputStream(archive.toByteArray()),restored);
  assertArrayEquals(Files.readAllBytes(main.toPath()),Files.readAllBytes(result.toPath()));
  assertArrayEquals(image,Files.readAllBytes(new File(restored,"figures/raw.bin").toPath()));
  assertFalse(new File(restored,".leaf-save-leftover").exists());
 }
 @Test public void rejectsInvalidEncodingWithoutLosingOriginal()throws Exception{
  File root=folder(),file=new File(root,"main.tex");byte[] invalid={(byte)0xff,65};Files.write(file.toPath(),invalid);
  try{SourceStorage.read(file);fail("Invalid UTF-8 accepted");}catch(IOException expected){}
  assertArrayEquals(invalid,Files.readAllBytes(file.toPath()));
  try{SourceStorage.write(file,"\uD800");fail("Unpaired surrogate accepted");}catch(IOException expected){}
  assertArrayEquals(invalid,Files.readAllBytes(file.toPath()));
 }
}
