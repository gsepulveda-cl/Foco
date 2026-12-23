package es.foco.lector;

/** A single decision per batch. Only time spent on the visible confirmation counts. */
final class Confirmation {
    static final long TIMEOUT=10_000L;
    private long batch=-1,declined=-1,remaining,started=-1;
    boolean start(long revision){
        if(revision==declined||batch!=-1)return false;
        batch=revision;
        remaining=TIMEOUT;
        started=-1;
        return true;
    }
    boolean declined(long revision){return declined==revision;}
    boolean open(){return batch>=0;}
    void resume(long now){if(open()&&started<0)started=now;}
    long left(long now){
        return Math.max(0,remaining-(started<0?0:Math.max(0,now-started)));
    }
    void pause(long now){remaining=left(now);started=-1;}
    boolean accept(long revision){
        if(!open()||batch!=revision)return false;
        batch=-1;started=-1;remaining=0;
        return true;
    }
    void decline(){
        if(open())declined=batch;
        batch=-1;started=-1;remaining=0;
    }
    void clear(){decline();declined=-1;}
}
