package es.foco.lector;

import android.hardware.camera2.CameraCharacteristics;
import android.util.SizeF;
import androidx.camera.camera2.interop.Camera2CameraInfo;
import androidx.camera.camera2.interop.ExperimentalCamera2Interop;
import androidx.camera.core.*;
import java.util.List;

final class Lenses {
    CameraSelector selector=CameraSelector.DEFAULT_BACK_CAMERA;
    float ratio=1f;
    float zoom=1f;

    // Comparing focal lengths alone is wrong when lenses have different sensor sizes.
    static float relative(float principal,float candidate){
        return principal>0 && candidate>0 ? candidate/principal : 1f;
    }
    @ExperimentalCamera2Interop
    private static float focalScale(CameraInfo info){
        try {
            var data=Camera2CameraInfo.from(info);
            SizeF sensor=data.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
            float[] f=data.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            if(sensor==null || f==null || f.length==0 || sensor.getWidth()<=0)return 0;
            return f[0]/sensor.getWidth();
        } catch(RuntimeException e){return 0;}
    }
    @ExperimentalCamera2Interop
    static Lenses find(List<CameraInfo> available){
        Lenses result=new Lenses();
        List<CameraInfo> rear=CameraSelector.DEFAULT_BACK_CAMERA.filter(available);
        if(rear.isEmpty())return result;
        CameraInfo main=rear.get(0);
        ZoomState zoom=main.getZoomState().getValue();
        if(zoom!=null && zoom.getMinZoomRatio()<1f && zoom.getMinZoomRatio()>0f){
            result.ratio=result.zoom=zoom.getMinZoomRatio();
            return result;
        }
        float normal=focalScale(main);
        for(CameraInfo info:rear){
            if(info==main)continue;
            float r=relative(normal,focalScale(info));
            if(r==1f && info.getIntrinsicZoomRatio()>0)r=info.getIntrinsicZoomRatio();
            if(r<Math.min(.91f,result.ratio)){
                result.ratio=r;
                result.selector=info.getCameraSelector();
            }
        }
        if(result.ratio<1f)return result;
        if(android.os.Build.VERSION.SDK_INT>=28 && main.isLogicalMultiCameraSupported()){
            for(CameraInfo info:main.getPhysicalCameraInfos()){
                float r=relative(normal,focalScale(info));
                if(r<Math.min(.91f,result.ratio)){
                    String id=Camera2CameraInfo.from(info).getCameraId();
                    result.selector=new CameraSelector.Builder().requireLensFacing(CameraSelector.LENS_FACING_BACK)
                        .setPhysicalCameraId(id).build();
                    result.ratio=r;
                }
            }
        }
        return result;
    }
}
