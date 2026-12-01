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
 private final android.content.SharedPreferences positions;
 private Bitmap displayed;
 private float zoom=1;
 private final ImageView image;
 private final TextView label;
 private final ScrollView vertical;
 private final HorizontalScrollView horizontal;
 PdfPane(Context c){
  super(c);setOrientation(VERTICAL);positions=c.getSharedPreferences("pdf-reading-positions",Context.MODE_PRIVATE);
  LinearLayout controls=new LinearLayout(c);addView(controls);
  control(controls,"‹",()->{if(renderer!=null&&page>0){page--;render();vertical.scrollTo(0,0);rememberPosition();}});
  label=new TextView(c);label.setGravity(Gravity.CENTER);controls.addView(label,new LayoutParams(0,-1,1));label.setOnClickListener(v->jump());
  control(controls,"›",()->{if(renderer!=null&&page+1<renderer.getPageCount()){page++;render();vertical.scrollTo(0,0);rememberPosition();}});
  control(controls,"−",()->{zoom=Math.max(1,zoom/1.25f);render();});
  control(controls,"+",()->{zoom=Math.min(3,zoom*1.25f);render();});
  vertical=new ScrollView(c);horizontal=new HorizontalScrollView(c);image=new ImageView(c);image.setScaleType(ImageView.ScaleType.FIT_XY);
  horizontal.addView(image,new HorizontalScrollView.LayoutParams(-2,-2));vertical.addView(horizontal);addView(vertical,new LayoutParams(-1,0,1));
 }
 private void control(LinearLayout l,String name,Runnable r){Button b=new Button(getContext());b.setText(name);b.setMinWidth(0);b.setMinimumWidth(0);l.addView(b,new LayoutParams(-2,-2));b.setOnClickListener(v->r.run());}
 void rememberPosition(){
  if(current==null||renderer==null)return;String key=current.getName()+":";
  positions.edit().putInt(key+"page",page).putFloat(key+"zoom",zoom).putInt(key+"x",horizontal.getScrollX()).putInt(key+"y",vertical.getScrollY()).apply();
 }
 void jump(){
  if(renderer==null)return;
  EditText field=new EditText(getContext());field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);field.setText(String.valueOf(page+1));
  new android.app.AlertDialog.Builder(getContext()).setTitle("Go to page (1–"+renderer.getPageCount()+")").setView(field).setPositiveButton("Go",(d,w)->{
   try{page=Math.max(0,Math.min(renderer.getPageCount()-1,Integer.parseInt(field.getText().toString())-1));render();vertical.scrollTo(0,0);rememberPosition();}catch(NumberFormatException ignored){}
  }).setNegativeButton("Cancel",null).show();
 }
 void open(File file)throws IOException{
  rememberPosition();String key=file.getName()+":";
  int old=positions.getInt(key+"page",0);float oldZoom=positions.getFloat(key+"zoom",1);int x=positions.getInt(key+"x",0),y=positions.getInt(key+"y",0);
  close();ParcelFileDescriptor fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
  try{renderer=new PdfRenderer(fd);}catch(Exception e){fd.close();throw new IOException(e);}
  current=file;page=Math.max(0,Math.min(old,renderer.getPageCount()-1));zoom=Math.max(1,Math.min(3,oldZoom));render();
  post(()->{if(file.equals(current)){horizontal.scrollTo(x,0);vertical.scrollTo(0,y);}});
 }
 private void render(){
  if(renderer==null||renderer.getPageCount()==0)return;
  try(PdfRenderer.Page p=renderer.openPage(page)){
   int available=horizontal.getWidth();if(available<=0)available=Math.max(1,getResources().getDisplayMetrics().widthPixels-(int)(24*getResources().getDisplayMetrics().density));
   int width=(int)(available*zoom);
   int height=(int)((double)width*p.getHeight()/p.getWidth());
   double scale=Math.min(1,Math.sqrt(12000000.0/Math.max(1,(double)width*height)));
   width=Math.max(1,(int)(width*scale));height=Math.max(1,(int)(height*scale));
   Bitmap b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);b.eraseColor(0xffffffff);
   p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
   Bitmap previous=displayed;displayed=b;image.setImageBitmap(b);if(previous!=null)previous.recycle();image.setLayoutParams(new HorizontalScrollView.LayoutParams(width,height));label.setText((page+1)+" / "+renderer.getPageCount());
  }catch(Exception e){label.setText("PDF rendering error");}
 }
 void close(){rememberPosition();image.setImageDrawable(null);if(displayed!=null){displayed.recycle();displayed=null;}if(renderer!=null){renderer.close();renderer=null;}current=null;}
}
