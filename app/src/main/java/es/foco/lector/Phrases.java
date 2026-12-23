package es.foco.lector;

import java.text.Normalizer;
import java.util.*;

final class Phrases {
    static final String PHOTO="Foco, capturar",SEND="Foco, enviar";
    static final int NONE=-2, SUBMIT=-1, SNAP=0;
    static String clean(String s){
        return Normalizer.normalize(s,Normalizer.Form.NFC).toLowerCase(Locale.ROOT)
            .replaceAll("[\\p{P}\\p{Z}\\s]+"," ").trim();
    }
    static int length(String s){String text=clean(s);return text.isEmpty()?0:text.split(" ").length;}
    static String folded(String s){
        return clean(s).replace('á','a').replace('é','e').replace('í','i').replace('ó','o').replace('ú','u').replace('ü','u');
    }
    static String error(String s,String other,boolean numbered){
        int n=length(s);
        if(n<1||n>5)return "Escribe de 1 a 5 palabras.";
        if(!clean(s).matches("[a-záéíóúñü ]+"))return "Usa palabras en español. Escribe los números con letras.";
        if(folded(s).equals(folded(other)))return "Elige una frase distinta de la otra acción.";
        if(numbered&&number(s)>0)return "Esta frase ya sirve para numerar fotos.";
        return null;
    }
    private static final String[] SMALL=("cero uno dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciséis diecisiete dieciocho diecinueve veinte veintiuno veintidós veintitrés veinticuatro veinticinco veintiséis veintisiete veintiocho veintinueve").split(" ");
    private static final String[] TENS={"","","","treinta","cuarenta","cincuenta","sesenta","setenta","ochenta","noventa"};
    private static final String[] HUNDREDS={"","ciento","doscientos","trescientos","cuatrocientos","quinientos","seiscientos","setecientos","ochocientos","novecientos"};
    static String spell(int n){
        if(n<30)return SMALL[n];
        if(n<100)return TENS[n/10]+(n%10==0?"":" y "+SMALL[n%10]);
        if(n==100)return "cien";
        return HUNDREDS[n/100]+(n%100==0?"":" "+spell(n%100));
    }
    private static final class Numbers {
        static final Map<String,Integer> TABLE=new HashMap<>();
        static {
            for(int n=1;n<=999;n++)TABLE.put(folded(spell(n)),n);
            TABLE.put("una",1);
        }
    }
    static int number(String raw){
        String s=folded(raw);
        if(s.startsWith("pregunta "))s=s.substring(9);
        return Numbers.TABLE.getOrDefault(s,0);
    }
    record Plan(String photo,String send,boolean numbered){
        Plan{photo=clean(photo);send=clean(send);}
        int match(String raw){
            String s=clean(raw);
            if(s.isEmpty())return NONE;
            if(s.equals(photo))return SNAP;
            if(s.equals(send))return SUBMIT;
            int n=numbered?number(s):0;
            return n==0?NONE:n;
        }
    }
}