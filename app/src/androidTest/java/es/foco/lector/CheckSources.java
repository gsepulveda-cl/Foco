package es.foco.lector;

import android.app.Instrumentation;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Bundle;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

public class CheckSources extends Instrumentation {
    @Override public void onCreate(Bundle b){super.onCreate(b);start();}
    private void expect(org.vosk.Model model,Phrases.Plan plan,String name,int expected)throws Exception{
        try(var decoder=Voice.decoder(model,plan);var sample=getContext().getAssets().open(name+".pcm")){
            byte[] pcm=new byte[3200];int count;
            while((count=sample.read(pcm))>0)decoder.acceptWaveForm(pcm,count);
            String text=decoder.getFinalResult();
            if(Voice.command(text,plan)!=expected)throw new AssertionError(name+" got "+text);
        }
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            File dir=getTargetContext().getCacheDir();
            var context=new android.content.ContextWrapper(getTargetContext()){
                @Override public File getFilesDir(){return new File(dir, "tests");}
            };
            File pdf=new File(dir,"sample.pdf"),pptx=new File(dir,"slides.pptx"),ppt=new File(dir,"legacy.ppt");
            PdfDocument doc=new PdfDocument(); try(FileOutputStream out=new FileOutputStream(pdf)){
                PdfDocument.Page page=doc.startPage(new PdfDocument.PageInfo.Builder(400,600,1).create());
                Paint paint=new Paint();paint.setTextSize(20);
                page.getCanvas().drawText("Santiago capital de Chile",30,120,paint);
                doc.finishPage(page);doc.writeTo(out);doc.close();
            }
            try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(pptx))){
                zip.putNextEntry(new ZipEntry("ppt/slides/slide1.xml"));
                zip.write("<p:sld xmlns:p='urn:p' xmlns:a='urn:a'><a:t>Econometría aplicada</a:t></p:sld>".getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            ByteBuffer data=ByteBuffer.allocate(11*512).order(ByteOrder.LITTLE_ENDIAN);
            data.putLong(0,0xe11ab1a1e011cfd0L);data.putShort(30,(short)9);data.putInt(48,1);data.putInt(76,0);
            data.putInt(512,-3);data.putInt(516,-2);
            for(int i=2;i<10;i++)data.putInt(512+4*i,i==9?-2:i+1);
            data.position(1024);data.put("PowerPoint Document".getBytes(StandardCharsets.UTF_16LE));
            data.putInt(1140,2);data.putInt(1144,4096);
            data.position(1536);data.putShort((short)0);data.putShort((short)4000);
            byte[] s="Varianza poblacional".getBytes(StandardCharsets.UTF_16LE);data.putInt(s.length);data.put(s);
            try(FileOutputStream out=new FileOutputStream(ppt)){out.write(data.array());}
            Library library=new Library(context);
            for(File f:new File[]{pdf,pptx,ppt})library.load(Uri.fromFile(f));
            Library reloaded=new Library(context);
            String found=Study.select("Pregunta 1\n¿Capital de Chile?\nPregunta 2\n¿Econometría?\nPregunta 3\n¿Varianza?",reloaded.pages());
            if(!found.contains("Santiago")||!found.contains("Econometría")||!found.contains("poblacional"))throw new AssertionError(found);
            for(String name:reloaded.list())reloaded.remove(name);
            try(var model=Voice.load(getTargetContext())){
                var original=new Phrases.Plan(Phrases.PHOTO,Phrases.SEND,false);
                var custom=new Phrases.Plan("Tomar foto","Enviar ahora",true);
                if(!Voice.unknown(model,"tomar foto enviar ahora foco capturar").isEmpty()||
                    Voice.unknown(model,"zxqzxq").isEmpty())throw new AssertionError("vocabulary");
                expect(model,original,"foco-enviar",Phrases.SUBMIT);
                expect(model,original,"capturar",Phrases.SNAP);
                expect(model,custom,"personal",Phrases.SNAP);
                expect(model,custom,"envio",Phrases.SUBMIT);
                expect(model,custom,"foco-enviar",Phrases.NONE);
                expect(model,custom,"doce",12);
                expect(model,custom,"pregunta",12);
            }
            CheckApi.test(this);
            result.putString("stream","OK · Captura, revisión, consulta simulada y resultados\n"+found);
            finish(-1,result);
        }catch(Throwable e){result.putString("stream",android.util.Log.getStackTraceString(e));finish(0,result);}
    }
}
