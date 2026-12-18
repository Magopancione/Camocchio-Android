package it.daniele.v380android;
import java.util.ArrayList;
import java.util.List;
final class SdPreviewCadence {
    static boolean eligible(long duration){return duration>10 && duration<=280;}
    static List<Long> offsets(long duration){
        List<Long> out=new ArrayList<>();
        for(long t=10;t<=60&&t<duration;t+=3)out.add(t);
        for(long t=65;t<duration;t+=5){
            if(out.size()==60)throw new IllegalArgumentException("Oltre 60 campioni: scegli una registrazione piu breve per questa prova");
            out.add(t);
        }
        return out;
    }
}
