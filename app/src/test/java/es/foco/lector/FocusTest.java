package es.foco.lector;

import java.nio.ByteBuffer;
import org.junit.Test;
import static org.junit.Assert.*;

public class FocusTest {
    @org.junit.Rule public org.junit.rules.TemporaryFolder temp=new org.junit.rules.TemporaryFolder();
    @Test public void requiresSuccessAndTwoSharpFrames(){
        FocusGate gate=new FocusGate();
        int[] request={0};
        gate.ensure(100,id->request[0]=id);
        int stale=request[0];
        assertFalse(gate.clear(2000,()->true));
        gate.complete(stale,false,2100);
        assertFalse(gate.clear(2400,()->true));
        gate.ensure(2700,id->request[0]=id);
        gate.complete(stale,true,2750);
        assertFalse(gate.clear(3050,()->true));
        gate.complete(request[0],true,3100);
        assertFalse(gate.clear(3150,()->true));
        assertFalse(gate.clear(3400,()->true));
        assertFalse(gate.clear(3700,()->false));
        assertFalse(gate.clear(4000,()->true));
        assertTrue(gate.clear(4300,()->true));
        gate.motion();
        assertFalse(gate.clear(4600,()->true));
    }
    @Test public void timeoutNeverApproves(){
        FocusGate g=new FocusGate();
        g.ensure(100,id->{});
        g.ensure(3400,id->fail());
        assertFalse(g.clear(3400,()->true));
        g.ensure(4000,id->g.fixed(id,4000));
        assertFalse(g.clear(4300,()->false));
        assertFalse(g.clear(4600,()->true));
        assertTrue(g.clear(4900,()->true));
    }
    private boolean pattern(int radius,int pixel,int dx){
        int w=640,h=480,stride=w*pixel+17;
        ByteBuffer b=ByteBuffer.allocate(h*stride);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int v=0;
            for(int i=-radius;i<=radius;i++)for(int j=-radius;j<=radius;j++){
                int u=(x+i+100)%25,t=(y+j+160)%40;
                v+=(u>5&&u<18&&t>10&&t<30)?30:230;
            }
            b.put(y*stride+x*pixel,(byte)(v/((radius*2+1)*(radius*2+1))));
        }
        return Sharpness.clear(b,stride,pixel,w,h,dx,20);
    }
    @Test public void highContrastTextAndDefocus(){
        assertTrue(pattern(0,1,0));
        assertTrue(pattern(1,2,70));
        assertFalse(pattern(3,1,10));
        assertFalse(pattern(5,2,0));
    }
    @Test public void blankAndBordersAreRejected(){
        ByteBuffer b=ByteBuffer.allocate(640*480);
        assertFalse(Sharpness.clear(b,640,1,640,480,0,0));
        for(int j=0;j<480;j++)for(int i=0;i<640;i++)
            if(i<24||i>615||j<18||j>460)b.put(j*640+i,(byte)220);
        assertFalse(Sharpness.clear(b,640,1,640,480,0,0));
    }
    @Test public void partsRenumberAfterRemoval(){
        Album a=new Album();a.open(temp.getRoot());
        for(int i=0;i<3;i++){a.add(new byte[]{1},null);a.label(i,7);}
        assertTrue(a.references().contains("Foto 3 → pregunta 7 (parte 3 de 3)"));
        a.remove(0);
        assertTrue(a.references().contains("Foto 2 → pregunta 7 (parte 2 de 2)"));
        a.label(0,6);assertEquals(1,a.part(1));assertEquals(1,a.parts(7));a.clear();
    }
}
