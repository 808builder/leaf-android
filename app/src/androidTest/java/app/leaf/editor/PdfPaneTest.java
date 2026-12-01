package app.leaf.editor;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import android.graphics.pdf.PdfDocument;
import android.graphics.Paint;
import java.io.*;
import java.util.UUID;
@RunWith(AndroidJUnit4.class)
public class PdfPaneTest {
 @Test public void openAndNavigateMultiPagePdf(){
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   scenario.onActivity(a->{
    File file=new File(a.getCacheDir(),"reader-"+UUID.randomUUID()+".pdf");
    PdfDocument doc=new PdfDocument();
    try{
     for(int i=1;i<=4;i++){
      PdfDocument.Page page=doc.startPage(new PdfDocument.PageInfo.Builder(595,842,i).create());
      page.getCanvas().drawText("Test page "+i,40,60,new Paint());doc.finishPage(page);
     }
     try(FileOutputStream out=new FileOutputStream(file)){doc.writeTo(out);}
    }catch(IOException e){throw new AssertionError(e);}finally{doc.close();}
    PdfPane pane=new PdfPane(a);
    try{
     pane.measure(android.view.View.MeasureSpec.makeMeasureSpec(500,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(600,android.view.View.MeasureSpec.EXACTLY));
     pane.layout(0,0,500,600);
     pane.open(file);assertEquals(4,pane.pageCount());
     pane.movePage(1);assertEquals(1,pane.currentPage());
     pane.rememberPosition();pane.close();pane.open(file);assertEquals(1,pane.currentPage());
    }catch(IOException e){throw new AssertionError(e);}finally{pane.dispose();file.delete();}
   });
  }
 }
}
