package es.foco.lector;

import java.util.function.*;

/** Called on the UI thread, including completion of the CameraX metering future. */
final class FocusGate {
    enum State { IDLE, FOCUSING, LOCKED, FIXED, FAILED }
    private State state=State.IDLE;
    private long since,lastClear=-1;
    private int generation,blurred;
    void reset(){
        generation++;state=State.IDLE;lastClear=-1;blurred=0;
    }
    void motion(){
        lastClear=-1;
        if(state==State.LOCKED||state==State.FIXED)reset();
    }
    void complete(int id,boolean ok,long now){
        if(id!=generation||state!=State.FOCUSING)return;
        state=ok?State.LOCKED:State.FAILED;since=now;
    }
    void fixed(int id,long now){
        if(id==generation&&state==State.FOCUSING){state=State.FIXED;since=now;}
    }
    void ensure(long now,IntConsumer request){
        if(state==State.FOCUSING&&now-since>=3000)complete(generation,false,now);
        if((state==State.FAILED&&now-since>=500)||(state==State.LOCKED&&now-since>=2500))reset();
        if(state!=State.IDLE)return;
        state=State.FOCUSING;since=now;
        request.accept(++generation);
    }
    boolean clear(long now,BooleanSupplier sharp){
        if(state!=State.FIXED&&(state!=State.LOCKED||now-since<170))return false;
        if(!sharp.getAsBoolean()){
            lastClear=-1;
            if(++blurred>=2&&state==State.LOCKED){state=State.FAILED;since=now;}
            return false;
        }
        blurred=0;
        boolean ready=lastClear>=0&&now-lastClear>=160&&now-lastClear<=850;
        lastClear=now;
        return ready;
    }
    boolean retrying(){return blurred>0||state==State.FAILED;}
}