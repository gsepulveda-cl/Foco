package es.foco.lector;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

final class Study {
    record Page(String source, String text){}
    private static final Set<String> COMMON=new HashSet<>(Arrays.asList(
        "pregunta respuesta seleccione selecciona indique alternativa opcion todas anteriores ninguna cual cuales cuando como donde entre para porque sobre segun estas estos esta este cada siempre verdadero falso correcta correcto siguientes siguiente puede tienen tiene bajo solo desde otra otros misma mismo entonces menos mayor menor cada caso debe sean algo hasta pero tambien".split(" ")));
    static Set<String> words(String raw){
        Set<String> words=new HashSet<>();
        String normalized=Normalizer.normalize(raw.toLowerCase(Locale.ROOT),Normalizer.Form.NFD).replaceAll("\\p{M}","");
        for(String w:normalized.split("[^a-z0-9]+"))if(w.length()>=4 && !COMMON.contains(w))words.add(w);
        return words;
    }
    static String select(String scan,List<Page> pages){
        if(pages.isEmpty())return "";
        List<Set<String>> queries=new ArrayList<>();
        for(String q:scan.split("(?im)(?=^pregunta \\d+)")){
            Set<String> query=words(q);
            if(!query.isEmpty())queries.add(query);
        }
        if(queries.isEmpty())return "";
        Set<String> all=new HashSet<>();
        for(Set<String> q:queries)all.addAll(q);
        List<Set<String>> terms=new ArrayList<>();
        Map<String,Integer> freq=new HashMap<>();
        for(Page p:pages){
            Set<String> set=words(p.text());
            set.retainAll(all);
            terms.add(set);
            for(String term:set)freq.merge(term,1,Integer::sum);
        }
        LinkedHashSet<Integer> chosen=new LinkedHashSet<>();
        for(Set<String> query:queries){
            int best=-1;
            double score=0;
            for(int i=0;i<terms.size();i++){
                double s=0;
                for(String word:query)if(terms.get(i).contains(word))
                    s+=1+Math.log((pages.size()+1.0)/freq.get(word));
                if(s>score){score=s;best=i;}
            }
            if(best!=-1)chosen.add(best);
            if(chosen.size()==12)break;
        }
        StringBuilder b=new StringBuilder();
        for(int idx:chosen){
            Page p=pages.get(idx);
            b.append("[").append(p.source()).append("]\n").append(p.text()).append("\n\n");
        }
        return b.toString().trim();
    }
}
