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

    // A sharp monitor frame or a single icon must not compensate for soft lettering.
    // Score repeated strokes separately in each part of the actual upload.
    static boolean document(ByteBuffer y,int w,int h){
        if(!clear(y,w,1,w,h,0,0))return false;
        int[][] edges=new int[2][20],strong=new int[2][20];
        int x0=Math.max(6,w/10),y0=Math.max(6,h/10);
        for(int axis=0;axis<2;axis++){
            int step=axis==0?1:w,across=axis==0?w:1;
            int a=axis==0?y0:x0,b=axis==0?h-y0:w-x0;
            int left=axis==0?x0:y0,right=axis==0?w-x0:h-y0;
            for(int line=a;line<b;line+=Math.max(1,(b-a)/360)){
                for(int pos=left;pos<right;pos++){
                    int k=line*across+pos*step;
                    int diff=(y.get(k+step)&255)-(y.get(k-step)&255);
                    if(Math.abs(diff)<19)continue;
                    int center=y.get(k)&255;
                    if(Math.abs(diff)<Math.abs(center-(y.get(k-2*step)&255))||
                        Math.abs(diff)<=Math.abs((y.get(k+2*step)&255)-center))continue;
                    int peak=Math.abs(diff);
                    int wide=0;
                    for(int d=2;d<=5;d++){
                        int contrast=(y.get(k+d*step)&255)-(y.get(k-d*step)&255);
                        if(contrast*diff>0)wide=Math.max(wide,Math.abs(contrast));
                    }
                    if(wide<46)continue;
                    int x=axis==0?pos:line,yy=axis==0?line:pos;
                    int cell=yy*5/h*4+x*4/w;
                    edges[axis][cell]++;
                    if(peak>=48&&peak*100>=wide*63)strong[axis][cell]++;
                }
            }
        }
        // A few isolated letters at the edges should not have the weight of a text block.
        int densest=0;
        for(int i=0;i<20;i++)densest=Math.max(densest,edges[0][i]+edges[1][i]);
        int minimum=Math.max(24,Math.min(120,densest/12));
        int detail=0,clear=0,rich=0,good=0;
        for(int i=0;i<20;i++){
            int x=edges[0][i],v=edges[1][i];
            if(Math.min(x,v)<5||x+v<minimum)continue;
            rich++;detail+=x+v;
            if(strong[0][i]*100>=x*55&&strong[1][i]*100>=v*55){
                good++;clear+=x+v;
            }
        }
        return good>=2&&good*3>=rich*2&&clear*100>=detail*72;
    }
}
