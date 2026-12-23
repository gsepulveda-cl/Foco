package es.foco.lector;

import android.content.*;
import org.json.*;
import java.util.*;

final class History {
    final SharedPreferences data;
    History(Context context){data=context.getSharedPreferences("history-v1",Context.MODE_PRIVATE);}
    static String date(long time){
        return new java.text.SimpleDateFormat("dd MMM yyyy · HH:mm",new Locale("es")).format(new Date(time));
    }
    static final class Entry{
        String key,id,title;
        long time;
        int total,photos;
        final List<OpenAi.Answer> answers=new ArrayList<>();
        Entry(String conversation,String name,int expected,int count){
            key=UUID.randomUUID().toString();time=System.currentTimeMillis();
            id=conversation;title=name;total=expected;photos=count;
        }
        Entry(String key,String raw)throws JSONException{
            this.key=key;
            JSONObject obj=new JSONObject(raw);
            time=obj.getLong("time");id=obj.getString("id");title=obj.getString("title");
            total=obj.getInt("total");photos=obj.getInt("photos");
            JSONArray list=obj.getJSONArray("answers");
            for(int i=0;i<list.length();i++){
                var a=list.getJSONArray(i);
                answers.add(new OpenAi.Answer(a.getInt(0),a.getString(1),0,0,0,0));
            }
        }
        String encode()throws JSONException{
            JSONArray list=new JSONArray();
            for(var a:answers)list.put(new JSONArray().put(a.number()).put(a.response()));
            return new JSONObject().put("time",time).put("id",id).put("title",title)
                .put("photos",photos).put("total",total).put("answers",list).toString();
        }
    }
    void save(Entry entry)throws JSONException{data.edit().putString(entry.key,entry.encode()).apply();}
    List<Entry> all(){
        var entries=new ArrayList<Entry>();
        for(var e:data.getAll().entrySet()){
            try{entries.add(new Entry(e.getKey(),(String)e.getValue()));}catch(JSONException ignored){}
        }
        entries.sort((a,b)->Long.compare(b.time,a.time));return entries;
    }
    void delete(boolean all,Set<String> keys){
        var edit=data.edit();
        if(all)edit.clear();else for(String key:keys)edit.remove(key);
        edit.apply();
    }
    void rename(String id,String name)throws JSONException{
        for(var e:all())if(e.id.equals(id)){e.title=name;save(e);}
    }
}
