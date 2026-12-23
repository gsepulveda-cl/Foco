package es.foco.lector;

import android.graphics.*;
import androidx.camera.core.ImageProxy;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

final class Still {
    static byte[] process(ImageProxy image,float screenRatio,boolean original){
        if(image.getFormat()!=ImageFormat.JPEG)return null;
        ByteBuffer plane=image.getPlanes()[0].getBuffer().duplicate();
        plane.rewind();
        byte[] raw=new byte[plane.remaining()];plane.get(raw);
        return prepare(raw,image.getImageInfo().getRotationDegrees(),screenRatio,original);
    }
    static byte[] prepare(byte[] raw,int rotation,float screenRatio,boolean original){
        if(original)return verify(raw)?raw:null;
        return normalize(raw,rotation,screenRatio);
    }

    static byte[] normalize(byte[] raw,int rotation,float screenRatio){
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(raw,0,raw.length,options);
        if(options.outWidth<=0||options.outHeight<=0)return null;
        options.inJustDecodeBounds=false;
        options.inSampleSize=1;
        long budget=Math.min(13_000_000,Runtime.getRuntime().maxMemory()/18);
        while((long)options.outWidth*options.outHeight/options.inSampleSize/options.inSampleSize>budget)
            options.inSampleSize*=2;
        Bitmap source=BitmapFactory.decodeByteArray(raw,0,raw.length,options);
        if(source==null)return null;
        byte[] output;
        Bitmap upright=null;
        try{
            int w=source.getWidth(),h=source.getHeight();
            int x=0,y=0;
            if(screenRatio>0){
                float ratio=rotation%180==0?screenRatio:1/screenRatio;
                x=Math.max(0,Math.round((w-h*ratio)/2));
                y=Math.max(0,Math.round((h-w/ratio)/2));
            }
            Matrix matrix=new Matrix();matrix.setRotate(rotation);
            upright=Bitmap.createBitmap(source,x,y,w-2*x,h-2*y,matrix,true);
            if(upright!=source)source.recycle();
            var out=new ByteArrayOutputStream();
            // Normalize rotation physically and strip EXIF metadata before upload.
            if(!upright.compress(Bitmap.CompressFormat.JPEG,96,out))return null;
            output=out.toByteArray();
        }finally{
            if(upright!=null)upright.recycle();
            if(!source.isRecycled())source.recycle();
        }
        return verify(output)?output:null;
    }

    static boolean verify(byte[] jpeg){
        BitmapFactory.Options check=new BitmapFactory.Options();
        check.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(jpeg,0,jpeg.length,check);
        check.inJustDecodeBounds=false;check.inSampleSize=1;
        while(Math.max(check.outWidth,check.outHeight)/check.inSampleSize>4200)check.inSampleSize*=2;
        Bitmap image=BitmapFactory.decodeByteArray(jpeg,0,jpeg.length,check);
        if(image==null)return false;
        Bitmap sample=image;
        try{
            int w=image.getWidth(),h=image.getHeight();
            int max=Math.max(w,h);
            if(max>2160){
                w=Math.round(w*(2160f/max));h=Math.round(h*(2160f/max));
                sample=Bitmap.createScaledBitmap(image,w,h,true);
                if(sample!=image)image.recycle();
            }
            byte[] light=new byte[w*h];
            int[] row=new int[w];
            for(int j=0;j<h;j++){
                sample.getPixels(row,0,w,0,j,w,1);
                int i=j*w;
                for(int color:row)
                    light[i++]=(byte)((77*((color>>16)&255)+150*((color>>8)&255)+29*(color&255))>>8);
            }
            return Sharpness.document(ByteBuffer.wrap(light),w,h);
        }finally{
            sample.recycle();
            if(!image.isRecycled())image.recycle();
        }
    }
}
