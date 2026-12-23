package es.foco.lector;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PhrasesTest {
    @Test public void allNumbers(){
        for(int n=1;n<=999;n++){
            assertEquals(n,Phrases.number(Phrases.spell(n)));
            assertEquals(n,Phrases.number("pregunta "+Phrases.spell(n)));
        }
        assertEquals(23,Phrases.number("Pregunta veintitrés"));
        assertEquals(152,Phrases.number("ciento cincuenta y dos"));
        assertEquals(0,Phrases.number("mil"));
    }
    @Test public void limits(){
        assertNull(Phrases.error("Listo",Phrases.SEND,true));
        assertNull(Phrases.error("Por favor toma la foto",Phrases.SEND,true));
        assertNotNull(Phrases.error("Por favor toma la foto ahora",Phrases.SEND,true));
        assertNotNull(Phrases.error("Foco, ENVIAR!",Phrases.SEND,true));
        assertNotNull(Phrases.error("pregunta doce",Phrases.SEND,true));
        assertNotNull(Phrases.error("   ",Phrases.SEND,true));
    }
    @Test public void distinct(){
        var plan=new Phrases.Plan("Cámara","Enviar todo",true);
        assertEquals(Phrases.NONE,plan.match("foco enviar"));
        assertEquals(Phrases.SNAP,plan.match("cámara"));
        assertEquals(12,plan.match("doce"));
        assertEquals(12,plan.match("pregunta doce"));
        assertEquals(Phrases.SUBMIT,plan.match("enviar todo"));
        assertEquals(Phrases.NONE,plan.match("no enviar todo"));
        assertEquals(Phrases.NONE,new Phrases.Plan("","",false).match("doce"));
    }
}