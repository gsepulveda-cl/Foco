package es.foco.lector;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.zip.*;
import org.json.*;
import org.vosk.Model;
import org.vosk.Recognizer;

/** Listen only during a visible scan or its confirmation. No microphone data leaves this class. */
final class Voice {
    private static final String MODEL="vosk-model-small-es-0.42";
    private static final int RATE=16000;
    private Phrases.Plan active;
    private final ExecutorService audio=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile int version;
    private boolean running;
    private Model model;

    static Model load(Context app)throws IOException{
        File base=app.getNoBackupFilesDir(),dir=new File(base,MODEL);
        File ready=new File(dir,".ready");
        if(!ready.isFile()){
            String prefix=dir.getCanonicalPath()+File.separator;
            try(var zip=new ZipInputStream(new BufferedInputStream(app.getAssets().open(MODEL+".zip")))){
                byte[] block=new byte[65536];
                ZipEntry item;
                while((item=zip.getNextEntry())!=null){
                    if(item.isDirectory())continue;
                    File dest=new File(base,item.getName());
                    if(!dest.getCanonicalPath().startsWith(prefix))throw new IOException("Unexpected model path");
                    dest.getParentFile().mkdirs();
                    try(var out=new BufferedOutputStream(new FileOutputStream(dest))){
                        int n;
                        while((n=zip.read(block))!=-1)out.write(block,0,n);
                    }
                }
            }
        }
        org.vosk.LibVosk.vosk_set_log_level(-1);
        var opened=new Model(dir.getAbsolutePath());
        try{ready.createNewFile();}catch(IOException ignored){}
        return opened;
    }
    static String unknown(Model model,String text){
        var lookup=com.sun.jna.NativeLibrary.getInstance("vosk").getFunction("vosk_model_find_word");
        for(String word:Phrases.clean(text).split(" ")){
            if(lookup.invokeInt(new Object[]{model.getPointer(),word})<0)return word;
        }
        return "";
    }
    void validate(Context context,String text,java.util.function.Consumer<String> result){
        Context app=context.getApplicationContext();
        audio.execute(()->{
            try{
                if(model==null)model=load(app);
                String bad=unknown(model,text);
                main.post(()->result.accept(bad.isEmpty()?null:"El reconocimiento local no conoce «"+bad+"». Prueba otra palabra."));
            }catch(Exception|LinkageError e){
                main.post(()->result.accept("No se pudo cargar el modelo de voz. Inténtalo de nuevo."));
            }
        });
    }
    static Recognizer decoder(Model model,Phrases.Plan plan)throws IOException{
        var list=new java.util.LinkedHashSet<String>();
        if(!plan.photo().isEmpty())list.add(plan.photo());
        if(!plan.send().isEmpty())list.add(plan.send());
        java.util.Collections.addAll(list,"no enviar","foto enviar","foco cancelar","foco enviar","foco capturar","[unk]");
        if(plan.numbered()){
            list.add("pregunta una");list.add("una");
            for(int n=1;n<=999;n++){
                String s=Phrases.spell(n);
                list.add(s);list.add("pregunta "+s);
            }
        }
        var decoder=new Recognizer(model,RATE,new JSONArray(list).toString());
        decoder.setWords(true);
        return decoder;
    }
    static int command(String json,Phrases.Plan plan){
        try{
            var utterance=new JSONObject(json);
            String text=utterance.optString("text").trim();
            int hit=plan.match(text);
            if(hit==Phrases.NONE||text.contains("[unk]"))return Phrases.NONE;
            var words=utterance.getJSONArray("result");
            if(words.length()!=Phrases.length(text))return Phrases.NONE;
            for(int i=0;i<words.length();i++){
                double score=words.getJSONObject(i).optDouble("conf",0);
                if(!(score>=0.80))return Phrases.NONE;
            }
            return hit;
        }catch(JSONException invalid){return Phrases.NONE;}
    }
    void start(Context context,Phrases.Plan plan,Runnable ready,java.util.function.IntConsumer action,Runnable failed){
        if(running&&plan.equals(active))return;
        active=plan;
        Context app=context.getApplicationContext();
        running=true;
        int id=++version;
        audio.execute(()->{
            try{
                if(id!=version)return;
                if(model==null)model=load(app);
                if(id!=version)return;
                try(var decoder=decoder(model,plan)){
                    if(app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                        throw new SecurityException();
                    int mono=AudioFormat.CHANNEL_IN_MONO,pcm=AudioFormat.ENCODING_PCM_16BIT;
                    int size=AudioRecord.getMinBufferSize(RATE,mono,pcm);
                    if(size<=0)throw new IOException();
                    if(id!=version)return;
                    AudioRecord mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,RATE,mono,pcm,Math.max(8192,size*2));
                    try{
                        mic.startRecording();
                        if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException();
                        main.post(()->{if(id==version)ready.run();});
                        short[] data=new short[1600];
                        while(id==version){
                            int n=mic.read(data,0,data.length);
                            if(n<=0)throw new IOException();
                            if(decoder.acceptWaveForm(data,n)){
                                int hit=command(decoder.getResult(),plan);
                                if(hit!=Phrases.NONE)main.post(()->{if(id==version)action.accept(hit);});
                            }
                        }
                    }finally{mic.release();}
                }
            }catch(Exception|LinkageError e){
                main.post(()->{if(id==version){running=false;failed.run();}});
            }
        });
    }
    void stop(){version++;running=false;}
    void close(){
        stop();
        audio.execute(()->{if(model!=null){model.close();model=null;}});
        audio.shutdown();
    }
}
