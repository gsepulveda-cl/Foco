package es.foco.lector;
import org.junit.Test;
import static org.junit.Assert.*;

public class ConfirmationTest {
    @Test public void backgroundAndRotation(){
        var c=new Confirmation();assertTrue(c.start(2));c.resume(3000);
        assertEquals(10000,c.left(3000));c.pause(6100);
        assertEquals(6900,c.left(90000));c.resume(91000);c.resume(92000);
        assertEquals(1,c.left(97899));assertEquals(0,c.left(97900));
        assertFalse(c.accept(1));assertTrue(c.accept(2));assertFalse(c.accept(2));
    }
    @Test public void declinePreventsResend(){
        var c=new Confirmation();assertTrue(c.start(2));c.decline();
        assertFalse(c.accept(2));assertFalse(c.start(2));assertTrue(c.start(3));
        c.clear();assertFalse(c.open());
    }
    @Test public void parseDestination(){
        assertEquals("conv_123",Cloud.parse(Cloud.PREFIX+"conv_123"));
        assertEquals("conv_123",Cloud.parse("conv_123"));
        assertEquals("",Cloud.parse("https://chatgpt.com/c/conv_123"));
        assertEquals("",Cloud.parse("https://evil.example/conv_123"));
        assertEquals("",Cloud.parse("conv_123/../me"));
    }
}