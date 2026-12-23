package es.foco.lector;

import android.content.SharedPreferences;
import java.util.Arrays;

record ApiOptions(int model,int effort,int total,int choices){
    static final String[] MODELS={"gpt-5.4-mini","gpt-5.4","gpt-5.5","gpt-6.3-astra"};
    static final String[] TITLES={"GPT-5.4 mini","GPT-5.4","GPT-5.5","GPT-6.3 Astra"};
    static final String[] EFFORT={"none","low","medium","high","xhigh","max"};
    static final String[] LEVELS={"Sin razonamiento adicional","Bajo","Medio","Alto","Muy alto","Máximo"};
    ApiOptions{
        if(model<0||model>=MODELS.length)model=0;
        int first=model==3?1:0;
        if(effort<first||effort>first+4)effort=2;
    }
    String id(){return MODELS[model];}
    String title(){return TITLES[model];}
    String value(){return EFFORT[effort];}
    String level(){return effort==0?"Sin extra":LEVELS[effort];}
    int first(){return model==3?1:0;}
    String[] levels(){return Arrays.copyOfRange(LEVELS,first(),first()+5);}
    static ApiOptions read(SharedPreferences prefs){
        return new ApiOptions(prefs.getInt("model",0),prefs.getInt("effort",2),prefs.getInt("total",0),prefs.getInt("choices",0));
    }
}
