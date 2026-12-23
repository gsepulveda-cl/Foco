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
    void focus(FocusGate gate,int id){
        if(stopped||bound==null||view.getWidth()==0||view.getHeight()==0){
            gate.complete(id,false,SystemClock.elapsedRealtime());return;
        }
        try{
            var point=view.getMeteringPointFactory().createPoint(view.getWidth()/2f,view.getHeight()/2f,0.36f);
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
    Reader(MainActivity owner, PreviewView preview){activity=owner;view=preview;}
    @androidx.annotation.OptIn(markerClass=androidx.camera.camera2.interop.ExperimentalCamera2Interop.class)
    void start(boolean useWide){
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
                ImageAnalysis analyzer=new ImageAnalysis.Builder().setTargetRotation(rotation)
                    .setTargetResolution(new Size(1920,1440))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                analyzer.setAnalyzer(main,this::read);
                var camera=provider.bindToLifecycle(activity,wide ? choices.selector : CameraSelector.DEFAULT_BACK_CAMERA,preview,analyzer);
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
            activity.frame(pattern,now,()->Sharpness.clear(plane.getBuffer(),plane.getRowStride(),
                plane.getPixelStride(),frame.getWidth(),frame.getHeight(),turn?y:x,turn?x:y),()->photo(frame,x,y));
        }catch(RuntimeException e){if(!stopped)activity.failure("No se pudo tomar la foto. Vuelve a encuadrar.");}
        finally{frame.close();}
    }
    private static byte[] photo(ImageProxy frame,int dx,int dy){
        try{
            var source=frame.toBitmap();
            var matrix=new android.graphics.Matrix();matrix.postRotate(frame.getImageInfo().getRotationDegrees());
            var rotated=android.graphics.Bitmap.createBitmap(source,0,0,source.getWidth(),source.getHeight(),matrix,true);
            if(rotated!=source)source.recycle();
            var crop=android.graphics.Bitmap.createBitmap(rotated,dx,dy,rotated.getWidth()-2*dx,rotated.getHeight()-2*dy);
            if(crop!=rotated)rotated.recycle();
            var out=new java.io.ByteArrayOutputStream();
            boolean ok=crop.compress(android.graphics.Bitmap.CompressFormat.JPEG,91,out);
            crop.recycle();return ok?out.toByteArray():null;
        }catch(RuntimeException ignored){return null;}
    }
    void stop(){stopped=true;if(provider!=null)provider.unbindAll();}
}
