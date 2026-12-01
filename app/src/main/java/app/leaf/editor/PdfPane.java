package app.leaf.editor;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

final class PdfPane extends LinearLayout {
 private final SharedPreferences positions;
 private final TextView label;
 private final Pages pages;
 private File current;
 PdfPane(Context context){
  super(context);setOrientation(VERTICAL);
  positions=context.getSharedPreferences("pdf-reading-positions",Context.MODE_PRIVATE);
  pages=new Pages(context);
  LinearLayout controls=new LinearLayout(context);addView(controls);
  control(controls,"‹","Previous page",()->movePage(-1));
  label=new TextView(context);label.setGravity(Gravity.CENTER);label.setContentDescription("Jump to page");
  controls.addView(label,new LayoutParams(0,LayoutParams.MATCH_PARENT,1));label.setOnClickListener(v->jump());
  control(controls,"›","Next page",()->movePage(1));
  control(controls,"−","Zoom out",()->pages.changeZoom(pages.zoom/1.25f,pages.getWidth()/2f,pages.getHeight()/2f));
  control(controls,"+","Zoom in",()->pages.changeZoom(pages.zoom*1.25f,pages.getWidth()/2f,pages.getHeight()/2f));
  addView(pages,new LayoutParams(-1,0,1));updateLabel();
 }
 private void control(LinearLayout row,String text,String description,Runnable action){
  Button b=new Button(getContext());b.setText(text);b.setContentDescription(description);b.setMinWidth(0);b.setMinimumWidth(0);
  row.addView(b,new LayoutParams(-2,-2));b.setOnClickListener(v->action.run());
 }
 private void updateLabel(){int n=pages.count();String value=n==0?"No PDF":(pages.pageAt(pages.y+Math.min(pages.getHeight()/3f,100))+1)+" / "+n;if(!value.contentEquals(label.getText()))label.setText(value);}
 int currentPage(){return pages.pageAt(pages.y);}
 int pageCount(){return pages.count();}
 float currentZoom(){return pages.zoom;}
 void movePage(int delta){pages.goTo(currentPage()+delta);rememberPosition();}
 void jump(){
  if(pageCount()==0)return;
  EditText field=new EditText(getContext());field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);field.setText(String.valueOf(currentPage()+1));
  new android.app.AlertDialog.Builder(getContext()).setTitle("Go to page (1–"+pageCount()+")").setView(field).setPositiveButton("Go",(d,w)->{
   try{pages.goTo(Integer.parseInt(field.getText().toString())-1);rememberPosition();}catch(NumberFormatException ignored){}
  }).setNegativeButton("Cancel",null).show();
 }
 void rememberPosition(){
  if(current==null||pageCount()==0)return;
  int p=currentPage();float fraction=(pages.y-pages.top[p])/Math.max(1,pages.height[p]);
  String k=current.getName()+":";
  positions.edit().putInt(k+"page",p).putFloat(k+"zoom",pages.zoom).putFloat(k+"fraction",Math.max(0,Math.min(1,fraction))).putFloat(k+"horizontal",pages.x/Math.max(1,pages.maxX())).apply();
 }
 void open(File file)throws IOException{
  rememberPosition();pages.closeDocument();current=null;
  String k=file.getName()+":";
  pages.openDocument(file);current=file;
  pages.restore(positions.getInt(k+"page",0),positions.getFloat(k+"zoom",1),positions.getFloat(k+"fraction",0),positions.getFloat(k+"horizontal",0));
  updateLabel();
 }
 void close(){rememberPosition();pages.closeDocument();current=null;updateLabel();}
 void dispose(){close();pages.executor.shutdownNow();}

 private final class Pages extends View {
  final Object rendererLock=new Object();
  final ExecutorService executor=Executors.newSingleThreadExecutor();
  final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(40*1024*1024){
   @Override protected int sizeOf(String key,Bitmap b){return b.getAllocationByteCount();}
  };
  final Set<String> pending=new HashSet<>();
  final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
  final OverScroller fling;
  final GestureDetector gestures;
  final ScaleGestureDetector pinch;
  PdfRenderer renderer;
  volatile int generation;
  float[] aspect=new float[0],top=new float[0],height=new float[0];
  float x=0,y=0,zoom=1,documentHeight=0,contentWidth=0;
  final float gap;
  int restorePage=-1;float restoreFraction,restoreHorizontal;
  Pages(Context c){
   super(c);gap=12*c.getResources().getDisplayMetrics().density;
   setBackgroundColor(0xffdce5dd);setContentDescription("Scrollable PDF. Pinch to zoom.");setFocusable(true);
   fling=new OverScroller(c);
   pinch=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
    @Override public boolean onScaleBegin(ScaleGestureDetector d){fling.forceFinished(true);return true;}
    @Override public boolean onScale(ScaleGestureDetector d){changeZoom(zoom*d.getScaleFactor(),d.getFocusX(),d.getFocusY());return true;}
   });
   gestures=new GestureDetector(c,new GestureDetector.SimpleOnGestureListener(){
    @Override public boolean onDown(android.view.MotionEvent e){fling.forceFinished(true);return true;}
    @Override public boolean onScroll(android.view.MotionEvent a,android.view.MotionEvent b,float dx,float dy){
     if(!pinch.isInProgress()){x+=dx;y+=dy;changed();}return true;
    }
    @Override public boolean onFling(android.view.MotionEvent a,android.view.MotionEvent b,float vx,float vy){
     if(pinch.isInProgress())return false;
     fling.fling((int)x,(int)y,(int)-vx,(int)-vy,0,(int)maxX(),0,(int)maxY());postInvalidateOnAnimation();return true;
    }
    @Override public boolean onDoubleTap(android.view.MotionEvent e){changeZoom(zoom>1.2f?1:2,e.getX(),e.getY());return true;}
   });
  }
  int count(){return aspect.length;}
  float maxX(){return Math.max(0,contentWidth-getWidth());}
  float maxY(){return Math.max(0,documentHeight-getHeight());}
  int pageAt(float offset){
   if(count()==0)return 0;int low=0,high=count()-1;
   while(low<high){int mid=(low+high+1)/2;if(top[mid]<=offset)low=mid;else high=mid-1;}return low;
  }
  void openDocument(File f)throws IOException{
   synchronized(rendererLock){
    ParcelFileDescriptor fd=ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);
    try{renderer=new PdfRenderer(fd);}catch(Exception e){fd.close();throw new IOException(e);}
    try{
     int n=renderer.getPageCount();if(n==0||n>10000)throw new IOException("Unsupported PDF page count");
     aspect=new float[n];top=new float[n];height=new float[n];
     for(int i=0;i<n;i++)try(PdfRenderer.Page page=renderer.openPage(i)){aspect[i]=Math.max(.02f,Math.min(50f,(float)page.getHeight()/Math.max(1,page.getWidth())));}
    }catch(Exception e){renderer.close();renderer=null;aspect=new float[0];top=new float[0];height=new float[0];throw new IOException(e);}
   }
   generation++;cache.evictAll();pending.clear();zoom=1;x=y=0;layoutPages();invalidate();
  }
  void closeDocument(){
   generation++;fling.forceFinished(true);cache.evictAll();pending.clear();
   synchronized(rendererLock){if(renderer!=null){renderer.close();renderer=null;}}
   aspect=new float[0];top=new float[0];height=new float[0];x=y=0;restorePage=-1;invalidate();
  }
  void layoutPages(){
   float width=Math.max(1,getWidth()-2*gap)*zoom;contentWidth=width+2*gap;
   float offset=gap;
   for(int i=0;i<count();i++){top[i]=offset;height[i]=width*aspect[i];offset+=height[i]+gap;}
   documentHeight=offset;
  }
  void restore(int page,float z,float fraction,float horizontal){
   zoom=Math.max(1,Math.min(4,z));restorePage=Math.max(0,Math.min(count()-1,page));
   restoreFraction=Math.max(0,Math.min(1,fraction));restoreHorizontal=Math.max(0,Math.min(1,horizontal));
   if(getWidth()>0&&getHeight()>0)applyRestore();
  }
  void applyRestore(){if(restorePage<0||count()==0)return;layoutPages();y=top[restorePage]+height[restorePage]*restoreFraction;x=maxX()*restoreHorizontal;restorePage=-1;changed();}
  @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
   if(count()==0)return;int anchor=pageAt(y);float f=(y-top[anchor])/Math.max(1,height[anchor]);
   layoutPages();if(restorePage>=0)applyRestore();else{y=top[anchor]+height[anchor]*f;changed();}
  }
  void goTo(int page){if(count()==0)return;fling.forceFinished(true);y=top[Math.max(0,Math.min(count()-1,page))];changed();}
  void changeZoom(float target,float focusX,float focusY){
   if(count()==0||getWidth()<=0)return;float z=Math.max(1,Math.min(4,target));if(Math.abs(z-zoom)<.001f)return;
   int anchor=pageAt(y+focusY);float f=(y+focusY-top[anchor])/Math.max(1,height[anchor]);float fx=(x+focusX-gap)/Math.max(1,contentWidth-2*gap);
   zoom=z;layoutPages();x=gap+fx*(contentWidth-2*gap)-focusX;y=top[anchor]+f*height[anchor]-focusY;changed();
  }
  void changed(){x=Math.max(0,Math.min(maxX(),x));y=Math.max(0,Math.min(maxY(),y));updateLabel();invalidate();}
  @Override public boolean onTouchEvent(android.view.MotionEvent event){if(count()==0)return false;pinch.onTouchEvent(event);if(!pinch.isInProgress())gestures.onTouchEvent(event);else if(event.getActionMasked()==android.view.MotionEvent.ACTION_POINTER_DOWN){android.view.MotionEvent cancel=android.view.MotionEvent.obtain(event);cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);gestures.onTouchEvent(cancel);cancel.recycle();}return true;}
  @Override public void computeScroll(){if(fling.computeScrollOffset()){x=fling.getCurrX();y=fling.getCurrY();changed();postInvalidateOnAnimation();}}
  @Override protected void onDraw(Canvas canvas){
   super.onDraw(canvas);if(count()==0||getWidth()==0)return;
   float width=contentWidth-2*gap;int first=pageAt(y),last=pageAt(y+getHeight());
   for(int i=first;i<=last;i++){
    RectF rect=new RectF(gap-x,top[i]-y,gap-x+width,top[i]-y+height[i]);
    paint.setColor(Color.WHITE);canvas.drawRect(rect,paint);
    int renderWidth=Math.max(1,Math.min(2400,((int)width+127)/128*128));
    int renderHeight=Math.max(1,(int)(renderWidth*aspect[i]));double scale=Math.min(1,Math.sqrt(4500000.0/((double)renderWidth*renderHeight)));
    renderWidth=Math.max(1,(int)(renderWidth*scale));renderHeight=Math.max(1,(int)(renderHeight*scale));
    String key=i+":"+renderWidth;
    Bitmap b=cache.get(key);
    if(b!=null)canvas.drawBitmap(b,null,rect,paint);
    else{
     Bitmap preview=null;for(Map.Entry<String,Bitmap> e:cache.snapshot().entrySet())if(e.getKey().startsWith(i+":"))preview=e.getValue();
     if(preview!=null)canvas.drawBitmap(preview,null,rect,paint);
     else{paint.setColor(0xff86958a);paint.setTextSize(14*getResources().getDisplayMetrics().scaledDensity);canvas.drawText("Page "+(i+1),rect.left+gap,rect.top+gap*3,paint);}
     schedule(i,key,renderWidth,renderHeight);
    }
   }
  }
  void schedule(int page,String key,int w,int h){
   if(pending.contains(key)||pending.size()>=4||executor.isShutdown())return;
   int jobGeneration=generation;pending.add(key);
   executor.execute(()->{
    Bitmap bitmap=null;
    try{
     synchronized(rendererLock){
      if(jobGeneration==generation&&renderer!=null){
       bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.WHITE);
       try(PdfRenderer.Page p=renderer.openPage(page)){p.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);}
      }
     }
    }catch(RuntimeException|OutOfMemoryError e){bitmap=null;}
    final Bitmap result=bitmap;
    post(()->{if(jobGeneration!=generation)return;pending.remove(key);if(result!=null){cache.put(key,result);invalidate();}});
   });
  }
 }
}
