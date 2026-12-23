package es.foco.lector;

import java.util.ArrayList;
import java.util.List;

final class Album {
    static final int MAX=30,MAX_BYTES=20_000_000;
    private final ArrayList<byte[]> images=new ArrayList<>();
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
    byte[] get(int index){return images.get(index);}
    List<byte[]> snapshot(){return new ArrayList<>(images);}
    int find(Motion.Pattern pattern){
        for(int n=size()-1;n>=0;n--)if(pattern.resembles(patterns.get(n)))return n;
        return -1;
    }
    boolean add(byte[] jpeg,Motion.Pattern pattern){
        if(jpeg==null||jpeg.length==0||size()>=MAX||bytes+jpeg.length>MAX_BYTES)return false;
        numbers.add(0);images.add(jpeg);patterns.add(pattern);bytes+=jpeg.length;revision++;return true;
    }
    void remove(int at){
        numbers.remove(at);bytes-=images.remove(at).length;patterns.remove(at);revision++;
    }
    void clear(){
        numbers.clear();images.clear();patterns.clear();bytes=0;revision++;
    }
}
