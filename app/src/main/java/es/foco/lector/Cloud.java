package es.foco.lector;

import android.content.*;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;
import org.json.*;
import okhttp3.*;

final class Cloud {
    static final String API="https://api.openai.com/v1/";
    static final String PREFIX=API+"conversations/";
    static String parse(String source){
        String id=source.trim();
        if(id.startsWith(PREFIX))id=id.substring(PREFIX.length()).replaceFirst("/(items)?$","");
        return id.matches("conv_[a-zA-Z0-9_-]{1,180}")?id:"";
    }
    final OkHttpClient client;
    final String token;
    Cloud(OkHttpClient c,String k){client=c;token=k;}
    private JSONObject fetch(String path,RequestBody data)throws Exception{
        var b=new Request.Builder().url(API+path).header("Authorization","Bearer "+token);
        if(data!=null)b.post(data);
        try(Response r=client.newCall(b.build()).execute()){
            String raw=r.body()==null?"":r.body().string();
            if(!r.isSuccessful()){
                if(r.code()==404||r.code()==403)throw new OpenAi.Problem("Comprueba que la conversación o el archivo pertenezcan al proyecto de tu clave y que tenga permisos.");
                throw new OpenAi.Problem(OpenAi.error(r.code(),raw));
            }
            return new JSONObject(raw);
        }
    }
    private static RequestBody json(JSONObject o){return RequestBody.create(o.toString(),MediaType.get("application/json"));}
    JSONObject get(String id)throws Exception{
        if(parse(id).isEmpty()||!id.equals(parse(id)))throw new OpenAi.Problem("Enlace de conversación no válido.");
        JSONObject item=fetch("conversations/"+id,null);
        if(!id.equals(item.getString("id")))throw new OpenAi.Problem("No se pudo verificar el destino.");
        return item;
    }
    String create(String title,List<String> sources)throws Exception{
        JSONObject body=new JSONObject().put("metadata",new JSONObject().put("title",title));
        if(!sources.isEmpty()){
            JSONArray files=new JSONArray();
            for(String file:sources)files.put(new JSONObject().put("type","input_file").put("file_id",file));
            body.put("items",new JSONArray().put(new JSONObject().put("role","user").put("type","message").put("content",files)));
        }
        String id=parse(fetch("conversations",json(body)).getString("id"));
        if(id.isEmpty())throw new OpenAi.Problem("No se recibió el identificador de la conversación.");
        return id;
    }
    void rename(String id,String name)throws Exception{
        JSONObject meta=get(id).optJSONObject("metadata");
        if(meta==null)meta=new JSONObject();
        JSONObject saved=fetch("conversations/"+id,json(new JSONObject().put("metadata",meta.put("title",name))));
        if(!name.equals(saved.getJSONObject("metadata").optString("title")))throw new OpenAi.Problem("No se pudo actualizar el título.");
    }
    static JSONObject files(SharedPreferences p){
        try{return new JSONObject(p.getString("cloudFiles","{}"));}catch(JSONException e){return new JSONObject();}
    }
    static List<String> ids(SharedPreferences p){
        ArrayList<String> list=new ArrayList<>();
        files(p).keys().forEachRemaining(list::add);return list;
    }
    static void forget(SharedPreferences p,String id){
        JSONObject map=files(p);map.remove(id);p.edit().putString("cloudFiles",map.toString()).apply();
    }
    String upload(Context ctx,SharedPreferences p,Uri uri)throws Exception{
        JSONObject map=files(p);
        if(map.length()>=6)throw new OpenAi.Problem("Hasta 6 archivos activos.");
        String name=uri.getLastPathSegment();
        try(var cursor=ctx.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);
        }
        if(name==null||!name.toLowerCase(Locale.ROOT).matches(".+[.](pdf|pptx?)"))throw new OpenAi.Problem("Selecciona PDF, PPT o PPTX.");
        File tmp=File.createTempFile("fuente",".tmp",ctx.getCacheDir());
        long bytes=0;
        for(String id:ids(p))bytes+=map.getJSONObject(id).optLong("size");
        try{
            try(InputStream in=ctx.getContentResolver().openInputStream(uri);FileOutputStream out=new FileOutputStream(tmp)){
                if(in==null)throw new IOException();
                byte[] buf=new byte[32768];int n;
                while((n=in.read(buf))!=-1){
                    if((bytes+=n)>48_000_000L)throw new OpenAi.Problem("El conjunto de fuentes supera 48 MB.");
                    out.write(buf,0,n);
                }
            }
            var data=new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("purpose","user_data").addFormDataPart("file",name,
                    RequestBody.create(tmp,MediaType.get("application/octet-stream"))).build();
            String id=fetch("files",data).getString("id");
            if(!id.matches("file[-_][A-Za-z0-9_-]+"))throw new IOException();
            map.put(id,new JSONObject().put("name",name).put("size",tmp.length()));
            p.edit().putString("cloudFiles",map.toString()).apply();
            return name+" · Subido";
        }finally{tmp.delete();}
    }
}