package es.foco.lector;

import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.*;
import android.os.SystemClock;
import androidx.lifecycle.ViewModelProvider;
import org.json.*;
import java.io.*;
import java.util.Arrays;
import java.util.concurrent.atomic.*;
import okhttp3.*;
import okio.Buffer;

final class CheckApi {
    private static final String ANSWERS="""
        {"respuestas":[
          {"numero":2,"foto_inicio":1,"foto_fin":2,"inicio":650,"fin":400,"alternativas":["B"]},
          {"numero":1,"foto_inicio":1,"foto_fin":1,"inicio":50,"fin":600,"alternativas":["A"]}]}
        """;
    static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    private static byte[] page(boolean first){
        Bitmap bmp=Bitmap.createBitmap(1200,1600,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bmp);canvas.drawColor(Color.WHITE);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setTextSize(58);p.setColor(Color.BLACK);
        if(first){
            canvas.drawText("1   OPCIÓN MÚLTIPLE",50,160,p);
            canvas.drawText("¿Cuánto es 5 más 6?",50,330,p);
            canvas.drawText("A. 11      B. 10      C. 12",60,540,p);
            canvas.drawText("2   OPCIÓN MÚLTIPLE",50,1140,p);
            canvas.drawText("¿Cuál es la capital de Chile?",50,1320,p);
        }else{
            canvas.drawText("¿Cuál es la capital de Chile?",50,130,p);
            canvas.drawText("A. Lima",60,330,p);
            canvas.drawText("B. Santiago",60,500,p);
        }
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG,95,bytes);bmp.recycle();return bytes.toByteArray();
    }
    static Motion.Pattern signature(byte[] image){
        Bitmap bmp=BitmapFactory.decodeByteArray(image,0,image.length);
        var gray=java.nio.ByteBuffer.allocate(1200*1600);
        int[] pixels=new int[1200];
        for(int i=0;i<1600;i++){
            bmp.getPixels(pixels,0,1200,0,i,1200,1);
            for(int color:pixels)gray.put((byte)color);
        }
        bmp.recycle();gray.rewind();
        check(Sharpness.clear(gray,1200,1,1200,1600,0,0),"sharp JPEG text");
        check(Still.normalize(image,90,0)!=null,"sharp full image");
        check(Still.verify(image),"actual JPEG verification");
        check(Still.prepare(image,90,0,true)==image,"preserve exact camera bytes");
        // A separable box blur on the same text tests the real luma check.
        byte[] temp=new byte[1200*1600],soft=new byte[temp.length];
        for(int row=0;row<1600;row++){
            int sum=0;
            for(int x=0;x<1200;x++){
                int i=row*1200+x;sum+=gray.get(i)&255;
                if(x>=11)sum-=gray.get(i-11)&255;
                if(x>=10)temp[i-5]=(byte)(sum/11);
            }
        }
        for(int x=0;x<1200;x++){
            int sum=0;
            for(int row=0;row<1600;row++){
                int i=row*1200+x;sum+=temp[i]&255;
                if(row>=11)sum-=temp[i-13200]&255;
                if(row>=10)soft[i-6000]=(byte)(sum/11);
            }
        }
        check(!Sharpness.clear(java.nio.ByteBuffer.wrap(soft),1200,1,1200,1600,0,0),"defocused JPEG rejected");
        check(!Sharpness.document(java.nio.ByteBuffer.wrap(soft),1200,1600),"blurred text not allowed");
        return new Motion.Pattern(gray,1200,1,1200,1600,0,0);
    }
    static void test(Instrumentation test)throws Exception{
        AtomicInteger requests=new AtomicInteger();
        AtomicReference<String> posted=new AtomicReference<>("");
        byte[] one=page(true),two=page(false);
        var first=signature(one);var second=signature(two);
        String response="{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":"+JSONObject.quote(ANSWERS)+"}]}]}";
        OkHttpClient fake=OpenAi.client().newBuilder().addInterceptor(chain->{

            Request request=chain.request();
            String path=request.url().encodedPath();
            if(!"Bearer test-only".equals(request.header("Authorization")))throw new IOException("credential");
            if(!path.equals("/v1/responses")){
                String payload=switch(path){
                    case "/v1/conversations" -> "{\"id\":\"conv_test\"}";
                    case "/v1/files" -> "{\"id\":\"file-test\"}";
                    case "/v1/conversations/conv_test" -> "{\"id\":\"conv_test\",\"metadata\":{\"title\":\"Curso\"}}";
                    default -> throw new IOException("unexpected");
                };
                return new Response.Builder().request(request).code(200).protocol(Protocol.HTTP_1_1).message("OK")
                    .body(ResponseBody.create(payload,MediaType.get("application/json"))).build();
            }
            requests.incrementAndGet();
            Buffer buffer=new Buffer();request.body().writeTo(buffer);posted.set(buffer.readUtf8());
            if(!request.url().toString().equals(OpenAi.URL)||!request.method().equals("POST")||
               !"Bearer test-only".equals(request.header("Authorization")))throw new IOException("request");
            return new Response.Builder().request(request).code(200).protocol(Protocol.HTTP_1_1).message("OK")
                .body(ResponseBody.create(response,MediaType.get("application/json"))).build();
        }).build();
        var ctx=test.getTargetContext();
        // Real JPEG from the FocoTest virtual camera showing a synthetic question sheet.
        // Spans multiple Base64 blocks. Verify every byte, including header and EXIF.
        try(var input=test.getContext().getAssets().open("focotest-camera.jpg")){
            var bytes=new ByteArrayOutputStream();byte[] block=new byte[4096];int n;
            while((n=input.read(block))>0)bytes.write(block,0,n);
            byte[] raw=bytes.toByteArray();
            var batch=new Album();batch.open(ctx.getCacheDir());
            var original=Still.prepare(raw,90,0,true);
            check(raw==original,"real JPEG passes without recompression");
            check(batch.commit(batch.stage(original,90),first,-1),"staging");
            Buffer sink=new Buffer();
            OpenAi.body("",new ApiOptions(0,2,0,0),batch.snapshot(),"conv_test",java.util.Collections.emptyList(),"").writeTo(sink);
            var parts=new JSONObject(sink.readUtf8()).getJSONArray("input").getJSONObject(0).getJSONArray("content");
            byte[] upload=android.util.Base64.decode(parts.getJSONObject(0).getString("image_url").split(",",2)[1],0);
            check(Arrays.equals(raw,upload),"camera JPEG and uploaded bytes differ");
            check(parts.getJSONObject(1).getString("text").contains("90°"),"orientation");
            var saved=batch.get(0);batch.clear();check(!saved.exists(),"temp cleanup");
        }
        var activity=(MainActivity)test.startActivitySync(new Intent(ctx,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        var prefs=activity.getPreferences(0);
        prefs.edit().clear().commit();
        Vault.save(prefs,"fake-test-only");check(Vault.read(prefs).equals("fake-test-only"),"vault");
        check(!prefs.getString("credential","").contains("fake-test-only"),"encrypted");
        Vault.save(prefs,"");check(Vault.read(prefs).isEmpty(),"removed");
        var cloud=new Cloud(fake,"test-only");
        cloud.upload(ctx,prefs,android.net.Uri.fromFile(new File(ctx.getCacheDir(),"sample.pdf")));
        check(Cloud.ids(prefs).contains("file-test"),"upload");
        String dest=cloud.create("Curso",Cloud.ids(prefs));cloud.rename(dest,"Curso");
        prefs.edit().putString("conversation",dest).putBoolean("delayed",true).putInt("startSeconds",3).apply();
        var sessionRef=new AtomicReference<Session>();
        var failure=new AtomicReference<Throwable>();
        try{
            test.runOnMainSync(()->{
                try{
                    var s=new ViewModelProvider(activity).get(Session.class);sessionRef.set(s);
                    s.client=fake;s.key="test-only";
                    var stop=MainActivity.class.getDeclaredMethod("stopCamera");stop.setAccessible(true);stop.invoke(activity);
                    prefs.edit().putBoolean("jump",true).putBoolean("auto",true).putInt("finishSeconds",15).apply();
                    for(long t=1000;t<4000;t+=500)activity.frame(first,t,()->true,()->one);
                    check(s.album.size()==0,"delay");
                    activity.togglePause();
                    long left=s.initialRemaining;
                    for(long t=4000;t<=34000;t+=500)activity.frame(first,t,()->true,()->one);
                    check(s.initialRemaining==left&&s.paused&&s.album.size()==0,"initial timer frozen");
                    activity.togglePause();
                    for(long t=34000;t<=40000;t+=500)activity.frame(first,t,()->true,()->one);
                    check(s.album.size()==1&&requests.get()==0,"first still");
                    activity.togglePause();
                    for(long t=40500;t<=70500;t+=500)activity.frame(second,t,()->true,()->two);
                    check(s.paused&&s.album.size()==1&&s.screen==Session.Screen.SCAN&&requests.get()==0,"no capture or send while paused");
                    activity.togglePause();
                    for(long t=70500;t<87000;t+=500)activity.frame(second,t,()->true,()->two);
                    check(s.album.size()==2&&requests.get()==0&&s.screen==Session.Screen.SCAN,"no early send");
                    activity.frame(second,87000,()->true,()->two);
                    check(s.screen==Session.Screen.CONFIRM&&!s.busy()&&requests.get()==0,"transition");
                }catch(Throwable t){failure.set(t);}
            });
            if(failure.get()!=null)throw new AssertionError(failure.get());
            Session s=sessionRef.get();
            test.waitForIdleSync();SystemClock.sleep(700);
            try(var file=new FileOutputStream(new File(ctx.getCacheDir(),"demo-confirm.png"))){
                test.getUiAutomation().takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,file);
            }
            SystemClock.sleep(7900);check(requests.get()==0,"sent too early");
            SystemClock.sleep(1700);
            for(int i=0;i<100&&s.busy();i++)SystemClock.sleep(80);
            var result=s.result.getValue();
            check(result.answers()!=null&&result.answers().size()==2&&result.answers().get(0).number()==1,"answers "+result.error());
            check(result.answers().get(1).first()==1&&result.answers().get(1).last()==2,"split question");
            JSONObject request=new JSONObject(posted.get());
            JSONArray images=request.getJSONArray("input").getJSONObject(0).getJSONArray("content");
            check(request.getBoolean("store")&&request.getString("conversation").equals("conv_test")&&!posted.get().contains("test-only")&&images.length()==3,"payload");
            check(images.getJSONObject(2).getString("file_id").equals("file-test"),"reference");
            check(result.answers().get(1).response().equals("B"),"brief answers");
            var history=new History(ctx);history.rename(dest,"Nuevo título");
            check(history.all().get(0).answers.size()==2&&history.all().get(0).title.equals("Nuevo título"),"history");
            for(int i=0;i<2;i++){
                JSONObject photo=images.getJSONObject(i);
                check(photo.getString("type").equals("input_image")&&photo.getString("detail").equals("high"),"image type");
                byte[] actual=android.util.Base64.decode(photo.getString("image_url").split(",",2)[1],0);
                check(Arrays.equals(i==0?one:two,actual),"JPEG bytes");
            }
            test.runOnMainSync(()->s.send(new Library(ctx),"",false,s.options));
            check(requests.get()==1,"duplicate");
            test.waitForIdleSync();SystemClock.sleep(500);
            try(var file=new FileOutputStream(new File(ctx.getCacheDir(),"demo-answers.png"))){
                test.getUiAutomation().takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,file);
            }
            test.runOnMainSync(()->{
                prefs.edit().putBoolean("delayed",false).apply();
                s.key="";s.send(new Library(ctx),"",true,s.options);
                check(s.result.getValue().error()!=null&&requests.get()==1,"no key");
                prefs.edit().putBoolean("jump",false).putInt("finishSeconds",5).apply();
                s.reset();s.screen=Session.Screen.SCAN;
                for(long t=40000;t<=47000;t+=500)activity.frame(first,t,()->true,()->one);
            });
            check(s.screen==Session.Screen.REVIEW&&requests.get()==1,"manual review");
            test.runOnMainSync(()->{
                prefs.edit().putBoolean("jump",true).apply();
                s.screen=Session.Screen.SCAN;s.key="test-only";
                activity.togglePause();
                activity.finishCapture();
                check(s.screen==Session.Screen.CONFIRM&&requests.get()==1,"finish from paused");
                activity.cancelSend();activity.confirmNow();
                check(s.screen==Session.Screen.REVIEW&&!s.busy()&&requests.get()==1,"decline");
                s.screen=Session.Screen.SCAN;s.album.add(two,second);
                activity.finishCapture();activity.confirmNow();activity.confirmNow();
            });
            for(int i=0;i<100&&s.busy();i++)SystemClock.sleep(80);
            check(requests.get()==2&&s.result.getValue().answers()!=null,"single immediate send");
            JSONArray more=new JSONObject(posted.get()).getJSONArray("input").getJSONObject(0).getJSONArray("content");
            check(more.length()==2,"source is reused once in same conversation");
            test.runOnMainSync(()->{
                s.screen=Session.Screen.SCAN;s.reset();s.album.add(one,first);
                activity.voiceSend();
                check(s.screen==Session.Screen.SCAN,"voice disabled");
                prefs.edit().putBoolean("voiceSend",true).apply();
                s.paused=true;activity.voiceSend();
                check(s.screen==Session.Screen.SCAN,"paused voice blocked");
                s.paused=false;activity.voiceSend();activity.voiceSend();
                check(s.screen==Session.Screen.ANSWERS,"voice bypasses confirmation");
            });
            for(int i=0;i<100&&s.busy();i++)SystemClock.sleep(80);
            check(requests.get()==3&&s.result.getValue().answers()!=null,"one voice send");
            test.runOnMainSync(()->{
                s.screen=Session.Screen.SCAN;s.reset();
                prefs.edit().putBoolean("voicePhoto",true).putBoolean("auto",false)
                    .putBoolean("voiceNumbers",true).putInt("total",2).apply();
                activity.heard(Phrases.SNAP);
                for(long t=98000;t<=100000;t+=500)activity.frame(first,t,()->true,()->one);
                check(s.album.size()==1&&s.album.number(0)==0,"voice photo");
                activity.heard(1);
                for(long t=100500;t<=120000;t+=500)activity.frame(first,t,()->true,()->one);
                check(s.album.size()==1&&s.album.number(0)==1&&s.screen==Session.Screen.SCAN,"tag existing and no timeout");
                activity.heard(3);activity.frame(second,121000,()->true,()->two);
                check(s.screen==Session.Screen.SCAN&&s.album.size()==1,"reject above total");
                activity.heard(2);
                for(long t=121500;t<=130000;t+=500)
                    activity.frame(second,t,()->false,()->{throw new AssertionError("Encoded blurry shot");});
                activity.voiceSend();
                check(s.album.size()==1&&s.screen==Session.Screen.SCAN,"blur blocks final photo and send");
                for(long t=130500;t<=131500;t+=500)activity.frame(second,t,()->true,()->two);
                check(s.album.size()==2&&s.album.number(1)==2&&s.screen==Session.Screen.SCAN,"kept pending number");
                activity.heard(2);
                for(long t=132000;t<=133000;t+=500)activity.frame(second,t,()->true,()->two);
                check(s.album.size()==2,"same frame does not create another part");
                activity.heard(2);
                for(long t=133500;t<140000;t+=500)activity.frame(first,t,()->true,()->one);
                check(s.album.size()==3&&s.album.parts(2)==2&&s.screen==Session.Screen.SCAN,"second part resets final timeout");
                activity.frame(first,140000,()->true,()->one);
                check(s.screen==Session.Screen.CONFIRM,"finish after configured wait");
                activity.confirmNow();
            });
            for(int i=0;i<100&&s.busy();i++)SystemClock.sleep(80);
            check(requests.get()==4&&posted.get().contains("pregunta 2 (parte 2 de 2)")&&posted.get().contains("Foto 1"),"numbers sent with JPEGs");
            var records=history.all();int before=records.size();
            history.delete(false,java.util.Collections.singleton(records.get(0).key));
            check(history.all().size()==before-1,"delete selected");
            history.delete(true,java.util.Collections.emptySet());check(history.all().isEmpty(),"delete all");
        }finally{
            prefs.edit().clear().commit();
            test.runOnMainSync(activity::finish);
        }
    }
}
