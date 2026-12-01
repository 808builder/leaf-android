package app.leaf.editor;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.view.*;
import android.widget.*;
import java.io.*;
final class PdfPane extends LinearLayout {
 private PdfRenderer renderer;
 private File current;
 private int page=0;
 private float zoom=1;
 private final ImageView image;
 private final TextView label;
 private final ScrollView vertical;
 private final HorizontalScrollView horizontal;
 PdfPane(Context c){
  super(c);setOrientation(VERTICAL);
  LinearLayout controls=new LinearLayout(c);addView(controls);
  control(controls,"‹",()->{if(renderer!=null&&page>0){page--;render();}});
  label=new TextView(c);label.setGravity(Gravity.CENTER);controls.addView(label,new LayoutParams(0,-1,1));
  control(controls,"›",()->{if(renderer!=null&&page+1<renderer.getPageCount()){page++;render();}});
  control(controls,"−",()->{zoom=Math.max(1,zoom/1.25f);render();});
  control(controls,"+",()->{zoom=Math.min(3,zoom*1.25f);render();});
  vertical=new ScrollView(c);horizontal=new HorizontalScrollView(c);image=new ImageView(c);image.setScaleType(ImageView.ScaleType.FIT_XY);
  horizontal.addView(image,new HorizontalScrollView.LayoutParams(-2,-2));vertical.addView(horizontal);addView(vertical,new LayoutParams(-1,0,1));
 }
 private void control(LinearLayout l,String name,Runnable r){Button b=new Button(getContext());b.setText(name);b.setMinWidth(0);b.setMinimumWidth(0);l.addView(b,new LayoutParams(-2,-2));b.setOnClickListener(v->r.run());}
 void open(File file)throws IOException{
  boolean same=file.equals(current);
  int old=page;float oldZoom=zoom;int x=horizontal.getScrollX(),y=vertical.getScrollY();
  close();ParcelFileDescriptor fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
  try{renderer=new PdfRenderer(fd);}catch(Exception e){fd.close();throw new IOException(e);}
  current=file;page=same?Math.max(0,Math.min(old,renderer.getPageCount()-1)):0;zoom=same?oldZoom:1;render();
  if(same)post(()->{horizontal.scrollTo(x,0);vertical.scrollTo(0,y);});
 }
 private void render(){
  if(renderer==null||renderer.getPageCount()==0)return;
  try(PdfRenderer.Page p=renderer.openPage(page)){
   int width=(int)(getResources().getDisplayMetrics().widthPixels*zoom);
   int height=(int)((double)width*p.getHeight()/p.getWidth());
   double scale=Math.min(1,Math.sqrt(12000000.0/Math.max(1,(double)width*height)));
   width=Math.max(1,(int)(width*scale));height=Math.max(1,(int)(height*scale));
   Bitmap b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);b.eraseColor(0xffffffff);
   p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
   image.setImageBitmap(b);image.setLayoutParams(new HorizontalScrollView.LayoutParams(width,height));label.setText((page+1)+" / "+renderer.getPageCount());
  }catch(Exception e){label.setText("PDF rendering error");}
 }
 void close(){image.setImageDrawable(null);if(renderer!=null){renderer.close();renderer=null;}current=null;}
}
