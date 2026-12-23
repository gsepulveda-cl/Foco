package es.foco.lector;

import androidx.lifecycle.*;
import java.util.List;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.*;
import org.json.JSONException;

public final class Session extends ViewModel {
    enum Screen { SCAN, CONFIRM, REVIEW, SETTINGS, ANSWERS, HISTORY, DETAIL, VOICE }
    final Confirmation confirmation=new Confirmation();
    Screen screen=Screen.SCAN, returnTo=Screen.SCAN;
    final Album album=new Album();
    android.content.SharedPreferences prefs;
    History history;
    String selected="",usedDestination="";
    final java.util.Set<String> marked=new java.util.HashSet<>();
    boolean selecting;
    final Voice voice=new Voice();
    boolean paused;
    long initialRemaining=-1,initialLast=-1;
    void setup(MainActivity a){
        if(prefs!=null)return;
        prefs=a.getPreferences(0);history=new History(a);
        album.open(a.getNoBackupFilesDir());
        try{key=Vault.read(prefs);}catch(Exception e){
            prefs.edit().remove("credential").apply();
            android.widget.Toast.makeText(a,"Vuelve a introducir la clave de API.",android.widget.Toast.LENGTH_LONG).show();
        }
    }
    String destination(){return prefs.getString("conversation","");}
    List<String> files(){
        if(!prefs.getBoolean("useCloud",true))return new java.util.ArrayList<>();
        var ids=Cloud.ids(prefs);
        if(!destination().isEmpty())ids.removeAll(prefs.getStringSet("attached_"+destination(),java.util.Collections.emptySet()));
        return ids;
    }
    final MutableLiveData<String> notice=new MutableLiveData<>();
    volatile boolean configuring;
    interface Job{String run(Cloud api)throws Exception;}
    void configure(Job task){
        if(configuring||busy())return;
        configuring=true;
        Cloud cloud=new Cloud(client,key);
        worker.execute(()->{
            String msg;
            try{msg=task.run(cloud);}
            catch(OpenAi.Problem e){msg=e.getMessage();}
            catch(Exception e){msg="No se pudo completar la operación. Comprueba la conexión y los permisos de la clave.";}
            notice.postValue(msg);
        });
    }
    String key="",usedTopic="";
    long submitted=-1,sourceRevision,submittedSources;
    ApiOptions options;
    int usedPhotos;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicInteger version=new AtomicInteger();
    private volatile Call call;
    OkHttpClient client=OpenAi.client();
    boolean same(String topic,ApiOptions next){
        return usedDestination.equals(destination())&&submitted==album.revision&&next.equals(options)&&usedTopic.equals(topic)
            &&submittedSources==sourceRevision;
    }
    final MutableLiveData<Result> result=new MutableLiveData<>();
    record Result(String progress,String error,List<OpenAi.Answer> answers,String context){
        boolean busy(){return progress!=null;}
    }
    boolean busy(){return result.getValue()!=null&&result.getValue().busy();}
    void send(Library library,String topic,boolean retry,ApiOptions next){
        if(busy()||album.size()==0)return;
        if(!retry&&same(topic,next)&&result.getValue()!=null)return;
        usedTopic=topic;submittedSources=sourceRevision;submitted=album.revision;
        options=next;usedPhotos=album.size();
        List<java.io.File> attachments=album.snapshot();
        String numbering=album.references();
        if(key.isEmpty()){
            result.setValue(new Result(null,"Introduce la clave de API en Configuración. Las fotos siguen en el teléfono y aún no se han enviado.",null,""));
            return;
        }
        final String credential=key;
        final String target=destination();
        usedDestination=target;
        final var sources=files();
        String subjects=prefs.getString("topic","").trim();
        final String focus=sources.isEmpty()||subjects.isEmpty()?"":"Temas de referencia: "+subjects;
        
        int id=version.incrementAndGet();
        result.setValue(new Result(!topic.isEmpty()?"Buscando en tus fuentes…":"Analizando las fotos…",null,null,""));
        worker.execute(()->{
            String context="";
            try{
                if(!topic.isEmpty()){
                    try{context=Study.select(topic,library.pages());}
                    catch(Exception e){throw new OpenAi.Problem("No se pudieron leer las fuentes. Comprueba los archivos o desactívalos en Configuración.");}
                    publish(id,new Result("Analizando las fotos…",null,null,context));
                }
                Cloud api=new Cloud(client,credential);
                String title="Examen · "+History.date(System.currentTimeMillis());
                String destination=target;
                if(destination.isEmpty())destination=api.create(title,new java.util.ArrayList<>());
                else{
                    var meta=api.get(destination).optJSONObject("metadata");
                    if(meta!=null)title=meta.optString("title",title);
                }
                if(id!=version.get())return;
                var exam=new History.Entry(destination,title,next.total(),attachments.size());
                Call pending=OpenAi.request(client,credential,context+focus,next,attachments,destination,sources,numbering);
                call=pending;
                if(id!=version.get()){pending.cancel();return;}
                history.save(exam);
                List<OpenAi.Answer> answers=OpenAi.receive(pending,attachments.size());
                exam.answers.addAll(answers);history.save(exam);
                if(!sources.isEmpty()){
                    var attached=new java.util.HashSet<>(prefs.getStringSet("attached_"+destination,java.util.Collections.<String>emptySet()));
                    attached.addAll(sources);
                    prefs.edit().putStringSet("attached_"+destination,attached).apply();
                }
                publish(id,new Result(null,null,answers,context));
            }catch(OpenAi.Problem e){
                publish(id,new Result(null,e.getMessage(),null,context));
            }catch(JSONException e){
                publish(id,new Result(null,"La respuesta llegó en un formato inesperado. Las fotos se conservan.",null,context));
            }catch(IOException e){
                String reason=e instanceof java.io.InterruptedIOException?"Se agotó el tiempo de espera.":"No se pudo completar la conexión.";
                publish(id,new Result(null,reason+" Comprueba internet antes de reintentar. La consulta anterior podría haberse procesado.",null,context));
            }catch(Exception e){
                publish(id,new Result(null,"No se pudo preparar la consulta. Revisa la clave y las preguntas.",null,context));
            }finally{call=null;}
        });
    }
    private void publish(int id,Result state){
        new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
            if(version.get()==id)result.setValue(state);
        });
    }
    void reset(){
        version.incrementAndGet();
        Call running=call;if(running!=null)running.cancel();
        paused=false;initialRemaining=-1;initialLast=-1;confirmation.clear();album.clear();submitted=-1;result.setValue(null);
    }
    @Override protected void onCleared(){
        version.incrementAndGet();key="";album.clear();
        Call running=call;if(running!=null)running.cancel();
        voice.close();worker.shutdownNow();
    }
}
