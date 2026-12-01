package app.leaf.editor;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.*;

final class SourceNavigation {
 static final int MAX_SOURCE=4*1024*1024, MAX_MATCHES=200;
 static final Pattern EDITABLE=Pattern.compile("(?i).*\\.(tex|bib|sty|cls|txt|bst|cfg|def)$");
 static final class Hit {
  final File file; final int line,column; final String snippet;
  Hit(File file,int line,int column,String snippet){this.file=file;this.line=line;this.column=column;this.snippet=snippet;}
 }
 static List<Hit> search(File root,String query,boolean ignoreCase)throws IOException{
  List<Hit> hits=new ArrayList<>();
  if(query==null||query.isEmpty())return hits;
  List<File> files=new ArrayList<>();collect(root,files);
  files.sort(Comparator.comparing(File::getPath));
  Pattern pattern=Pattern.compile(Pattern.quote(query),ignoreCase?Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE:0);
  long budget=32L*1024*1024;
  for(File file:files){
   if(file.length()>MAX_SOURCE||file.length()>budget)continue;
   budget-=file.length();
   try(BufferedReader reader=Files.newBufferedReader(file.toPath(),StandardCharsets.UTF_8)){
    String line;int number=0;
    while((line=reader.readLine())!=null){
     number++;Matcher m=pattern.matcher(line);
     while(m.find()){
      int start=Math.max(0,m.start()-40),end=Math.min(line.length(),m.end()+70);
      hits.add(new Hit(file,number,m.start(),line.substring(start,end).trim()));
      if(hits.size()>=MAX_MATCHES)return hits;
     }
    }
   }catch(java.nio.charset.CharacterCodingException ignored){}
  }
  return hits;
 }
 static void collect(File dir,List<File> result){
  File[] fs=dir.listFiles();if(fs==null)return;
  for(File f:fs){if(f.isDirectory())collect(f,result);else if(EDITABLE.matcher(f.getName()).matches())result.add(f);}
 }
 static int offset(CharSequence text,int line,int column){
  int i=0,n=1;
  while(i<text.length()&&n<Math.max(1,line)){if(text.charAt(i++)=='\n')n++;}
  int end=i;while(end<text.length()&&text.charAt(end)!='\n')end++;
  return i+Math.min(Math.max(0,column),end-i);
 }
 static final class Diagnostic {
  final File file;final int line;final String message;
  Diagnostic(File f,int line,String m){file=f;this.line=line;message=m;}
 }
 // Only resolve a file if TeX explicitly names it, or a single project source
 // could have generated the unqualified line report. Never infer a file from
 // parenthesis nesting in a TeX log.
 static List<Diagnostic> diagnostics(File project,File main,String log)throws IOException{
  List<Diagnostic> out=new ArrayList<>();List<File> files=new ArrayList<>();collect(project,files);
  Pattern named=Pattern.compile("^(.+?\\.(?:tex|sty|cls|bib|bst|cfg|def)):(\\d+):\\s*(.*)$",Pattern.CASE_INSENSITIVE);
  Pattern unqualified=Pattern.compile("^l\\.(\\d+)\\s*(.*)$");String message="";
  for(String raw:log.split("\\r?\\n")){
   String s=raw.trim();Matcher m=named.matcher(s);
   if(m.matches()){
    String name=m.group(1).replaceFirst("^\\./","");
    File match=null;
    for(File f:files){
     String relative=project.toPath().relativize(f.toPath()).toString();
     String fromMain=main.getParentFile().toPath().relativize(f.toPath()).toString();
     if(name.equals(relative)||name.equals(fromMain)||name.equals("/work/"+relative)||name.equals("/work/"+fromMain)){
      if(match!=null&&!match.equals(f)){match=null;break;}match=f;
     }
    }
    int line=parseLine(m.group(2));if(line>0)out.add(new Diagnostic(match,line,m.group(3)));
   }else if(s.startsWith("!"))message=s.substring(1).trim();
   else{
    Matcher n=unqualified.matcher(s);
    if(n.matches()){
     int line=parseLine(n.group(1));if(line>0)out.add(new Diagnostic(null,line,message.isEmpty()?n.group(2):message+" — "+n.group(2)));
    }
   }
   if(out.size()>=100)break;
  }
  return out;
 }
 private static int parseLine(String s){try{return Integer.parseInt(s);}catch(NumberFormatException e){return -1;}}
}
