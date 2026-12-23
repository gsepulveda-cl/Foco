package es.foco.lector;

import android.content.*;
import android.net.Uri;
import android.provider.OpenableColumns;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import java.io.*;
import java.util.*;

final class Library {
    private final Context context;
    private final File folder;
    private final Map<String,File> sources=new LinkedHashMap<>();
    Library(Context ctx){
        context=ctx.getApplicationContext();
        folder=new File(ctx.getFilesDir(),"fuentes");
        folder.mkdirs();
        File[] files=folder.listFiles((dir,name)->name.endsWith(".idx"));
        if(files!=null)for(File f:files){
            try(DataInputStream in=new DataInputStream(new FileInputStream(f))){
                sources.put(in.readUTF(),f);
            }catch(IOException ignored){}
        }
    }
    synchronized List<String> list(){return new ArrayList<>(sources.keySet());}
    synchronized void remove(String name){
        File f=sources.get(name);
        if(f!=null && f.delete())sources.remove(name);
    }
    List<Study.Page> pages()throws IOException{
        List<File> files;
        synchronized(this){files=new ArrayList<>(sources.values());}
        List<Study.Page> pages=new ArrayList<>();
        for(File file:files)try(var input=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))){
            String name=input.readUTF();
            while(input.available()>0)pages.add(new Study.Page(name+" · "+input.readUTF(),input.readUTF()));
        }
        return pages;
    }
    String load(Uri uri)throws Exception{
        ContentResolver resolver=context.getContentResolver();
        String title=uri.getLastPathSegment()==null?"documento":uri.getLastPathSegment();
        try(var cursor=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(cursor!=null&&cursor.moveToFirst()&&cursor.getString(0)!=null)title=cursor.getString(0);
        }
        if(title.length()>180)title=title.substring(title.length()-180);
        if(list().size()>=6 && !list().contains(title))throw new IOException("Máximo de 6 archivos");
        File file=File.createTempFile("entrada",".bin",context.getCacheDir());
        File temp=File.createTempFile("fuente",".tmp",folder);
        int[] stats={0,0};
        try{
            byte[] buffer=new byte[32768];int n,total=0;
            try(InputStream in=resolver.openInputStream(uri);FileOutputStream out=new FileOutputStream(file)){
                if(in==null)throw new IOException("Archivo no disponible");
                while((n=in.read(buffer))!=-1){
                    total+=n;
                    if(total>60_000_000)throw new IOException("El archivo supera 60 MB");
                    out.write(buffer,0,n);
                }
            }
            try(DataOutputStream index=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(temp)))){
                index.writeUTF(title);
                Slides.Sink save=(ref,text)->{
                    String plain=text.replaceAll("[\\s\\p{C}]+"," ").trim();
                    if(plain.isEmpty())return;
                    stats[0]++;
                    stats[1]+=plain.length();
                    if(stats[1]>1_500_000||stats[0]>1600)throw new IOException("Divide el archivo en partes más pequeñas");
                    int start=0;
                    while(start<plain.length()){
                        int end=Math.min(plain.length(),start+1050);
                        if(end<plain.length()){
                            int sep=plain.lastIndexOf(' ',end);
                            if(sep>start+700)end=sep;
                        }
                        index.writeUTF(ref);
                        index.writeUTF(plain.substring(start,end));
                        if(end>=plain.length())break;
                        start=end-100;
                    }
                };
                String lower=title.toLowerCase(Locale.ROOT);
                if(lower.endsWith(".pdf")){
                    PDFBoxResourceLoader.init(context);
                    try(PDDocument doc=PDDocument.load(file)){
                        if(!doc.getCurrentAccessPermission().canExtractContent())throw new IOException("Extracción de texto restringida");
                        StringWriter page=new StringWriter();
                        PDFTextStripper stripper=new PDFTextStripper(){
                            @Override protected void endPage(PDPage p)throws IOException{
                                super.endPage(p);
                                save.write("pág. "+getCurrentPageNo(),page.toString());
                                page.getBuffer().setLength(0);
                            }
                        };
                        stripper.setSortByPosition(true);
                        stripper.writeText(doc,page);
                    }
                }else if(lower.endsWith(".pptx")){
                    try(FileInputStream input=new FileInputStream(file)){Slides.modern(input,save);}
                }else if(lower.endsWith(".ppt")){
                    if(total>16_000_000)throw new IOException("Convierte el PPT de más de 16 MB a PPTX");
                    Slides.legacy(java.nio.file.Files.readAllBytes(file.toPath()),save);
                }else throw new IOException("Elige PDF, PPT o PPTX");
            }
            if(stats[0]==0)throw new IOException("Sin texto extraíble. Usa un archivo con texto seleccionable.");
            synchronized(this){
                File ready=new File(folder,UUID.randomUUID()+".idx");
                if(!temp.renameTo(ready))throw new IOException("No se pudo guardar");
                File old=sources.put(title,ready);
                if(old!=null)old.delete();
            }
            return title+" · "+stats[0]+" secciones con texto";
        }finally{file.delete();temp.delete();}
    }
}
