package es.foco.lector;

import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.ByteBuffer;
import java.util.*;

public class PhotoTest {
    @org.junit.Rule public org.junit.rules.TemporaryFolder temp=new org.junit.rules.TemporaryFolder();
    private Motion.Pattern screen(int scroll,int brightness){
        ByteBuffer data=ByteBuffer.allocate(640*480);
        for(int y=0;y<480;y++)for(int x=0;x<640;x++){
            boolean dark=((y+scroll)%57<7 && x>45 && x<550 && x%7<4);
            data.put((byte)(brightness+(dark?20:208)));
        }
        return new Motion.Pattern(data,640,1,640,480,0,0);
    }
    @Test public void ignoreFlatScreen(){
        assertFalse(new Motion.Pattern(ByteBuffer.allocate(640*480),640,1,640,480,0,0).usable);
    }
    @Test public void distinctPages(){
        var a=screen(0,0);var b=screen(24,0);
        assertTrue(a.usable);assertTrue(b.usable);assertFalse(a.resembles(b));
    }
    @Test public void exposureChangeIsNotScroll(){
        assertTrue(screen(0,0).resembles(screen(0,12)));
    }
    @Test public void shakeIsNotNewPhoto(){
        assertTrue(screen(0,0).resembles(screen(8,0)));
    }
    @Test public void movementResetsTimer(){
        var m=new Motion();var a=screen(0,0);
        assertEquals(0,m.stableMillis(a,100));assertEquals(600,m.stableMillis(a,700));
        assertEquals(0,m.stableMillis(screen(24,0),800));
        assertEquals(0,m.stableMillis(a,9200));
    }
    @Test public void timer(){
        assertEquals(15,Motion.remaining(0,15));assertEquals(1,Motion.remaining(14999,15));
        assertEquals(0,Motion.remaining(15000,15));assertEquals(5,Motion.remaining(5000,10));
    }
    @Test public void duplicateAndRemoval(){
        var a=screen(0,0);var b=screen(24,0);var album=new Album();album.open(temp.getRoot());
        album.add(new byte[]{1},a);album.add(new byte[]{2},b);var copy=album.snapshot();
        assertEquals(0,album.find(a));assertEquals(1,album.find(b));
        long previous=album.revision;album.remove(0);
        assertEquals(-1,album.find(a));assertEquals(0,album.find(b));
        assertTrue(previous!=album.revision);assertEquals(2,copy.size());
        album.clear();assertEquals(0,album.size());
    }
    @Test public void noEmptyOrOverflow(){
        var album=new Album();album.open(temp.getRoot());assertFalse(album.add(null,null));assertFalse(album.add(new byte[0],null));
        for(int i=0;i<Album.MAX;i++)assertTrue(album.add(new byte[]{1},null));
        assertFalse(album.add(new byte[]{1},null));album.clear();
    }
    @Test public void topicSearch(){
        var pages=Arrays.asList(new Study.Page("a","Prueba de hipótesis y varianza"),new Study.Page("b","Capital de Chile"));
        assertTrue(Study.select("varianza",pages).contains("hipótesis"));
        assertEquals("",Study.select("",pages));
    }
    @Test public void models(){
        assertEquals("medium",new ApiOptions(3,0,0,0).value());
        assertEquals("none",new ApiOptions(0,0,20,4).value());
        assertEquals("max",new ApiOptions(3,5,20,4).value());
    }

    @Test public void privateBatchAndReplacement()throws Exception{
        Album a=new Album();a.open(temp.getRoot());
        byte[] data=new byte[1024*1024];
        for(int i=0;i<24;i++)assertTrue(a.add(data,null));
        assertEquals(24,a.size());
        var old=a.get(0);
        assertEquals(data.length,old.length());
        a.label(0,4);
        assertTrue(a.commit(a.stage(new byte[]{4,5,6}),null,0));
        assertFalse(old.exists());assertEquals(4,a.number(0));assertEquals(24,a.size());
        var remove=a.get(2);
        a.remove(2);assertFalse(remove.exists());
        var batch=a.snapshot();a.clear();
        for(var file:batch)assertFalse(file.exists());
    }
    @Test public void batchLimit()throws Exception{
        Album a=new Album();a.open(temp.getRoot());
        var file=a.stage(new byte[]{1});
        try(var f=new java.io.RandomAccessFile(file,"rw")){f.setLength(Album.MAX_BYTES+1L);}
        assertFalse(a.commit(file,null,-1));assertFalse(file.exists());assertEquals(0,a.size());
    }
}
