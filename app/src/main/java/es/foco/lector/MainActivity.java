package es.foco.lector;

import static es.foco.lector.Session.Screen.*;
import androidx.lifecycle.ViewModelProvider;
import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.camera.view.PreviewView;
import androidx.core.view.*;

public final class MainActivity extends ComponentActivity {
    private static final int INK=0xff101616, WHITE=0xfff3f7ef, SOFT=0xffb5c4c1,
        GREEN=0xffbdf783, PANEL=0xff202d2d, MUTED=0xff334441;
    private static final int FULL=-1, WRAP=-2;

    private Library library;
    private SharedPreferences prefs;
    private Session session;
    private Reader reader;
    private boolean taking;
    private int shotId,rejections;
    private long retryAfter;
    private void invalidateShot(){shotId++;taking=false;retryAfter=0;rejections=0;}
    private TextView status,count,keyButton,countdown,initial;
    private TextView endButton;
    private ImageButton pauseButton,shutter;
    private final FocusGate focus=new FocusGate();
    private boolean voiceReady;
    private int spoken;
    private TextView progressNumber;
    private long firstMotion;
    private int stableIndex=-1;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable tick=this::tickOnce;
    private int startSeconds(){return prefs.getBoolean("delayed",false)?prefs.getInt("startSeconds",5):0;}
    private boolean foreground,waiting,modal;
    private float wideRatio=-1f;
    private LinearLayout root;
    private final Motion motion=new Motion();
    private long lastShot;
    private boolean seenStable;
    private int delay(){return prefs.getInt("finishSeconds",15);}
    private boolean original(){return prefs.getBoolean("originalJpeg",true);}
    private boolean auto(){return prefs.getBoolean("auto",true);}
    private boolean jump(){return prefs.getBoolean("jump",true);}
    private ApiOptions options(){return ApiOptions.read(prefs);}
    private String topic(){
        return prefs.getBoolean("sources",true)&&!library.list().isEmpty()?prefs.getString("topic","").trim():"";
    }
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private LinearLayout box(boolean horizontal){
        var l=new LinearLayout(this);
        l.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(horizontal)l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    private void add(LinearLayout p, View v,int w,int h,float weight,int margin){
        var lp=new LinearLayout.LayoutParams(w,h,weight);
        if(p.getOrientation()==LinearLayout.HORIZONTAL)lp.leftMargin=dp(margin);else lp.topMargin=dp(margin);
        p.addView(v,lp);
    }
    private void row(View v,int margin){add(root,v,FULL,WRAP,0,margin);}
    private GradientDrawable shape(int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;
    }
    private TextView label(String s,int size,int color,boolean strong){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(strong)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        t.setIncludeFontPadding(false);return t;
    }
    private TextView action(String s,boolean primary,Runnable f){
        TextView t=label(s,15,primary?INK:WHITE,true);
        t.setGravity(Gravity.CENTER);t.setMinHeight(dp(46));t.setPadding(dp(10),dp(8),dp(10),dp(8));
        t.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x334f8068),shape(primary?GREEN:PANEL,15),null));
        t.setOnClickListener(v->f.run());t.setFocusable(true);return t;
    }
    private void canvas(){
        root=box(false);root.setBackgroundColor(INK);
        ViewCompat.setOnApplyWindowInsetsListener(root,(v,insets)->{
            var pad=insets.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout()|WindowInsetsCompat.Type.ime());
            v.setPadding(dp(18)+pad.left,dp(10)+pad.top,dp(18)+pad.right,dp(14)+pad.bottom);
            return insets;
        });
        setContentView(root);
    }

    private ImageButton icon(int id,String alt,Runnable click){
        var v=new ImageButton(this);v.setImageResource(id);v.setContentDescription(alt);
        v.setPadding(dp(10),dp(10),dp(10),dp(10));v.setBackground(shape(0xde182323,26));
        v.setOnClickListener(x->click.run());return v;
    }
    private void heading(String title,Runnable back,boolean config){
        var head=box(true);
        add(head,icon(R.drawable.back,"Volver",back),dp(44),dp(44),0,0);
        add(head,label(title,23,WHITE,true),0,WRAP,1,12);
        if(config)add(head,icon(R.drawable.settings,"Configuración",this::settings),dp(44),dp(44),0,6);
        row(head,0);
    }
    private LinearLayout scrolling(){
        ScrollView scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        var body=box(false);body.setPadding(0,0,0,dp(12));scroll.addView(body);
        add(root,scroll,FULL,0,1,12);return body;
    }
    private void inset(View v,boolean above){
        ViewCompat.setOnApplyWindowInsetsListener(v,(view,insets)->{
            var safe=insets.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout());
            view.setPadding(dp(16)+safe.left,above?safe.top+dp(10):0,dp(16)+safe.right,above?0:safe.bottom+dp(14));
            return insets;
        });
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        library=new Library(this);prefs=getPreferences(MODE_PRIVATE);
        session=new ViewModelProvider(this).get(Session.class);
        session.setup(this);
        getOnBackPressedDispatcher().addCallback(this,new OnBackPressedCallback(true){
            @Override public void handleOnBackPressed(){back();}
        });
        session.result.observe(this,state->{if(session.screen==ANSWERS && state!=null)answers(state);});
        session.notice.observe(this,msg->{
            if(msg==null)return;
            session.configuring=false;session.notice.setValue(null);
            session.sourceRevision++;
            render();
            new AlertDialog.Builder(this).setTitle("OpenAI").setMessage(msg).setPositiveButton("Listo",null).show();
        });
        render();
        if(session.screen==SCAN&&checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.CAMERA},10);
    }
    private void render(){
        if(session.configuring){loading();return;}
        switch(session.screen){
            case VOICE -> voiceSettings();
            case HISTORY -> history();
            case DETAIL -> detail();
            case CONFIRM -> drawConfirmation();
            case SCAN -> scan();
            case SETTINGS -> drawSettings();
            case REVIEW -> review();
            case ANSWERS -> {if(session.result.getValue()==null)review();else answers(session.result.getValue());}
        }
    }
    private void back(){
        if(session.configuring)return;
        switch(session.screen){
            case CONFIRM -> cancelSend();
            case DETAIL -> history();
            case VOICE -> {session.screen=SETTINGS;drawSettings();}
            case HISTORY -> {
                if(session.selecting){session.selecting=false;session.marked.clear();history();}
                else{session.screen=SETTINGS;drawSettings();}
            }
            case SCAN -> {if(session.album.size()==0)finish();else review();}
            case REVIEW -> scan();
            case SETTINGS -> {
                if(session.returnTo==SCAN&&session.album.size()==0){session.initialRemaining=-1;session.initialLast=-1;}
                session.screen=session.returnTo;render();
            }
            case ANSWERS -> {if(!session.busy())review();else toast("La consulta sigue en curso.");}
        }
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] grants){
        super.onRequestPermissionsResult(code,p,grants);
        if(code==10 && session.screen==SCAN)scan();
        if(code>=11&&code<=13){
            boolean ok=checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
            prefs.edit().putBoolean(code==11?"voiceSend":code==12?"voicePhoto":"voiceNumbers",ok).apply();
            if(session.screen==VOICE)voiceSettings();
            if(!ok)toast("Activa el permiso de micrófono para usar el comando.");
        }
    }
    @Override protected void onResume(){
        super.onResume();foreground=true;resetMotion();
        if(session.screen==CONFIRM)runTimer();
        syncVoice();
        if(session.screen==SCAN && reader==null && checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)scan();
    }
    @Override protected void onPause(){
        invalidateShot();foreground=false;session.initialLast=-1;stopVoice();
        session.confirmation.pause(SystemClock.elapsedRealtime());handler.removeCallbacks(tick);
        super.onPause();
    }
    @Override protected void onDestroy(){handler.removeCallbacks(tick);stopCamera();super.onDestroy();}
    private void stopCamera(){stopVoice();releasePreview();}
    private void releasePreview(){
        invalidateShot();
        if(reader!=null)reader.stop();reader=null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void resetMotion(){invalidateShot();spoken=0;motion.reset();lastShot=0;firstMotion=0;stableIndex=-1;focus.reset();waiting=false;seenStable=false;}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private void scan(){
        stopCamera();resetMotion();
        if(session.screen==SETTINGS&&session.album.size()==0){session.initialRemaining=-1;session.initialLast=-1;}
        session.screen=SCAN;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        var finder=new FrameLayout(this);finder.setBackgroundColor(INK);
        setContentView(finder);
        if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED){
            PreviewView view=new PreviewView(this);
            view.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
            view.setScaleType((original()||prefs.getBoolean("fullSensor",true))?PreviewView.ScaleType.FIT_CENTER:PreviewView.ScaleType.FILL_CENTER);
            finder.addView(view,new FrameLayout.LayoutParams(FULL,FULL));
            reader=new Reader(this,view);
        }else{
            var allow=action("Dar acceso a la cámara",true,()->startActivity(new Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))));
            finder.addView(allow,new FrameLayout.LayoutParams(WRAP,WRAP,Gravity.CENTER));
        }
        initial=label("",60,GREEN,true);initial.setGravity(Gravity.CENTER);initial.setBackground(shape(0xd9101918,65));
        initial.setVisibility(View.GONE);
        finder.addView(initial,new FrameLayout.LayoutParams(dp(128),dp(128),Gravity.CENTER));
        var topBar=box(true);inset(topBar,true);
        topBar.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        var info=box(false);
        info.setBackground(shape(0xe8101918,20));info.setPadding(dp(15),dp(8),dp(15),dp(9));
        info.setOnClickListener(v->review());info.setFocusable(true);
        count=label("",18,GREEN,true);
        status=label("",13,WHITE,true);status.setMaxWidth(dp(202));
        status.setMaxLines(2);status.setEllipsize(TextUtils.TruncateAt.END);
        add(info,count,WRAP,WRAP,0,0);add(info,status,WRAP,WRAP,0,2);
        progressNumber=label("",14,WHITE,true);
        add(info,progressNumber,WRAP,WRAP,0,3);
        add(topBar,info,WRAP,WRAP,0,0);
        add(topBar,new View(this),0,1,1,0);
        add(topBar,icon(R.drawable.settings,"Configuración",this::settings),dp(46),dp(46),0,6);
        finder.addView(topBar,new FrameLayout.LayoutParams(FULL,WRAP,Gravity.TOP));
        var dock=box(true);inset(dock,false);dock.setGravity(Gravity.CENTER);
        pauseButton=icon(R.drawable.pause,"Pausar captura",this::togglePause);
        pauseButton.setBackground(shape(0xf0233332,24));
        add(dock,pauseButton,dp(48),dp(48),0,0);
        shutter=null;
        if(!auto()){
            shutter=icon(R.drawable.shutter,"Capturar",()->{
                if(!session.paused&&!waiting){requestShot(0);}
            });
            shutter.setPadding(dp(3),dp(3),dp(3),dp(3));shutter.setBackground(shape(0xe8101918,34));
            add(dock,shutter,dp(58),dp(58),0,10);
        }
        endButton=action("Finalizar",true,this::finishCapture);
        endButton.setTextSize(19);endButton.setSingleLine(true);endButton.setGravity(Gravity.CENTER);
        endButton.setAutoSizeTextTypeUniformWithConfiguration(13,19,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        endButton.setPadding(dp(15),0,dp(15),0);
        endButton.setCompoundDrawablesWithIntrinsicBounds(R.drawable.done,0,0,0);
        endButton.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(INK));
        endButton.setCompoundDrawablePadding(dp(6));
        endButton.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x334f8068),shape(GREEN,30),null));
        add(dock,endButton,dp(156),dp(60),0,auto()?16:10);
        finder.addView(dock,new FrameLayout.LayoutParams(FULL,WRAP,Gravity.BOTTOM));
        refresh();showCaptureState();
        if(reader!=null)reader.start(prefs.getBoolean("wide",false),original());
    }
    void lenses(float min,boolean selected){wideRatio=min;}
    void unavailableWide(){
        prefs.edit().putBoolean("wide",false).apply();
        toast("Gran angular no disponible. Se usará la cámara principal.");
        if(session.screen==SCAN)scan();
    }
    private void refresh(){
        int n=session.album.size();
        endButton.setEnabled(n>0);
        endButton.setAlpha(n>0?1f:0.46f);
        count.setText(n+(n==1?" foto":" fotos")+(voiceReady?" · Voz":""));
        int highest=session.album.highest(),target=options().total();
        progressNumber.setVisibility(highest>0||numbered()?View.VISIBLE:View.GONE);
        int parts=session.album.parts(highest);
        progressNumber.setText("Pregunta "+highest+(target>0?" de "+target:"")+(parts>1?" · "+parts+" partes":""));
    }
    void togglePause(){
        if(session.screen!=SCAN||modal)return;
        session.paused=!session.paused;
        session.initialLast=-1;
        resetMotion();
        showCaptureState();
    }
    private void showCaptureState(){
        boolean paused=session.paused;
        pauseButton.setImageResource(paused?R.drawable.resume_capture:R.drawable.pause);
        pauseButton.setContentDescription(paused?"Reanudar captura":"Pausar captura");
        if(shutter!=null){shutter.setEnabled(!paused);shutter.setAlpha(paused?0.4f:1f);}
        initial.setVisibility(View.GONE);
        status.setTextColor(paused?0xffffd795:WHITE);
        status.setText(paused?"En pausa":auto()?"Apunta al monitor":"Pulsa para capturar");
        syncVoice();
    }
    private boolean enabled(String key){
        return prefs.getBoolean(key,false)&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
    }
    private boolean numbered(){return enabled("voiceNumbers");}
    private String phrase(boolean photo){
        return prefs.getString(photo?"photoPhrase":"sendPhrase",photo?Phrases.PHOTO:Phrases.SEND);
    }
    private Phrases.Plan voicePlan(){
        return new Phrases.Plan(enabled("voicePhoto")?phrase(true):"",enabled("voiceSend")?phrase(false):"",numbered());
    }
    private void stopVoice(){
        session.voice.stop();
        if(voiceReady&&session.screen==SCAN&&count!=null){voiceReady=false;refresh();}
        voiceReady=false;
    }
    private void syncVoice(){
        boolean send=enabled("voiceSend");
        boolean camera=session.screen==SCAN&&!session.paused&&checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;
        boolean listen=(session.screen==CONFIRM&&send)||(camera&&(send||enabled("voicePhoto")||numbered()));
        if(!foreground||!listen){
            stopVoice();return;
        }
        session.voice.start(this,voicePlan(),()->{
            voiceReady=true;
            if(session.screen==SCAN)refresh();
        },this::heard,()->{
            stopVoice();toast("Micrófono no disponible. Puedes usar Finalizar.");
        });
    }
    void heard(int action){
        if(action==Phrases.SUBMIT){voiceSend();return;}
        if(!foreground||modal||session.screen!=SCAN||session.paused||session.busy())return;
        if(action==Phrases.SNAP){
            if(!enabled("voicePhoto"))return;
        }else if(action<1||action>999||!numbered())return;
        int target=options().total();
        if(action>0&&target>0&&action>target){toast("La última pregunta configurada es la "+target+".");return;}
        if(waiting&&action!=spoken){toast("Espera a que termine el enfoque.");return;}
        requestShot(action);
    }
    private void requestShot(int question){
        if(taking){
            if(!waiting&&question>0){spoken=question;waiting=true;status.setText("Guardando pregunta "+question+"…");}
            return;
        }
        if(!waiting){
            spoken=question;waiting=true;focus.reset();lastShot=0;
        }
        status.setText(focusMessage());
    }
    private String focusMessage(){
        return (spoken>0?"Pregunta "+spoken+" · ":"")+(focus.retrying()?"Ajustando enfoque…":"Enfocando…");
    }
    private void prepareFocus(long now){
        focus.ensure(now,id->{
            if(reader==null)focus.fixed(id,now);
            else reader.focus(focus,id);
        });
    }
    void refocus(){
        if(session.screen==SCAN&&foreground&&!session.paused&&!taking){
            retryAfter=0;status.setText("Enfocando la zona elegida…");
            focus.reset();prepareFocus(SystemClock.elapsedRealtime());
        }
    }
    void voiceSend(){
        if(!foreground||modal||!enabled("voiceSend")||session.busy())return;
        if(session.screen==SCAN&&(waiting||taking)){toast("Espera a que termine la captura.");return;}
        if(session.screen==CONFIRM){confirmNow();return;}
        if(session.screen!=SCAN||session.paused)return;
        if(session.album.size()==0){toast("Aún no hay fotos.");return;}
        if(session.key.isEmpty()){toast("Configura la clave de API para enviar.");return;}
        if(session.submitted==session.album.revision){
            toast("Este lote ya se procesó. Toca el contador para revisarlo.");return;
        }
        if(session.confirmation.declined(session.album.revision)){
            toast("Envío cancelado. Revisa el lote para enviarlo manualmente.");return;
        }
        submit(false);
    }
    void failure(String reason){if(session.screen==SCAN&&!session.paused)status.setText(reason);}
    void frame(Motion.Pattern pattern,long now,java.util.function.BooleanSupplier sharp,java.util.function.Supplier<byte[]> photo){
        if(session.screen!=SCAN||!foreground||modal||session.paused||taking||now<retryAfter)return;
        long still=motion.stableMillis(pattern,now);
        boolean manual=!auto();
        if(still==0){
            seenStable=false;
            if(pattern.usable||firstMotion==0)focus.motion();
            if(firstMotion==0)firstMotion=now;
            if(now-firstMotion>=1600)lastShot=0;
        }
        if(!pattern.usable){
            session.initialLast=-1;initial.setVisibility(View.GONE);
            if(waiting)prepareFocus(now);
            status.setText(waiting?focusMessage():"Encuadra las preguntas");return;
        }
        if((waiting||(!seenStable&&!manual))&&still>=260)prepareFocus(now);
        if(session.album.size()==0&&startSeconds()>0&&(!manual||waiting)){
            if(session.initialRemaining<0)session.initialRemaining=startSeconds()*1000L;
            if(session.initialLast>=0)session.initialRemaining=Math.max(0,session.initialRemaining-Math.max(0,Math.min(1000,now-session.initialLast)));
            session.initialLast=now;
            if(session.initialRemaining>0){
                initial.setText(""+((session.initialRemaining+999)/1000));
                initial.setVisibility(View.VISIBLE);status.setText("Primera foto");return;
            }
        }
        initial.setVisibility(View.GONE);
        if(still<550){
            status.setText(waiting?focusMessage():manual?"Pulsa para capturar":"Estabilizando…");return;
        }
        if(waiting||!seenStable){
            int question=spoken;
            boolean force=waiting&&question==0;
            int match=session.album.find(pattern);
            if(question>0&&match>=0&&session.album.number(match)!=0&&session.album.number(match)!=question)
                match=-1;
            if(question==0&&!force&&match<0&&manual){status.setText("Pulsa para capturar");return;}
            if((waiting||match<0)&&!focus.clear(now,sharp)){
                status.setText(focusMessage());return;
            }
            if(still<1050){status.setText("Estabilizando…");return;}
            if(reader!=null&&photo==null&&(waiting||match<0)){
                // A voice number can follow an automatic shot of the same page. Refresh its JPEG.
                takeStill(pattern,question,force?-1:match);
                return;
            }
            if(force||match<0){
                if(photo==null)return;
                byte[] bytes=photo.get();
                if(bytes==null){failure("Falló la foto. Vuelve a encuadrar.");return;}
                if(!session.album.add(bytes,pattern)){
                    toast(session.album.problem);
                    review();return;
                }
                refresh();
            }
            waiting=false;spoken=0;
            int current=force||match<0?session.album.size()-1:match;
            if(question>0){
                session.album.label(current,question);
                refresh();lastShot=now;
            }
            if(lastShot==0||current!=stableIndex||firstMotion!=0&&now-firstMotion>3000)lastShot=now;
            stableIndex=current;firstMotion=0;seenStable=true;
        }
        if(session.album.size()==0||lastShot==0)return;
        if(session.album.revision==session.submitted||session.confirmation.declined(session.album.revision)){
            status.setText("Ya capturada · Toca para revisar");return;
        }
        if(numbered()&&options().total()>0&&session.album.number(stableIndex)!=options().total()){
            status.setText(voiceReady?"Di el número de pregunta":"Esperando voz · Finalizar");return;
        }
        int remaining=Motion.remaining(now-lastShot,delay());
        if(remaining>0){
            status.setText((jump()&&!session.key.isEmpty()?"Confirmar":"Revisar")+" en "+remaining+" s · Sin avance");
        }else finishCapture();
    }
    private void takeStill(Motion.Pattern pattern,int question,int replace){
        final int ticket=++shotId;
        taking=true;status.setText("Mantén la página quieta…");
        reader.take(session.album,(file,error)->{
            if(ticket!=shotId||session.screen!=SCAN||!foreground||session.paused){
                session.album.cancel(file);return;
            }
            taking=false;
            long now=SystemClock.elapsedRealtime();
            if(file==null){
                focus.reset();motion.reset();seenStable=false;lastShot=0;
                rejections++;retryAfter=now+1150;
                String hint=rejections<2?"Foto borrosa · Reenfocando…":"Toca el texto para enfocar";
                status.setText(error==null?hint:error);
                if(error!=null&&rejections==2)toast(error);
                return;
            }
            if(!session.album.commit(file,pattern,replace)){
                toast(session.album.problem);review();return;
            }
            int current=replace>=0?replace:session.album.size()-1;
            int label=question>0?question:spoken;
            if(label>0)session.album.label(current,label);
            rejections=0;waiting=false;spoken=0;refresh();
            stableIndex=current;seenStable=true;firstMotion=0;lastShot=now;
            status.setText("Foto guardada");
        });
    }
    void finishCapture(){
        if(session.screen!=SCAN||session.album.size()==0)return;
        if(waiting||taking){toast("Espera a que la foto esté nítida o pausa la captura.");return;}
        if(jump()&&!session.key.isEmpty()&&session.submitted!=session.album.revision
            &&session.confirmation.start(session.album.revision)){
            session.screen=CONFIRM;drawConfirmation();
        }else review();
    }
    private void drawConfirmation(){
        releasePreview();canvas();getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        heading("Confirmar envío",this::cancelSend,false);
        var strip=new HorizontalScrollView(this);strip.setFillViewport(true);
        var group=box(true);group.setGravity(Gravity.CENTER);strip.addView(group);
        int n=session.album.size();
        for(int i=0;i<n;i++)add(group,preview(i,0,1000,true),dp(n==1?246:150),FULL,0,i==0?0:10);
        add(root,strip,FULL,0,1,12);
        countdown=label("",23,GREEN,true);countdown.setGravity(Gravity.CENTER);row(countdown,10);
        var sub=label(n+(n==1?" foto":" fotos")+" · OpenAI · "+(session.destination().isEmpty()?"Nueva conversación":shortId(session.destination())),14,SOFT,false);
        sub.setGravity(Gravity.CENTER);row(sub,7);
        var buttons=box(true);
        add(buttons,action("No enviar",false,this::cancelSend),0,WRAP,1,0);
        add(buttons,action("Enviar ahora",true,this::confirmNow),0,WRAP,1,10);
        row(buttons,14);
        if(foreground){runTimer();syncVoice();}
    }
    private void runTimer(){
        handler.removeCallbacks(tick);
        session.confirmation.resume(SystemClock.elapsedRealtime());tickOnce();
    }
    private void tickOnce(){
        if(!foreground||session.screen!=CONFIRM||!session.confirmation.open())return;
        long left=session.confirmation.left(SystemClock.elapsedRealtime());
        if(left<=0){confirmNow();return;}
        countdown.setText("Envío automático en "+((left+999)/1000)+" s");
        handler.postDelayed(tick,Math.min(left,200));
    }
    void cancelSend(){
        if(session.screen!=CONFIRM)return;
        handler.removeCallbacks(tick);session.confirmation.decline();review();
    }
    void confirmNow(){
        if(!foreground||session.screen!=CONFIRM||!session.confirmation.accept(session.album.revision))return;
        handler.removeCallbacks(tick);submit(false);
    }
    private void settings(){
        if(session.busy())return;
        session.returnTo=session.screen;session.screen=SETTINGS;
        stopCamera();drawSettings();
    }
    private LinearLayout section(LinearLayout body,String name){
        var title=label(name,14,GREEN,true);
        add(body,title,FULL,WRAP,0,14);
        var block=box(false);block.setBackground(shape(PANEL,18));block.setPadding(dp(14),dp(3),dp(14),dp(3));
        add(body,block,FULL,WRAP,0,7);return block;
    }
    private void divider(LinearLayout block){
        if(block.getChildCount()>0){
            var line=new View(this);line.setBackgroundColor(MUTED);add(block,line,FULL,dp(1),0,0);
        }
    }
    private TextView setting(LinearLayout block,String name,Runnable go){
        divider(block);
        TextView item=label(name,16,WHITE,true);item.setGravity(Gravity.CENTER_VERTICAL);
        item.setMinHeight(dp(52));item.setPadding(0,dp(9),0,dp(9));
        item.setOnClickListener(v->go.run());item.setFocusable(true);
        item.setCompoundDrawablesWithIntrinsicBounds(0,0,R.drawable.next,0);
        add(block,item,FULL,WRAP,0,0);return item;
    }
    private void toggle(LinearLayout block,String text,String pref,boolean enabled,boolean available){
        divider(block);
        Switch sw=new Switch(this);sw.setText(text);sw.setTextColor(available?WHITE:SOFT);sw.setTextSize(16);
        sw.setMinHeight(dp(52));sw.setPadding(0,dp(9),0,dp(9));sw.setSwitchPadding(dp(10));
        sw.setEnabled(available);sw.setChecked(enabled);
        sw.setOnCheckedChangeListener((v,value)->{
            prefs.edit().putBoolean(pref,value).apply();
            if(pref.equals("sources")||pref.equals("useCloud"))session.sourceRevision++;
        });
        add(block,sw,FULL,WRAP,0,0);
    }
    private void hint(LinearLayout body,String message){
        TextView t=label(message,13,SOFT,false);t.setLineSpacing(dp(2),1);add(body,t,FULL,WRAP,0,8);
    }
    private String keyLabel(){return session.key.isEmpty()?"Añadir clave de API":"Clave activa · Cambiar o quitar";}
    private String targetLabel(){
        int n=options().total(),k=options().choices();
        return "Preguntas · "+(n==0?"Auto":n)+"    Opciones · "+(k==0?"Auto":k);
    }
    private void delayDialog(boolean start){
        var field=new EditText(this);field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
        field.setText(""+(start?prefs.getInt("startSeconds",5):delay()));field.setSelectAllOnFocus(true);
        var wrap=box(false);wrap.setPadding(dp(20),dp(4),dp(20),0);wrap.addView(field);
        var dialog=new AlertDialog.Builder(this).setTitle(start?"Retardo inicial":"Segundos sin avance")
            .setMessage(start?"Elige de 1 a 120 segundos para la primera foto.":"Elige de 5 a 120 segundos sin avanzar para terminar.")
            .setView(wrap).setNegativeButton("Cancelar",null).setPositiveButton("Aplicar",null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int n=field.length()==0?0:Integer.parseInt(field.getText().toString());
            if(n<(start?1:5)||n>120){field.setError("Indica entre "+(start?1:5)+" y 120 segundos");return;}
            prefs.edit().putInt(start?"startSeconds":"finishSeconds",n).putBoolean("delayed",start||prefs.getBoolean("delayed",false)).apply();dialog.dismiss();drawSettings();
        });
    }
    private void topicDialog(){
        var field=new EditText(this);field.setHint("Ej. elasticidad, mínimos cuadrados");
        field.setText(prefs.getString("topic",""));field.setMaxLines(5);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(600)});
        var wrap=box(false);wrap.setPadding(dp(20),0,dp(20),0);wrap.addView(field);
        new AlertDialog.Builder(this).setTitle("Temas de consulta")
            .setMessage("Opcional. Indica los temas que deben priorizarse en las fuentes. Las fuentes locales antiguas solo se usan con temas.")
            .setView(wrap).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",(d,i)->{
                prefs.edit().putString("topic",field.getText().toString().trim()).apply();drawSettings();
            }).show();
    }
    private void modelDialog(boolean chooseModel){
        ApiOptions current=options();
        new AlertDialog.Builder(this).setTitle(chooseModel?"Modelo de OpenAI":"Nivel de razonamiento")
            .setSingleChoiceItems(chooseModel?ApiOptions.TITLES:current.levels(),
                chooseModel?current.model():current.effort()-current.first(),(d,index)->{
                    ApiOptions next=new ApiOptions(chooseModel?index:current.model(),
                        chooseModel?current.effort():index+current.first(),current.total(),current.choices());
                    prefs.edit().putInt("model",next.model()).putInt("effort",next.effort()).apply();
                    if(chooseModel&&next.effort()!=current.effort())toast("Nivel ajustado a Medio por compatibilidad.");
                    d.dismiss();drawSettings();
                }).setNegativeButton("Cancelar",null).show();
    }
    private void voiceSwitch(LinearLayout block,String title,String pref,int code){
        divider(block);
        Switch sw=new Switch(this);sw.setText(title);sw.setTextSize(17);sw.setTextColor(WHITE);
        sw.setMinHeight(dp(54));sw.setSwitchPadding(dp(12));sw.setChecked(enabled(pref));
        sw.setOnCheckedChangeListener((v,on)->{
            if(on&&code==13&&(Phrases.number(phrase(true))>0||Phrases.number(phrase(false))>0)){
                sw.setChecked(false);toast("Cambia primero la frase que coincide con un número.");return;
            }
            if(on&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},code);
            else prefs.edit().putBoolean(pref,on).apply();
        });
        add(block,sw,FULL,WRAP,0,0);
    }
    private void voiceSettings(){
        session.screen=VOICE;
        canvas();heading("Control por voz",this::back,false);
        var body=scrolling();
        hint(body,"Usa frases distintas de 1 a 5 palabras. El micrófono se apaga al pausar y al salir de la captura o la confirmación.");
        var photo=section(body,"CÁMARA");
        voiceSwitch(photo,"Tomar foto","voicePhoto",12);
        setting(photo,"«"+phrase(true)+"»",()->editPhrase(true));
        hint(body,"Puedes tomar fotos por voz en modo manual o automático.");
        var nums=section(body,"NÚMERO DE PREGUNTA");
        voiceSwitch(nums,"Capturar al decir el número","voiceNumbers",13);
        int n=options().total();
        setting(nums,"Última pregunta · "+(n==0?"Sin definir":n),this::lastQuestion);
        hint(body,"Di «doce» o «pregunta doce». Para continuar la misma pregunta, desplázate y repite el número. "+
            (n>0?"Tras la última parte de la pregunta "+n+", el cierre espera "+delay()+" s sin avance.":"Si no defines la última pregunta, se mantiene el cierre por tiempo."));
        var send=section(body,"ENVÍO");
        voiceSwitch(send,"Enviar fotos","voiceSend",11);
        setting(send,"«"+phrase(false)+"»",()->editPhrase(false));
        hint(body,"Esta orden envía las fotos de inmediato y omite la confirmación. Elige una frase poco habitual.");
    }
    private void lastQuestion(){
        var field=new EditText(this);field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
        field.setHint("1 a 999");field.setSelectAllOnFocus(true);
        if(options().total()>0)field.setText(""+options().total());
        var wrap=box(false);wrap.setPadding(dp(20),dp(6),dp(20),0);wrap.addView(field);
        var d=new AlertDialog.Builder(this).setTitle("Última pregunta")
            .setMessage("Es el mismo número final que se usa en Captura. Déjalo vacío para finalizar por tiempo.")
            .setView(wrap).setPositiveButton("Guardar",null).setNegativeButton("Cancelar",null).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int n=field.length()==0?0:Integer.parseInt(field.getText().toString());
            if(field.length()>0&&n==0){field.setError("Usa un número de 1 a 999.");return;}
            prefs.edit().putInt("total",n).apply();d.dismiss();voiceSettings();
        });
    }
    private void editPhrase(boolean photo){
        var field=new EditText(this);field.setSingleLine(true);field.setSelectAllOnFocus(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setText(phrase(photo));
        var wrap=box(false);wrap.setPadding(dp(20),dp(6),dp(20),0);wrap.addView(field);
        var note=label("",14,SOFT,false);wrap.addView(note);
        var d=new AlertDialog.Builder(this).setTitle(photo?"Frase para tomar foto":"Frase para enviar")
            .setMessage("Elige de 1 a 5 palabras en español.").setView(wrap)
            .setPositiveButton("Guardar",null).setNegativeButton("Cancelar",null).setNeutralButton("Restablecer",null).show();
        var save=d.getButton(AlertDialog.BUTTON_POSITIVE);
        var reset=d.getButton(AlertDialog.BUTTON_NEUTRAL);
        reset.setOnClickListener(v->{field.setText(photo?Phrases.PHOTO:Phrases.SEND);field.selectAll();});
        Runnable update=()->{
            String value=field.getText().toString();
            String error=Phrases.error(value,phrase(!photo),prefs.getBoolean("voiceNumbers",false));
            note.setText(Phrases.length(value)+" / 5 palabras"+(error==null?"":"\n"+error));
            note.setTextColor(error==null?SOFT:0xffffcf7d);save.setEnabled(error==null);
        };
        field.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable e){update.run();}
        });update.run();
        save.setOnClickListener(v->{
            String value=field.getText().toString().trim().replaceAll("\\s+"," ");
            save.setEnabled(false);reset.setEnabled(false);field.setEnabled(false);note.setText("Comprobando vocabulario…");
            session.voice.validate(this,value,error->{
                if(!d.isShowing()||isDestroyed()||isFinishing())return;
                if(error!=null){
                    field.setEnabled(true);reset.setEnabled(true);save.setEnabled(true);
                    note.setTextColor(0xffffcf7d);note.setText(error);return;
                }
                prefs.edit().putString(photo?"photoPhrase":"sendPhrase",value).apply();d.dismiss();voiceSettings();
            });
        });
    }
    private void drawSettings(){
        canvas();heading("Configuración",this::back,false);
        var body=scrolling();
        setting(body,"Historial de exámenes",this::history);
        setting(body,"Control por voz",this::voiceSettings);
        var api=section(body,"OPENAI");
        keyButton=setting(api,keyLabel(),this::keyDialog);
        setting(api,session.destination().isEmpty()?"Destino · Nueva conversación":"Destino · "+shortId(session.destination()),this::destinationDialog);
        setting(api,"Modelo · "+options().title(),()->modelDialog(true));
        setting(api,"Razonamiento · "+options().level(),()->modelDialog(false));
        toggle(api,"Enviar tras 10 s sin confirmar","jump",jump(),true);
        hint(body,"Con clave activa, puedes cancelar durante 10 s. La API es de pago. Las fotos y respuestas quedan en la conversación de OpenAI. Desactiva el envío automático para revisar primero.");
        var capture=section(body,"CAPTURA");
        toggle(capture,"Captura automática","auto",auto(),true);
        toggle(capture,"Retardar la primera foto","delayed",prefs.getBoolean("delayed",false),true);
        setting(capture,"Temporizador inicial · "+prefs.getInt("startSeconds",5)+" s",()->delayDialog(true));
        setting(capture,"Finalizar tras "+delay()+" s sin avance",()->delayDialog(false));
        boolean canWide=wideRatio<1f;
        String lens=wideRatio<0?"Usar gran angular si está disponible":canWide?
            String.format(java.util.Locale.forLanguageTag("es"),"Gran angular · %.1f×",wideRatio):"Solo cámara principal · 1×";
        toggle(capture,lens,"wide",canWide&&prefs.getBoolean("wide",false),canWide);
        toggle(capture,"Enviar foto original","originalJpeg",original(),true);
        var originalSwitch=(Switch)capture.getChildAt(capture.getChildCount()-1);
        toggle(capture,"Mostrar el encuadre completo","fullSensor",original()||prefs.getBoolean("fullSensor",true),!original());
        var framing=(Switch)capture.getChildAt(capture.getChildCount()-1);
        framing.setOnCheckedChangeListener((v,on)->{if(!original())prefs.edit().putBoolean("fullSensor",on).apply();});
        originalSwitch.setOnCheckedChangeListener((v,on)->{
            prefs.edit().putBoolean("originalJpeg",on).apply();
            framing.setEnabled(!on);framing.setTextColor(on?SOFT:WHITE);
            framing.setChecked(on||prefs.getBoolean("fullSensor",true));
        });
        hint(body,"La foto original conserva todo el encuadre y los metadatos del JPEG de cámara. Este ajuste se aplica a las próximas fotos.");
        var target=setting(capture,targetLabel(),this::targetDialog);
        target.setTextSize(15);
        hint(body,"Para leer texto pequeño, prueba la cámara principal. Toca las letras en el visor para enfocar esa zona. Deja algo de solapamiento entre fotos. Toca el contador para revisar. Pausa y reanuda con el botón redondo. Finalizar abre la confirmación o la revisión.");
        var docs=section(body,"MATERIAL DE CONSULTA");
        setting(docs,"Fuentes en OpenAI · "+Cloud.ids(prefs).size(),this::sources);
        toggle(docs,"Adjuntar fuentes a los envíos","useCloud",prefs.getBoolean("useCloud",true),true);
        if(!library.list().isEmpty()){
            setting(docs,"Fuentes locales anteriores · "+library.list().size(),this::legacy);
            toggle(docs,"Buscar extractos locales","sources",prefs.getBoolean("sources",true),true);
        }
        setting(docs,prefs.getString("topic","").isEmpty()?"Elegir temas de consulta":"Editar temas de consulta",this::topicDialog);
        hint(body,"Las fuentes subidas se usan completas y pueden aumentar el costo. Una conversación existente conserva su contexto aunque desactives los adjuntos.");
        if(session.album.size()>0){
            add(body,action("Nueva lectura",false,this::newSession),FULL,WRAP,0,20);
        }
    }
    private void keyDialog(){
        EditText field=new EditText(this);field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        field.setSaveEnabled(false);field.setHint("sk-…");
        var wrap=box(false);wrap.setPadding(dp(20),dp(4),dp(20),0);wrap.addView(field);
        var remember=new CheckBox(this);remember.setText("Guardar cifrada en este teléfono");
        remember.setChecked(prefs.contains("credential"));wrap.addView(remember);
        if(!session.key.isEmpty())field.setHint("Vacío para mantener la actual");
        var builder=new AlertDialog.Builder(this).setTitle("Clave personal de OpenAI")
            .setMessage("Solo para uso personal en un teléfono de confianza. Con la clave activa, el envío automático puede generar cargos. Las fotos y respuestas se guardarán en OpenAI.")
            .setView(wrap).setNegativeButton("Cancelar",null).setPositiveButton("Usar clave",null);
        if(!session.key.isEmpty())builder.setNeutralButton("Quitar",(d,i)->{prefs.edit().remove("credential").apply();session.key="";keyButton.setText(keyLabel());});
        var dialog=builder.create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String token=field.getText().toString().trim();
            if(token.isEmpty())token=session.key;
            if(!token.matches("sk-[!-~]{12,}")){field.setError("Pega la clave completa de OpenAI.");return;}
            try{Vault.save(prefs,remember.isChecked()?token:"");}
            catch(Exception e){field.setError("No se pudo guardar. Desmarca la casilla para usarla solo en memoria.");return;}
            session.key=token;field.setText("");keyButton.setText(keyLabel());dialog.dismiss();
            if(session.returnTo==ANSWERS && session.result.getValue()!=null && session.result.getValue().error()!=null){
                session.result.setValue(new Session.Result(null,"Clave actualizada. Ya puedes enviar el cuestionario.",null,""));
            }
        });
    }
    private void targetDialog(){
        var fields=box(false);fields.setPadding(dp(20),dp(8),dp(20),0);
        var total=new EditText(this);var choices=new EditText(this);
        total.setHint("Número final · Auto");choices.setHint("Opciones por pregunta · Auto");
        total.setInputType(InputType.TYPE_CLASS_NUMBER);choices.setInputType(InputType.TYPE_CLASS_NUMBER);
        total.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
        choices.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1)});
        if(prefs.getInt("total",0)>0)total.setText(""+prefs.getInt("total",0));
        if(options().choices()>0)choices.setText(""+options().choices());
        fields.addView(total);fields.addView(choices);
        var dialog=new AlertDialog.Builder(this).setTitle("Numeración y alternativas")
            .setMessage("Opcional. Estos valores sirven para detectar huecos tras recibir las respuestas. Puedes terminar por tiempo o con Finalizar.")
            .setView(fields).setPositiveButton("Aplicar",null).setNegativeButton("Cancelar",null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int end=total.length()==0?0:Integer.parseInt(total.getText().toString());
            int opts=choices.length()==0?0:Integer.parseInt(choices.getText().toString());
            if(total.length()>0&&end==0){total.setError("Indica un valor de 1 a 999");return;}
            if(choices.length()>0&&(opts<2||opts>8)){choices.setError("Usa de 2 a 8");return;}
            prefs.edit().putInt("total",end).putInt("choices",opts).apply();
            dialog.dismiss();drawSettings();
        });
    }
    private void newSession(){
        modal=true;
        new AlertDialog.Builder(this).setTitle("¿Empezar de nuevo?")
            .setOnDismissListener(d->{modal=false;resetMotion();})
            .setMessage("Se cerrará la lectura actual. Se conservarán el historial, la configuración y las fuentes.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Empezar",(d,i)->{
                session.screen=SCAN;session.reset();scan();
            }).show();
    }
    private String shortId(String id){return id.length()>16?id.substring(0,8)+"…"+id.substring(id.length()-5):id;}
    private void loading(){
        canvas();var bar=new ProgressBar(this);add(root,bar,FULL,0,1,0);
        var msg=label("Actualizando en OpenAI…",18,WHITE,true);msg.setGravity(Gravity.CENTER);row(msg,10);
    }
    private void configure(Session.Job task){
        if(session.key.isEmpty()){toast("Configura tu clave de API primero.");return;}
        loading();session.configure(task);
    }
    private void destinationDialog(){
        var field=new EditText(this);field.setHint("https://api.openai.com/v1/conversations/conv_…");
        field.setText(session.destination().isEmpty()?"":Cloud.PREFIX+session.destination());
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);field.setSelectAllOnFocus(true);
        var wrap=box(false);wrap.setPadding(dp(20),0,dp(20),0);wrap.addView(field);
        var d=new AlertDialog.Builder(this).setTitle("Conversación de destino")
            .setMessage("Pega el enlace de la API o el ID conv_… del mismo proyecto. Cada lectura seguirá allí con sus fuentes. Los enlaces de chatgpt.com no son compatibles.")
            .setView(wrap).setPositiveButton("Vincular",null).setNegativeButton("Cancelar",null)
            .setNeutralButton("Nueva por examen",(x,i)->{prefs.edit().remove("conversation").apply();drawSettings();}).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String id=Cloud.parse(field.getText().toString());
            if(id.isEmpty()){field.setError("Usa un enlace de la API o un ID conv_…");return;}
            d.dismiss();
            configure(api->{
                api.get(id);prefs.edit().putString("conversation",id).apply();
                return "Conversación vinculada. Recibirá automáticamente las próximas lecturas si está activo el envío automático.";
            });
        });
    }
    private void legacy(){
        String[] items=library.list().toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle("Fuentes locales anteriores").setItems(items,(d,i)->
            new AlertDialog.Builder(this).setTitle(items[i]).setMessage("Para usar el original en OpenAI, añádelo en Fuentes en OpenAI.")
            .setPositiveButton("Quitar copia local",(x,j)->{library.remove(items[i]);session.sourceRevision++;drawSettings();})
            .setNegativeButton("Cerrar",null).show()).show();
    }
    private void sources(){
        var body=box(false);body.setPadding(dp(22),dp(10),dp(22),0);
        body.addView(label("Al elegir archivos, se subirán completos a OpenAI. Hasta 6 PDF, PPT o PPTX y 48 MB en total. Toca un archivo para desvincularlo.",15,SOFT,false));
        var scroll=new ScrollView(this);scroll.addView(body);
        var dialog=new AlertDialog.Builder(this).setTitle("Fuentes en OpenAI").setView(scroll)
            .setPositiveButton("Subir archivos",(d,i)->{
                if(session.key.isEmpty()){toast("Configura tu clave de API primero.");return;}
                Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
                    .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/pdf","application/vnd.ms-powerpoint","application/vnd.openxmlformats-officedocument.presentationml.presentation"});
                try{startActivityForResult(pick,83);}
                catch(ActivityNotFoundException ex){toast("No hay selector de archivos disponible.");}
            }).setNegativeButton("Cerrar",null).create();
        var map=Cloud.files(prefs);
        var ids=Cloud.ids(prefs);
        for(String id:ids){
            String name=map.optJSONObject(id).optString("name");
            add(body,action(name+"   ×",false,()->{
                new AlertDialog.Builder(this).setTitle("¿Desvincular esta fuente?").setMessage(name+"\nEl archivo y las conversaciones ya creadas se conservarán en OpenAI.")
                    .setPositiveButton("Desvincular",(d,i)->{
                        Cloud.forget(prefs,id);session.sourceRevision++;dialog.dismiss();drawSettings();sources();
                    }).setNegativeButton("Cancelar",null).show();
            }),FULL,WRAP,0,8);
        }
        if(!ids.isEmpty())add(body,action("Crear conversación con estas fuentes",true,()->{
            dialog.dismiss();
            new AlertDialog.Builder(this).setTitle("¿Usar como destino?")
                .setMessage("Se creará una conversación con estas fuentes. Las próximas lecturas se enviarán allí hasta cambiar el destino.")
                .setPositiveButton("Crear y vincular",(d,i)->configure(api->{
                    String id=api.create("Fuentes · "+History.date(System.currentTimeMillis()),ids);
                    prefs.edit().putString("conversation",id).putStringSet("attached_"+id,new java.util.HashSet<>(ids)).apply();
                    return "Conversación vinculada. Puedes consultar el enlace en Destino.\n\n"+Cloud.PREFIX+id;
                })).setNegativeButton("Cancelar",null).show();
        }),FULL,WRAP,0,14);
        dialog.show();
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode!=83||resultCode!=RESULT_OK||data==null)return;
        var uris=new java.util.ArrayList<Uri>();
        if(data.getClipData()!=null){
            for(int j=0;j<data.getClipData().getItemCount();j++)uris.add(data.getClipData().getItemAt(j).getUri());
        }else if(data.getData()!=null)uris.add(data.getData());
        configure(api->{
            StringBuilder report=new StringBuilder();
            for(Uri uri:uris){
                try{report.append(api.upload(getApplicationContext(),prefs,uri));}
                catch(OpenAi.Problem e){report.append(e.getMessage());}
                catch(Exception e){report.append("No se pudo subir un archivo. Revisa la conexión y la clave.");}
                report.append("\n");
            }
            return report.toString().trim();
        });
    }

    private static final java.util.concurrent.ExecutorService thumbnails=java.util.concurrent.Executors.newFixedThreadPool(2);
    private ImageView preview(int index,int top,int bottom,boolean thumb){
        int angle=Album.rotation(session.album.get(index));
        String jpeg=session.album.get(index).getAbsolutePath();
        var view=new ImageView(this);
        view.setContentDescription("Foto "+(index+1));
        view.setAdjustViewBounds(true);view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setMinimumHeight(dp(90));
        var ref=new java.lang.ref.WeakReference<ImageView>(view);
        int limit=thumb?480:900;
        view.post(()->thumbnails.execute(()->{
            if(ref.get()==null)return;
            BitmapFactory.Options decode=new BitmapFactory.Options();
            decode.inJustDecodeBounds=true;BitmapFactory.decodeFile(jpeg,decode);
            decode.inSampleSize=1;
            while(Math.max(decode.outWidth,decode.outHeight)/decode.inSampleSize>limit)decode.inSampleSize*=2;
            decode.inJustDecodeBounds=false;
            Bitmap original=ZoomPhoto.orient(BitmapFactory.decodeFile(jpeg,decode),angle);
            if(original==null)return;
            int y=Math.max(0,top-20)*original.getHeight()/1000;
            int end=Math.min(1000,bottom+20)*original.getHeight()/1000;
            var part=Bitmap.createBitmap(original,0,y,original.getWidth(),Math.max(1,end-y));
            if(original!=part)original.recycle();
            new Handler(Looper.getMainLooper()).post(()->{
                var target=ref.get();
                if(target!=null&&target.isAttachedToWindow())target.setImageBitmap(part);
                else part.recycle();
            });
        }));
        return view;
    }
    private void showPhoto(int index){
        var viewer=new android.app.Dialog(this,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        var frame=new FrameLayout(this);frame.setBackgroundColor(Color.BLACK);
        var picture=new ZoomPhoto(this,session.album.get(index));
        frame.addView(picture,new FrameLayout.LayoutParams(FULL,FULL));
        var head=box(true);head.setPadding(dp(14),dp(12),dp(14),dp(12));
        add(head,icon(R.drawable.back,"Cerrar",viewer::dismiss),dp(46),dp(46),0,0);
        var title=label("Foto "+(index+1)+" · "+picture.dimensions,14,WHITE,true);
        title.setPadding(dp(13),dp(9),dp(13),dp(9));title.setBackground(shape(0xdd101918,18));
        add(head,title,WRAP,WRAP,0,8);
        frame.addView(head,new FrameLayout.LayoutParams(FULL,WRAP,Gravity.TOP));
        viewer.setContentView(frame);viewer.setOnDismissListener(d->picture.release());viewer.show();
    }
    private void showQuestion(OpenAi.Answer answer){
        if(answer.first()==0||answer.last()>session.album.size())return;
        var list=box(false);var scroll=new ScrollView(this);scroll.addView(list);
        for(int i=answer.first();i<=answer.last();i++){
            final int index=i-1;
            var picture=preview(index,i==answer.first()?answer.top():0,i==answer.last()?answer.bottom():1000,false);
            picture.setOnClickListener(v->showPhoto(index));
            add(list,picture,FULL,WRAP,0,6);
        }
        new AlertDialog.Builder(this).setTitle("Pregunta "+answer.number()+" · Zona aproximada")
            .setView(scroll).setPositiveButton("Cerrar",null).show();
    }
    private void editNumber(int index){
        var field=new EditText(this);field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
        int value=session.album.number(index);
        if(value>0)field.setText(""+value);
        field.setHint("Número de pregunta");field.setSelectAllOnFocus(true);
        var wrap=box(false);wrap.setPadding(dp(20),dp(4),dp(20),0);wrap.addView(field);
        var d=new AlertDialog.Builder(this).setTitle("Foto "+(index+1))
            .setMessage("Corrige la referencia para el próximo envío o deja el campo vacío para quitarla.")
            .setView(wrap).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",null).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int n=field.length()==0?0:Integer.parseInt(field.getText().toString());
            if(n==0&&field.length()>0){field.setError("Usa un número de 1 a 999.");return;}
            session.album.label(index,n);d.dismiss();review();
        });
    }
    private void review(){
        if(session.album.size()==0){
            if(session.screen!=SCAN)scan();
            failure("Aún no hay fotos");return;
        }
        stopCamera();session.screen=REVIEW;canvas();
        heading("Fotos · "+session.album.size(),this::back,true);
        String note="Toca la foto y amplía con dos dedos o un doble toque. Toca el encabezado para corregir el número.";
        if(!session.files().isEmpty()||!topic().isEmpty())note+=" Se incluirán tus fuentes.";
        row(label(note,14,SOFT,false),12);
        var body=scrolling();
        for(int i=0;i<session.album.size();i++){
            final int index=i;
            var tile=box(false);tile.setPadding(dp(10),dp(6),dp(10),dp(10));tile.setBackground(shape(PANEL,16));
            var head=box(true);int q=session.album.number(i);
            String part=q>0&&session.album.parts(q)>1?" · Parte "+session.album.part(i)+"/"+session.album.parts(q):"";
            var tag=label("FOTO "+(i+1)+(q>0?"   ·   PREGUNTA "+q+part:"   ·   + Número"),13,GREEN,true);
            tag.setGravity(Gravity.CENTER_VERTICAL);tag.setMinHeight(dp(48));tag.setFocusable(true);
            tag.setOnClickListener(v->editNumber(index));add(head,tag,0,WRAP,1,4);
            add(head,action("Quitar",false,()->new AlertDialog.Builder(this)
                .setTitle("¿Quitar la foto "+(index+1)+"?").setNegativeButton("Cancelar",null)
                .setPositiveButton("Quitar",(d,id)->{session.album.remove(index);review();}).show()),WRAP,WRAP,0,0);
            add(tile,head,FULL,WRAP,0,0);
            var photo=preview(i,0,1000,true);photo.setMaxHeight(dp(300));photo.setOnClickListener(v->showPhoto(index));
            add(tile,photo,FULL,WRAP,0,4);add(body,tile,FULL,WRAP,0,10);
        }
        var old=session.result.getValue();
        boolean cached=old!=null&&old.answers()!=null&&session.same(topic(),options());
        if(!cached && session.key.isEmpty())row(action("Configurar clave de API",true,this::settings),12);
        else row(action(cached?"Ver respuestas":session.album.size()==1?"Enviar foto":"Enviar "+session.album.size()+" fotos",
                true,()->submit(old!=null&&old.error()!=null)),12);
    }
    private void submit(boolean retry){
        if(session.album.size()==0){scan();return;}
        stopCamera();
        session.send(library,topic(),retry,options());
        if(session.screen!=ANSWERS){session.screen=ANSWERS;answers(session.result.getValue());}
    }
    private void answers(Session.Result state){
        canvas();
        boolean busy=state.busy();
        if(busy)row(label("Respuestas",26,WHITE,true),12);
        else heading("Respuestas",this::back,true);
        var body=scrolling();
        if(busy){
            add(body,new ProgressBar(this),FULL,dp(48),0,64);
            var progress=label(state.progress(),19,WHITE,true);progress.setGravity(Gravity.CENTER);
            add(body,progress,FULL,WRAP,0,18);
            var note=label("OpenAI está separando las preguntas y uniendo las que continúan en otra foto.",15,SOFT,false);
            note.setGravity(Gravity.CENTER);add(body,note,FULL,WRAP,0,10);
        }else if(state.error()!=null){
            add(body,label("Fotos conservadas",22,GREEN,true),FULL,WRAP,0,32);
            add(body,label(state.error(),16,WHITE,false),FULL,WRAP,0,12);
            if(session.key.isEmpty())row(action("Configurar clave",true,this::settings),12);
            else row(action("Reintentar envío",true,()->submit(true)),12);
        }else{
            grid(body,state.answers(),session.options.total());
            row(action("Nueva lectura",true,this::newSession),10);
        }
    }
    private void grid(LinearLayout body,java.util.List<OpenAi.Answer> answers,int total){
        var map=new java.util.TreeMap<Integer,OpenAi.Answer>();
        for(var a:answers)map.put(a.number(),a);
        if(map.isEmpty())return;
        int limit=total>0?total:Math.min(999,map.lastKey());
        for(int n=1;n<=limit;n++)if(!map.containsKey(n))map.put(n,new OpenAi.Answer(n,"—",0,0,0,0));
        int columns=Math.min(6,Math.max(2,(getResources().getConfiguration().screenWidthDp-32)/106));
        LinearLayout line=null;int i=0;
        for(var a:map.values()){
            int col=i++%columns;
            if(col==0){line=box(true);add(body,line,FULL,WRAP,0,8);}
            String prefix=a.number()+" · ";
            var text=new SpannableString(prefix+a.response());
            text.setSpan(new android.text.style.ForegroundColorSpan(SOFT),0,prefix.length(),0);
            var tile=label("",a.response().length()>2?17:21,GREEN,true);tile.setText(text);
            tile.setBackground(shape(PANEL,15));tile.setGravity(Gravity.CENTER);tile.setMinHeight(dp(58));
            tile.setPadding(dp(3),dp(8),dp(3),dp(8));
            if(a.first()>0)tile.setOnClickListener(v->showQuestion(a));
            add(line,tile,0,WRAP,1,col==0?0:7);
        }
        while(i++%columns!=0)add(line,new View(this),0,1,1,7);
    }
    private void history(){
        session.screen=HISTORY;canvas();heading("Historial de exámenes",this::back,false);
        var all=session.history.all();
        if(all.isEmpty()){session.selecting=false;session.marked.clear();}
        if(!all.isEmpty()){
            var controls=box(true);
            add(controls,action(session.selecting?"Cancelar":"Seleccionar",false,()->{
                session.selecting=!session.selecting;session.marked.clear();history();
            }),0,WRAP,1,0);
            var clear=action("Borrar todo",false,()->deleteHistory(true));clear.setTextColor(0xffffaa9b);
            add(controls,clear,0,WRAP,1,10);row(controls,12);
        }
        var body=scrolling();
        var remove=action("",false,()->deleteHistory(false));remove.setTextColor(0xffffaa9b);
        Runnable update=()->{
            remove.setText("Borrar selección ("+session.marked.size()+")");
            remove.setEnabled(!session.marked.isEmpty());remove.setAlpha(remove.isEnabled()?1f:0.5f);
        };
        if(session.selecting){row(remove,8);update.run();}
        if(all.isEmpty())hint(body,"Aquí aparecerán los exámenes enviados desde este teléfono.");
        for(var e:all){
            var tile=box(false);tile.setBackground(shape(PANEL,18));tile.setPadding(dp(16),dp(14),dp(16),dp(14));
            add(tile,label(e.title,18,WHITE,true),FULL,WRAP,0,0);
            add(tile,label(History.date(e.time)+"   ·   "+(e.answers.isEmpty()?"Sin respuesta":e.answers.size()+" respuestas"),14,SOFT,false),FULL,WRAP,0,6);
            if(session.selecting){
                var line=box(true);line.setBackground(shape(PANEL,18));
                var check=new CheckBox(this);check.setContentDescription("Seleccionar "+e.title);
                check.setChecked(session.marked.contains(e.key));
                check.setOnCheckedChangeListener((v,selected)->{
                    if(selected)session.marked.add(e.key);else session.marked.remove(e.key);
                    update.run();
                });
                add(line,check,dp(42),dp(50),0,8);add(line,tile,0,WRAP,1,0);
                line.setOnClickListener(v->check.toggle());add(body,line,FULL,WRAP,0,10);
            }else{
                tile.setOnClickListener(v->{session.selected=e.key;detail();});add(body,tile,FULL,WRAP,0,10);
            }
        }
    }
    private void deleteHistory(boolean all){
        var keys=new java.util.HashSet<>(session.marked);
        if(!all&&keys.isEmpty())return;
        new AlertDialog.Builder(this)
            .setTitle(all?"¿Borrar todo el historial?":"¿Borrar la selección ("+keys.size()+")?")
            .setMessage("Estos registros se quitarán del teléfono. Las conversaciones y fuentes de OpenAI se conservarán. No se puede deshacer.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Borrar",(d,i)->{
                session.history.delete(all,keys);session.marked.clear();session.selecting=false;history();
            }).show();
    }
    private void detail(){
        for(var e:session.history.all())if(e.key.equals(session.selected)){
            session.screen=DETAIL;canvas();heading("Examen",this::back,false);var body=scrolling();
            add(body,label(e.title,22,WHITE,true),FULL,WRAP,0,6);
            hint(body,History.date(e.time)+"   ·   "+shortId(e.id));
            if(e.answers.isEmpty())hint(body,"No se recibió una respuesta válida para este envío.");
            else grid(body,e.answers,e.total);
            setting(body,"Editar título de la conversación",()->rename(e));
            setting(body,"Copiar enlace de la API",()->{
                getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Conversación de OpenAI",Cloud.PREFIX+e.id));
                toast("Enlace copiado");
            });
            setting(body,"Usar como destino",()->configure(api->{
                api.get(e.id);prefs.edit().putString("conversation",e.id).apply();
                return "Los próximos exámenes se enviarán a esta conversación.";
            }));
            return;
        }
        history();
    }
    private void rename(History.Entry exam){
        var field=new EditText(this);field.setSingleLine(true);field.setText(exam.title);field.setSelectAllOnFocus(true);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(110)});
        var wrap=box(false);wrap.setPadding(dp(20),0,dp(20),0);wrap.addView(field);
        new AlertDialog.Builder(this).setTitle("Editar título").setMessage("Cambiará en OpenAI y en todas las lecturas de esta conversación.")
            .setView(wrap).setPositiveButton("Guardar",(d,i)->{
                String title=field.getText().toString().trim();
                if(title.isEmpty()){toast("Escribe un título.");return;}
                configure(api->{api.rename(exam.id,title);session.history.rename(exam.id,title);return "Título actualizado.";});
            }).setNegativeButton("Cancelar",null).show();
    }
}
