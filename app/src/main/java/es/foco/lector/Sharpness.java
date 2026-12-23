package es.foco.lector;

import java.nio.ByteBuffer;

/** Estimate edge spread in the actual cropped frame. No OCR or full-frame bitmap allocation. */
final class Sharpness {
    static boolean clear(ByteBuffer y,int stride,int pixel,int width,int height,int dx,int dy){
        int w=width-2*dx,h=height-2*dy;
        if(w<64||h<64||stride<=0||pixel<=0)return false;
        int x0=dx+w/10,y0=dy+h/10,x1=width-x0,y1=height-y0;
        int base=y.position();
        // Require distinct, steep transitions on both axes, away from monitor borders.
        for(int axis=0;axis<2;axis++){
            int cross=axis==0?stride:pixel,step=axis==0?pixel:stride;
            int a=axis==0?y0:x0,b=axis==0?y1:x1;
            int left=axis==0?x0:y0,right=axis==0?x1:y1;
            int rows=0,sharp=0,edges=0;
            for(int row=a;row<b;row+=Math.max(2,(b-a)/150)){
                int hits=0,k=base+row*cross+(left+4)*step,end=base+row*cross+(right-4)*step;
                for(;k<end;k+=step){
                    int diff=(y.get(k+step)&255)-(y.get(k-step)&255);
                    if(Math.abs(diff)<23)continue;
                    int wide=(y.get(k+4*step)&255)-(y.get(k-4*step)&255);
                    if(Math.abs(wide)<50||diff*wide<=0)continue;
                    // Count the local peak only. A defocused edge spreads over many pixels.
                    int center=y.get(k)&255;
                    int before=Math.abs(center-(y.get(k-2*step)&255));
                    int after=Math.abs((y.get(k+2*step)&255)-center);
                    int rise=Math.abs(diff);
                    if(rise<before||rise<=after)continue;
                    edges++;
                    if(rise>=43&&rise*100>=Math.abs(wide)*58){sharp++;hits++;}
                }
                if(hits>=2)rows++;
            }
            if(rows<3||sharp<14||sharp*100<edges*45)return false;
        }
        return true;
    }
}