package app.leaf.editor;
import android.text.Editable;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.inputmethod.BaseInputConnection;
import java.util.regex.*;
final class SourceColors {
 private static final Pattern TOKENS=Pattern.compile("%[^\\n]*|\\\\(?:[A-Za-z@]+|[^\\s])|[{}$&_^]");
 private static final class SyntaxSpan extends ForegroundColorSpan {SyntaxSpan(int color){super(color);}}
 static void apply(Editable text){
  if(BaseInputConnection.getComposingSpanStart(text)>=0)return;
  for(SyntaxSpan span:text.getSpans(0,text.length(),SyntaxSpan.class))text.removeSpan(span);
  // Avoid thousands of UI spans for unusually large manuscripts.
  if(text.length()>180000)return;
  Matcher m=TOKENS.matcher(text);int count=0;
  while(m.find()&&count++<18000){
   // A percent following an odd number of backslashes is escaped.
   char first=text.charAt(m.start());
   int color=first=='%'?0xff6a776f:first=='\\'?0xff24634a:0xff895327;
   text.setSpan(new SyntaxSpan(color),m.start(),m.end(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
  }
 }
}
