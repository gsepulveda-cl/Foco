package es.foco.lector;

import java.nio.ByteBuffer;

/** Low resolution brightness and local contrast. No character or document recognition. */
final class Motion {
    static final int W=80,H=60;
    static final class Pattern {
        final int[] light=new int[W*H],texture=new int[W*H];
        int mean;
        boolean usable;
        Pattern(ByteBuffer y,int stride,int pixel,int width,int height,int dx,int dy){
            int spanX=width-2*dx,spanY=height-2*dy;
            int contrast=0;
            for(int j=0;j<H;j++)for(int i=0;i<W;i++){
                int sum=0,min=255,max=0;
                for(int sy=0;sy<4;sy++){
                    int py=dy+(j*8+sy*2+1)*spanY/(H*8);
                    int row=py*stride;
                    for(int sx=0;sx<4;sx++){
                        int px=dx+(i*8+sx*2+1)*spanX/(W*8);
                        int c=y.get(row+px*pixel)&255;
                        min=Math.min(min,c);max=Math.max(max,c);sum+=c;
                    }
                }
                int k=j*W+i;
                light[k]=sum/16;mean+=light[k];
                texture[k]=Math.max(0,max-min-14);
                if(texture[k]>25)contrast++;
            }
            mean/=W*H;
            usable=contrast>=24;
        }
        boolean resembles(Pattern other){
            if(other==null)return false;
            // Small shifts from hand movement should not count as scrolling.
            for(int d:new int[]{0,-1,1,-W,W,W+1,W-1,-W-1,-W+1}){
                long diff=0,mass=0;
                for(int row=2;row<H-2;row++)for(int col=2;col<W-2;col++){
                    int k=row*W+col,l=k+d;
                    int a=light[k]-mean,b=other.light[l]-other.mean;
                    diff+=Math.max(0,Math.abs(a-b)-5)*2+Math.max(0,Math.abs(texture[k]-other.texture[l])-18);
                    mass+=Math.abs(a)+Math.abs(b)+texture[k]+other.texture[l];
                }
                if(diff*100<=mass*32)return true;
            }
            return false;
        }
    }
    private Pattern anchor;
    private long since,last;
    void reset(){anchor=null;last=0;since=0;}
    long stableMillis(Pattern p,long now){
        if(!p.usable){reset();return 0;}
        if(now-last>1800 || !p.resembles(anchor)){
            anchor=p;since=now;
        }
        last=now;return now-since;
    }
    static int remaining(long stableMillis,int seconds){
        return (int)Math.max(0,(seconds*1000L-stableMillis+999)/1000);
    }
}