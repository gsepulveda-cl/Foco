package es.foco.lector;

import android.graphics.Bitmap;

import android.os.SystemClock;
import android.util.Size;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;


final class Reader {
    private final MainActivity activity;
    private final PreviewView view;
    private ProcessCameraProvider provider;
    private boolean stopped;
    private Camera bound;
    private long last;
    private ImageCapture shutter;
    private boolean original;
    private float focusX=-1,focusY=-1;
    private static final java.util.concurrent.ExecutorService jpegWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private Motion.Pattern latest;
    void focus(FocusGate gate,int id){
        if(stopped||bound==null||view.getWidth()==0||view.getHeight()==0){
            gate.complete(id,false,SystemClock.elapsedRealtime());return;
        }
        try{
            float tx=focusX,ty=focusY;
            if(tx<0||ty<0){
                // Aim for an area with actual detail instead of a white gap between questions.
                float[] pos=autoTarget();
                tx=pos[0];ty=pos[1];
            }
            var point=view.getMeteringPointFactory().createPoint(tx,ty,0.19f);
            var action=new FocusMeteringAction.Builder(point,FocusMeteringAction.FLAG_AF)
                .setAutoCancelDuration(6000,java.util.concurrent.TimeUnit.MILLISECONDS).build();
            if(!bound.getCameraInfo().isFocusMeteringSupported(action)){
                gate.fixed(id,SystemClock.elapsedRealtime());return;
            }
            var future=bound.getCameraControl().startFocusAndMetering(action);
            future.addListener(()->{
                if(stopped)return;
                boolean success=false;
                try{success=future.get().isFocusSuccessful();}
                catch(Exception ignored){}
                gate.complete(id,success,SystemClock.elapsedRealtime());
            },ContextCompat.getMainExecutor(activity));
        }catch(RuntimeException ignored){gate.complete(id,false,SystemClock.elapsedRealtime());}
    }
    private float[] autoTarget(){
        float w=view.getWidth(),h=view.getHeight();
        if(latest==null)return new float[]{w/2,h/2};
        int best=0;
        float u=.5f,v=.5f;
        for(int y=12;y<=48;y+=4)for(int x=16;x<=64;x+=4){
            int sum=0;
            for(int j=y-4;j<y+4;j++)for(int i=x-5;i<x+5;i++)
                sum+=Math.min(160,latest.texture[j*Motion.W+i]);
            sum-=Math.abs(x-40)*16+Math.abs(y-30)*18;
            if(sum>best){best=sum;u=x/80f;v=y/60f;}
        }
        float a=u,b=v;
        if(rotationDegrees==90){a=1-v;b=u;}
        else if(rotationDegrees==180){a=1-u;b=1-v;}
        else if(rotationDegrees==270){a=v;b=1-u;}
        return new float[]{w*.5f+(a-.5f)*displayW,h*.5f+(b-.5f)*displayH};
    }
    private int rotationDegrees;
    private float displayW,displayH;
    Reader(MainActivity owner, PreviewView preview){activity=owner;view=preview;}
    @androidx.annotation.OptIn(markerClass=androidx.camera.camera2.interop.ExperimentalCamera2Interop.class)
    void start(boolean useWide,boolean original){
        this.original=original;
        var future=ProcessCameraProvider.getInstance(activity);
        var main=ContextCompat.getMainExecutor(activity);
        future.addListener(()->{
            if(stopped)return;
            try {
                provider=future.get();
                Lenses choices;
                try {choices=Lenses.find(provider.getAvailableCameraInfos());}
                catch(RuntimeException unsupported){choices=new Lenses();}
                boolean wide=useWide && choices.ratio<1;
                activity.lenses(choices.ratio,wide);
                int rotation=activity.getWindowManager().getDefaultDisplay().getRotation();
                Preview preview=new Preview.Builder().setTargetRotation(rotation).setTargetAspectRatio(AspectRatio.RATIO_4_3).build();
                preview.setSurfaceProvider(view.getSurfaceProvider());
                shutter=new ImageCapture.Builder().setTargetRotation(rotation)
                    .setTargetResolution(new Size(3264,2448))
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(97).setFlashMode(ImageCapture.FLASH_MODE_OFF).build();
                ImageAnalysis analyzer=new ImageAnalysis.Builder().setTargetRotation(rotation)
                    .setTargetResolution(new Size(1280,960))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                analyzer.setAnalyzer(main,this::read);
                var camera=provider.bindToLifecycle(activity,wide ? choices.selector : CameraSelector.DEFAULT_BACK_CAMERA,preview,analyzer,shutter);
                if(wide){
                    if(choices.zoom<1f){
                        var applied=camera.getCameraControl().setZoomRatio(choices.zoom);
                        applied.addListener(()->{
                            try {applied.get();}
                            catch(Exception e){if(!stopped)activity.unavailableWide();}
                        },main);
                    }
                    camera.getCameraInfo().getCameraState().observe(activity,state->{
                        if(!stopped && state.getError()!=null)
                            view.post(()->{if(!stopped)activity.unavailableWide();});
                    });
                }
                bound=camera;
                view.setOnTouchListener((v,event)->{
                    if(event.getActionMasked()==android.view.MotionEvent.ACTION_UP){
                        float x=event.getX(),y=event.getY();
                        if(Math.abs(x-v.getWidth()/2f)<=displayW/2&&Math.abs(y-v.getHeight()/2f)<=displayH/2){
                            focusX=x;focusY=y;
                            v.performClick();
                        }
                    }
                    return true;
                });
                view.setOnClickListener(v->activity.refocus());
            }catch(Exception e){
                if(useWide)activity.unavailableWide();
                else activity.failure("No se pudo abrir la cámara trasera. Cierra otras apps que la usen.");
            }
        },main);
    }
    private void read(ImageProxy frame){
        try{
            long now=SystemClock.elapsedRealtime();
            if(stopped || now-last<290 || view.getWidth()==0 || view.getHeight()==0)return;
            last=now;
            int rot=frame.getImageInfo().getRotationDegrees();
            boolean turn=rot%180!=0;
            int w=turn?frame.getHeight():frame.getWidth();
            int h=turn?frame.getWidth():frame.getHeight();
            float ratio=(float)view.getWidth()/view.getHeight();
            boolean fit=view.getScaleType()==PreviewView.ScaleType.FIT_CENTER;
            int x=fit?0:Math.max(0,Math.round((w-h*ratio)/2));
            int y=fit?0:Math.max(0,Math.round((h-w/ratio)/2));
            var plane=frame.getPlanes()[0];
            var pattern=new Motion.Pattern(plane.getBuffer(),plane.getRowStride(),plane.getPixelStride(),
                frame.getWidth(),frame.getHeight(),turn?y:x,turn?x:y);
            latest=pattern;rotationDegrees=rot;
            float scale=fit?Math.min((float)view.getWidth()/w,(float)view.getHeight()/h):1;
            displayW=fit?w*scale:view.getWidth();displayH=fit?h*scale:view.getHeight();
            activity.frame(pattern,now,()->Sharpness.clear(plane.getBuffer(),plane.getRowStride(),
                plane.getPixelStride(),frame.getWidth(),frame.getHeight(),turn?y:x,turn?x:y),null);
        }catch(RuntimeException e){if(!stopped)activity.failure("No se pudo tomar la foto. Vuelve a encuadrar.");}
        finally{frame.close();}
    }
    interface Result { void done(java.io.File file,String error); }
    void take(Album album,Result result){
        if(shutter==null||stopped){result.done(null,"Cámara no disponible.");return;}
        final boolean fit=view.getScaleType()==PreviewView.ScaleType.FIT_CENTER;
        final float ratio=fit?0:(float)view.getWidth()/view.getHeight();
        var main=ContextCompat.getMainExecutor(activity);
        try{
            shutter.takePicture(jpegWorker,new ImageCapture.OnImageCapturedCallback(){
                @Override public void onCaptureSuccess(ImageProxy image){
                    java.io.File file=null;
                    String error=null;
                    try{
                        byte[] bytes=Still.process(image,ratio,original);
                        if(bytes!=null)file=album.stage(bytes,original?image.getImageInfo().getRotationDegrees():0);
                    }catch(java.io.IOException e){error="No se pudo guardar. Revisa el espacio libre.";}
                    catch(RuntimeException|OutOfMemoryError e){error="No se pudo procesar la foto.";}
                    finally{image.close();}
                    final var saved=file;
                    final String message=error;
                    main.execute(()->result.done(saved,message));
                }
                @Override public void onError(ImageCaptureException e){
                    main.execute(()->result.done(null,"La cámara no completó la toma."));
                }
            });
        }catch(RuntimeException e){result.done(null,"No se pudo iniciar la toma.");}
    }
    void stop(){stopped=true;if(provider!=null)provider.unbindAll();}
}
