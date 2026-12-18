package it.daniele.v380android;
import java.util.ArrayDeque;

/** Numeric-only, bounded, in-memory diagnostics. Never accepts payloads or identities. */
public final class LabReport {
    enum Event { LIVE_LOGIN_MS, LIVE_CONNECT_MS, LIVE_FIRST_FRAME_MS, LIVE_AUDIO, LIVE_END, SD_LIST, SD_SAMPLE, SD_SAMPLE_FAIL, SD_PREVIEW_END, SD_AUDIO, MP4_TRACKS, LOCAL_SEEK, DAY_ITEM }
    private static final ArrayDeque<String> rows=new ArrayDeque<>();
    private LabReport(){}
    static synchronized void add(Event event,long a,long b,long c){
        if(rows.size()==200)rows.removeFirst();
        rows.addLast(event.name()+" "+a+" "+b+" "+c);
    }
    static synchronized String snapshot(){return "Camocchio Android 0.16 Test\n"+String.join("\n",rows);}
    static synchronized void clear(){rows.clear();}
    static int seekMs(int pos,int delta,int duration){
        if(duration<=0)return 0;
        return (int)Math.max(0,Math.min((long)duration-1,(long)pos+delta));
    }
}
