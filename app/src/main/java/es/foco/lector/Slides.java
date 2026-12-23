package es.foco.lector;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import org.xmlpull.v1.*;
import android.util.Xml;

final class Slides {
    interface Sink {void write(String ref, String text) throws IOException;}
    static void modern(InputStream stream,Sink sink)throws Exception{
        Pattern slide=Pattern.compile("ppt/slides/slide([0-9]+)\\.xml");
        TreeMap<Integer,String> slides=new TreeMap<>();
        int total=0,entries=0;
        try(ZipInputStream zip=new ZipInputStream(stream)){
            ZipEntry file;
            while((file=zip.getNextEntry())!=null){
                if(++entries>6000)throw new IOException("Demasiados elementos en el PPTX");
                Matcher match=slide.matcher(file.getName());
                boolean read=match.matches();
                byte[] buf=new byte[16384];
                ByteArrayOutputStream xml=new ByteArrayOutputStream();
                int n;
                while((n=zip.read(buf))!=-1){
                    total+=n;
                    if(total>160_000_000 || xml.size()>4_000_000)throw new IOException("PPTX demasiado grande");
                    if(read)xml.write(buf,0,n);
                }
                if(!read)continue;
                XmlPullParser parser=Xml.newPullParser();
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false);
                parser.setInput(new ByteArrayInputStream(xml.toByteArray()),null);
                StringBuilder text=new StringBuilder();
                while(parser.next()!=XmlPullParser.END_DOCUMENT){
                    if(parser.getEventType()==XmlPullParser.START_TAG && "t".equals(parser.getName()))
                        text.append(parser.nextText()).append(' ');
                }
                if(text.length()>0)slides.put(Integer.valueOf(match.group(1)),text.toString());
            }
        }
        for(var entry:slides.entrySet())sink.write("diapositiva "+entry.getKey(),entry.getValue());
    }

    // Read the PowerPoint Document stream in regular sectors of a legacy OLE container.
    // Only plain TextCharsAtom and TextBytesAtom records are used. Never execute embedded objects.
    private final ByteBuffer data;
    private int sectorSize,sectorCount;
    private int[] fat;
    private Slides(byte[] b){data=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);}
    private int pos(int sector)throws IOException{
        if(sector<0||sector>=sectorCount)throw new IOException("Sector PPT no válido");
        return (sector+1)*sectorSize;
    }
    private byte[] chain(int index,int limit)throws IOException{
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        BitSet visited=new BitSet();
        while(index!=-2 && buf.size()<limit){
            int offset=pos(index);
            if(visited.get(index))throw new IOException("PPT circular");
            visited.set(index);
            buf.write(data.array(),offset,Math.min(sectorSize,limit-buf.size()));
            index=fat[index];
        }
        return buf.toByteArray();
    }
    private byte[] document()throws IOException{
        if(data.remaining()<512 || data.getLong(0)!=0xe11ab1a1e011cfd0L)throw new IOException("PPT no válido");
        sectorSize=1<<data.getShort(30);
        if(sectorSize!=512 && sectorSize!=4096)throw new IOException("Formato de PPT desconocido");
        sectorCount=data.capacity()/sectorSize-1;
        fat=new int[sectorCount];
        int k=0,offset=76,capacity=109,next=data.getInt(68);
        while(k<sectorCount){
            for(int i=0;i<capacity&&k<sectorCount;i++){
                int sector=pos(data.getInt(offset+4*i));
                for(int j=0;j<sectorSize && k<sectorCount;j+=4)fat[k++]=data.getInt(sector+j);
            }
            if(k<sectorCount){
                offset=pos(next);capacity=sectorSize/4-1;next=data.getInt(offset+sectorSize-4);
            }
        }
        ByteBuffer directory=ByteBuffer.wrap(chain(data.getInt(48),2_000_000)).order(ByteOrder.LITTLE_ENDIAN);
        for(int p=0;p+128<=directory.limit();p+=128){
            String name=new String(directory.array(),p,64,StandardCharsets.UTF_16LE).replace("\0","");
            if(!"PowerPoint Document".equals(name))continue;
            int length=directory.getInt(p+120);
            if(length>=4096&&length<=data.capacity())return chain(directory.getInt(p+116),length);
        }
        throw new IOException("Convierte este PPT a PPTX o PDF");
    }
    static void legacy(byte[] file,Sink sink)throws IOException{
        ByteBuffer b=ByteBuffer.wrap(new Slides(file).document()).order(ByteOrder.LITTLE_ENDIAN);
        StringBuilder block=new StringBuilder();
        Set<String> seen=new HashSet<>();
        int num=1;
        while(b.remaining()>=8){
            int version=b.getShort()&15,type=b.getShort()&65535,n=b.getInt();
            if(n<0||n>b.remaining())break;
            if(version==15)continue;
            if((type==4000||type==4008)&&n>0&&n<200000){
                String s=new String(b.array(),b.position(),n,type==4000?StandardCharsets.UTF_16LE:Charset.forName("windows-1252")).trim();
                if(!s.isEmpty()&&seen.add(s))block.append(s).append(' ');
            }
            b.position(b.position()+n);
            if(block.length()>=800){sink.write("bloque "+num++,block.toString());block.setLength(0);}
        }
        if(block.length()>0)sink.write("bloque "+num,block.toString());
    }
}
