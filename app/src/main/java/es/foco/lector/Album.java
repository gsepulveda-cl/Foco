package es.foco.lector;

import java.util.ArrayList;
import java.util.List;
import java.io.*;

final class Album {
    static final int MAX=60,MAX_BYTES=200_000_000;
    private final ArrayList<File> images=new ArrayList<>();
    private File folder;
    private static final java.util.Set<File> active=new java.util.HashSet<>();
    void open(File root){
        folder=new File(root,"foco-scans");folder.mkdirs();
        // Remove only Foco's own orphaned JPEGs after a process interruption.
        synchronized(active){
            File[] leftovers=folder.listFiles((dir,name)->name.startsWith("shot-")&&name.endsWith(".jpg"));
            if(leftovers!=null)for(File file:leftovers)if(!active.contains(file))file.delete();
        }
    }
    private static void discard(File file){
        if(file==null)return;
        synchronized(active){active.remove(file);file.delete();}
    }
    String problem="";
    static int rotation(File file){
        for(int angle:new int[]{90,180,270})if(file.getName().startsWith("shot-r"+angle+"-"))return angle;
        return 0;
    }
    File stage(byte[] jpeg)throws IOException{return stage(jpeg,0);}
    File stage(byte[] jpeg,int angle)throws IOException{
        if(folder==null)throw new IOException("Storage unavailable");
        if(folder.getUsableSpace()<jpeg.length+8_000_000L)throw new IOException("Storage full");
        File file;
        synchronized(active){
            file=File.createTempFile("shot-r"+angle+"-",".jpg",folder);active.add(file);
        }
        try(FileOutputStream stream=new FileOutputStream(file)){stream.write(jpeg);}
        catch(IOException ex){discard(file);throw ex;}
        return file;
    }
    void cancel(File temp){discard(temp);}
    boolean commit(File file,Motion.Pattern pattern,int replace){
        long size=file.length();
        long sum=bytes+size-(replace<0?0:images.get(replace).length());
        if(size==0||sum>MAX_BYTES||(replace<0&&size()>=MAX)){
            problem="Límite de 60 fotos o 200 MB. La última toma no se añadió.";
            discard(file);return false;
        }
        if(replace>=0){
            discard(images.set(replace,file));patterns.set(replace,pattern);
        }else{numbers.add(0);images.add(file);patterns.add(pattern);}
        bytes=(int)sum;revision++;return true;
    }
    private final ArrayList<Motion.Pattern> patterns=new ArrayList<>();
    private final ArrayList<Integer> numbers=new ArrayList<>();
    int number(int index){return numbers.get(index);}
    void label(int index,int n){
        if(n>=0&&n<=999&&numbers.get(index)!=n){numbers.set(index,n);revision++;}
    }
    int highest(){return numbers.isEmpty()?0:java.util.Collections.max(numbers);}
    int parts(int n){return n==0?0:java.util.Collections.frequency(numbers,n);}
    int part(int index){return java.util.Collections.frequency(numbers.subList(0,index+1),number(index));}
    String references(){
        StringBuilder lines=new StringBuilder();
        for(int i=0;i<size();i++)if(number(i)>0)
            lines.append("Foto ").append(i+1).append(" → pregunta ").append(number(i))
                .append(" (parte ").append(part(i)).append(" de ").append(parts(number(i))).append("). ");
        return lines.toString();
    }
    private int bytes;
    long revision;
    int size(){return images.size();}
    File get(int index){return images.get(index);}
    List<File> snapshot(){return new ArrayList<>(images);}
    int find(Motion.Pattern pattern){
        for(int n=size()-1;n>=0;n--)if(pattern.resembles(patterns.get(n)))return n;
        return -1;
    }
    // Fixture helper for tests without the camera pipeline.
    boolean add(byte[] jpeg,Motion.Pattern pattern){
        if(jpeg==null||jpeg.length==0)return false;
        try{
            return commit(stage(jpeg),pattern,-1);
        }catch(IOException e){return false;}
    }
    void remove(int at){
        numbers.remove(at);File file=images.remove(at);bytes-=file.length();discard(file);patterns.remove(at);revision++;
    }
    void clear(){
        for(File file:images)discard(file);
        numbers.clear();images.clear();patterns.clear();bytes=0;revision++;
    }
}
