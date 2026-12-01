package app.leaf.editor;
import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;
public class HostSmoke {
 static int checks;
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS: "+label);checks++;}
 interface Op {void run()throws IOException;}
 static void rejected(Op op,String label)throws Exception{try{op.run();throw new AssertionError("Accepted: "+label);}catch(IOException e){check(true,label);}}
 static byte[] zip(String path, byte[] data)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();try(ZipOutputStream z=new ZipOutputStream(b)){z.putNextEntry(new ZipEntry(path));z.write(data);z.closeEntry();}return b.toByteArray();}
 public static void main(String[] args)throws Exception{
 File root=Files.createTempDirectory("leaf-smoke").toFile();try{
 File project=new File(root,"project");project.mkdir();File main=new File(project,"main.tex");String text="\\documentclass{article}\r\nCafé λ 😀\r\n";
 SourceStorage.write(main,text);check(SourceStorage.read(main).equals(text),"UTF-8/CRLF round trip");byte[] old=Files.readAllBytes(main.toPath());
 rejected(()->SourceStorage.write(main,"\ud800"),"unpaired surrogate rejected");check(Arrays.equals(old,Files.readAllBytes(main.toPath())),"invalid write leaves source unchanged");
 rejected(()->SourceStorage.write(main,"λ".repeat(SourceStorage.LIMIT)),"UTF-8 byte limit enforced");check(Arrays.equals(old,Files.readAllBytes(main.toPath())),"oversized write leaves source unchanged");
 File bad=new File(project,"bad.txt");Files.write(bad.toPath(),new byte[]{(byte)255});rejected(()->SourceStorage.read(bad),"invalid UTF-8 rejected");
 File figures=new File(project,"figures");figures.mkdir();byte[] binary=new byte[100000];new Random(4).nextBytes(binary);Files.write(new File(figures,"plot.bin").toPath(),binary);Files.write(new File(project,".leaf-save-remnant").toPath(),new byte[]{9});
 ByteArrayOutputStream out=new ByteArrayOutputStream();ProjectArchive.export(project,out);File imported=new File(root,"imported");File entry=ProjectArchive.extract(new ByteArrayInputStream(out.toByteArray()),imported);
 check(Arrays.equals(old,Files.readAllBytes(entry.toPath())),"ZIP source byte equality");check(Arrays.equals(binary,Files.readAllBytes(new File(imported,"figures/plot.bin").toPath())),"ZIP binary byte equality");check(!new File(imported,".leaf-save-remnant").exists(),"temporary save file excluded");
 for(String path:List.of("../escaped.tex","/absolute.tex","a/../main.tex","a\\main.tex","a//main.tex","bad/")){
 File dest=new File(root,"badzip");byte[] payload=zip(path,new byte[]{1});rejected(()->ProjectArchive.extract(new ByteArrayInputStream(payload),dest),"reject archive "+path);check(!dest.exists(),"failed import cleaned");}
 System.out.println("Total checks: "+checks);
 }finally{ProjectArchive.delete(root);}}
}
