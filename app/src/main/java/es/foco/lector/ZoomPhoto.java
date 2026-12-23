package es.foco.lector;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.ImageView;
import java.io.File;

final class ZoomPhoto extends ImageView {
    private Bitmap photo;
    final String dimensions;
    private float fit,scale,dx,dy;
    private final GestureDetector gestures;
    private final ScaleGestureDetector pinch;
    static Bitmap orient(Bitmap raw,int degrees){
        if(raw==null||degrees==0)return raw;
        Matrix m=new Matrix();m.setRotate(degrees);
        Bitmap upright=Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),m,false);
        if(raw!=upright)raw.recycle();
        return upright;
    }
    ZoomPhoto(Context c,File source){
        super(c);
        setScaleType(ScaleType.MATRIX);
        BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(source.getAbsolutePath(),options);
        options.inJustDecodeBounds=false;options.inSampleSize=1;
        while((long)options.outWidth*options.outHeight/options.inSampleSize/options.inSampleSize>
            Runtime.getRuntime().maxMemory()/15)options.inSampleSize*=2;
        photo=orient(BitmapFactory.decodeFile(source.getAbsolutePath(),options),Album.rotation(source));
        dimensions=photo==null?"No disponible":options.outWidth*options.inSampleSize+" × "+options.outHeight*options.inSampleSize;
        setImageBitmap(photo);
        pinch=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override public boolean onScale(ScaleGestureDetector d){
                zoom(scale*d.getScaleFactor(),d.getFocusX(),d.getFocusY());return true;
            }
        });
        gestures=new GestureDetector(c,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(MotionEvent e){return true;}
            @Override public boolean onDoubleTap(MotionEvent e){
                zoom(scale>fit*1.05f?fit:Math.max(1f,fit*2),e.getX(),e.getY());return true;
            }
            @Override public boolean onScroll(MotionEvent a,MotionEvent b,float x,float y){
                if(!pinch.isInProgress()){dx-=x;dy-=y;apply();}return true;
            }
        });
    }
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){
        super.onSizeChanged(w,h,ow,oh);
        if(w<=0||h<=0||photo==null)return;
        fit=scale=Math.min((float)w/photo.getWidth(),(float)h/photo.getHeight());
        dx=dy=0;apply();
    }
    private void zoom(float next,float x,float y){
        if(scale<=0)return;
        next=Math.min(Math.max(fit,next),Math.max(4f,fit*6));
        dx=x-(x-dx)*next/scale;dy=y-(y-dy)*next/scale;scale=next;apply();
    }
    private void apply(){
        if(photo==null)return;
        float x=getWidth()-photo.getWidth()*scale,y=getHeight()-photo.getHeight()*scale;
        dx=x>=0?x/2:Math.max(x,Math.min(0,dx));
        dy=y>=0?y/2:Math.max(y,Math.min(0,dy));
        Matrix m=new Matrix();m.setScale(scale,scale);m.postTranslate(dx,dy);setImageMatrix(m);
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        pinch.onTouchEvent(event);gestures.onTouchEvent(event);
        if(event.getActionMasked()==MotionEvent.ACTION_UP)performClick();
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
    void release(){setImageDrawable(null);if(photo!=null)photo.recycle();photo=null;}
}
