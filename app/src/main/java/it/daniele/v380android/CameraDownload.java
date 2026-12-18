package it.daniele.v380android;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.SecretKeySpec;

/** Playback ported from the supplied Mac source. Independent of login/listing. */
public final class CameraDownload {
    public interface Progress {void bytes(long n);}
    public static final class Cancel implements AnnexBMp4.Check {
        private volatile boolean cancelled;private Socket socket;
        public synchronized void cancel(){cancelled=true;if(socket!=null)try{socket.close();}catch(IOException ignored){}}
        synchronized void attach(Socket s)throws IOException{run();socket=s;}
        synchronized void detach(){socket=null;}
        public void run()throws IOException{if(cancelled||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Operazione annullata");}
        public boolean isCancelled(){return cancelled;}
    }
    public static final class Result {
        public final File file;public final boolean hevc;public final long bytes;
        Result(File f,boolean h,long b){file=f;hevc=h;bytes=b;}
    }
    private static ByteBuffer le(int n){return ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN);}
    private static void clock(ByteBuffer b,int o,long ts){Calendar c=Calendar.getInstance(TimeZone.getTimeZone("UTC"));c.setTimeInMillis(ts*1000);b.putShort(o,(short)c.get(Calendar.YEAR));int[]f={Calendar.MONTH,Calendar.DAY_OF_MONTH,Calendar.HOUR_OF_DAY,Calendar.MINUTE,Calendar.SECOND};for(int i=0;i<f.length;i++)b.put(o+2+i,(byte)(c.get(f[i])+(i==0?1:0)));}
    static byte[] key(long t){return le(16).putInt((int)t).putLong(0x618123462C14795CL).putInt((int)0x82800DF0L).array();}
    static byte[] request(long did,long ticket,long id,int type,long start){ByteBuffer b=le(64);b.putInt(0,363);b.putInt(4,(int)did);b.putInt(8,(int)ticket);b.putInt(12,(int)id);clock(b,16,start);b.put(23,(byte)type);return b.array();}
    static byte[] control(long id,long start,int mode,int note,long frame,int packet){ByteBuffer b=le(32);b.putInt(0,364);b.put(4,(byte)mode);b.put(5,(byte)note);b.putShort(6,(short)200);b.putShort(8,(short)frame);b.putInt(12,(int)id);if(mode==1)clock(b,16,start);b.putShort(23,(short)(mode==2?packet:0));return b.array();}
    private static byte[] exact(Socket s,int n,Cancel c)throws IOException{byte[]b=new byte[n];int o=0;while(o<n){c.run();int x=s.getInputStream().read(b,o,n-o);if(x<0)throw new EOFException("Connessione interrotta prima della fine del video");o+=x;}return b;}
    private static int startCode(byte[]b){int max=Math.min(16,b.length);for(int i=0;i<max;i++){if(i+3<max&&b[i]==0&&b[i+1]==0&&b[i+2]==0&&b[i+3]==1)return i;if(i+2<max&&b[i]==0&&b[i+1]==0&&b[i+2]==1)return i;}return -1;}
    static byte[] payload(byte[]b,byte[]k)throws Exception{
        byte[]d=b;
        if(startCode(b)<0){d=b.clone();Cipher cipher=Cipher.getInstance("AES/ECB/NoPadding");cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(k,"AES"));for(int o=0;o+64<=d.length;o+=80){byte[]x=cipher.doFinal(d,o,64);System.arraycopy(x,0,d,o,64);}}
        int i=startCode(d);return i<0?null:Arrays.copyOfRange(d,i,d.length);
    }
    private static boolean video(int t){return t==0||t==1||t==40||t==41||(t>=50&&t<=53);}
    public static Result download(String host,int port,long did,long ticket,long id,int type,long start,long end,
                                  File dir,String stem,Cancel cancel,Progress progress)throws Exception{
        if(!stem.matches("V380_[0-9_-]+")||end<=start)throw new IOException("Registrazione non valida");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cartella video non disponibile");
        File temp=new File(dir,stem+".part"), audioTemp=new File(dir,stem+".pcm.part"), audio=new File(dir,stem+".pcm");
        if(audio.exists())throw new IOException("Audio temporaneo gia presente");
        long written=0,blocks=0;Boolean hevc=null;
        try(Socket s=new Socket()){
            cancel.attach(s);s.connect(new InetSocketAddress(host,port),20000);s.setSoTimeout(20000);s.setTcpNoDelay(true);
            OutputStream out=s.getOutputStream();out.write(request(did,ticket,id,type,start));out.flush();
            ByteBuffer reply=ByteBuffer.wrap(exact(s,64,cancel)).order(ByteOrder.LITTLE_ENDIAN);
            if(reply.getInt(0)!=463||reply.getInt(4)!=1000)throw new IOException("Playback rifiutato dalla telecamera");
            out.write(control(id,start,1,0,0,0));out.flush();
            byte[]k=key(ticket),pending=new byte[0];long frame=0;int packet=0,ack=0;
            long deadline=System.nanoTime()+30L*60*1000000000;
            try(OutputStream file=new BufferedOutputStream(new FileOutputStream(temp));
                OutputStream sound=new BufferedOutputStream(new FileOutputStream(audioTemp))){
                while(true){
                    cancel.run();if(System.nanoTime()>deadline)throw new IOException("Download oltre il limite di 30 minuti");
                    ByteBuffer h=ByteBuffer.wrap(exact(s,8,cancel)).order(ByteOrder.LITTLE_ENDIAN);
                    int typ=h.get(0)&255,note=h.get(1)&255,pkt=h.getShort(2)&65535,size=h.getShort(4)&65535;
                    byte[]pl=exact(s,size,cancel);
                    if(typ==0xef){if(pending.length!=0)throw new IOException("Ultimo fotogramma incompleto");break;}
                    if(typ==0x1f)continue;
                    if(typ==0x6f){out.write(control(id,start,2,note,frame,packet));out.flush();ack=0;continue;}
                    if(typ!=0x7f)throw new IOException("Pacchetto inatteso: "+typ);
                    packet=pkt;ack++;if(pending.length+pl.length>16*1024*1024)throw new IOException("Buffer oltre il limite");
                    byte[]merged=Arrays.copyOf(pending,pending.length+pl.length);System.arraycopy(pl,0,merged,pending.length,pl.length);pending=merged;
                    int offset=0;
                    while(pending.length-offset>=22){
                        ByteBuffer b=ByteBuffer.wrap(pending).order(ByteOrder.LITTLE_ENDIAN);int ft=b.getShort(offset+4)&65535;long fs=b.getInt(offset+18)&0xffffffffL;
                        if(fs>8*1024*1024)throw new IOException("Fotogramma oltre il limite");if(pending.length-offset<22+fs)break;
                        frame=b.getInt(offset)&0xffffffffL;byte[]body=Arrays.copyOfRange(pending,offset+22,offset+22+(int)fs);offset+=22+(int)fs;
                        if(ft==22){
                            try{sound.write(NativeLiveWire.sdPcm(body));blocks++;}
                            catch(IOException ex){LabReport.add(LabReport.Event.SD_AUDIO,blocks,body.length,1);throw ex;}
                            continue;
                        }
                        if(!video(ft))continue;byte[]clear=payload(body,k);if(clear==null)continue;
                        if(hevc==null){int i=clear.length>3&&clear[2]==1?3:4;if(clear.length<=i)continue;int nal=clear[i]&31;hevc=!(nal==1||nal==5||nal==7||nal==8);}
                        file.write(clear);written+=clear.length;progress.bytes(written);
                    }
                    if(offset>0)pending=Arrays.copyOfRange(pending,offset,pending.length);
                    if(ack>=200){out.write(control(id,start,2,note,frame,packet));out.flush();ack=0;}
                }
            }
            cancel.run();if(written==0)throw new IOException("Nessun video ricevuto");
            boolean isHevc=hevc==null||hevc;File dest=new File(dir,stem+(isHevc?".h265":".h264"));
            if(dest.exists())throw new IOException("Video originale gia presente");
            if(blocks>0&&!audioTemp.renameTo(audio))throw new IOException("Salvataggio audio non riuscito");
            if(!temp.renameTo(dest)){if(blocks>0)audio.delete();throw new IOException("Salvataggio non riuscito");}
            LabReport.add(LabReport.Event.SD_AUDIO,blocks,blocks*505*1000/8000,0);
            return new Result(dest,isHevc,written);
        }finally{cancel.detach();temp.delete();audioTemp.delete();}
    }
    /** Open a fresh playback at a requested clock time; never falls back to a full download. */
    public static Result sample(String host,int port,long did,long ticket,long id,int type,long start,
                                File dir,String stem,Cancel cancel)throws Exception{
        File raw=new File(dir,stem+".annexb");long received=0;
        ByteArrayOutputStream params=new ByteArrayOutputStream();
        final long deadline=System.nanoTime()+6_000_000_000L;
        try(Socket s=new Socket()){
            cancel.attach(s);s.connect(new InetSocketAddress(host,port),2500);s.setTcpNoDelay(true);
            OutputStream out=s.getOutputStream();out.write(request(did,ticket,id,type,start));out.flush();
            ByteBuffer reply=ByteBuffer.wrap(sampleExact(s,64,cancel,deadline)).order(ByteOrder.LITTLE_ENDIAN);
            if(reply.getInt(0)!=463||reply.getInt(4)!=1000)throw new IOException("Posizione microSD rifiutata");
            out.write(control(id,start,1,0,0,0));out.flush();
            byte[] pending=new byte[0], k=key(ticket);long frame=0;int packet=0,ack=0;
            while(received<2_000_000L){
                ByteBuffer h=ByteBuffer.wrap(sampleExact(s,8,cancel,deadline)).order(ByteOrder.LITTLE_ENDIAN);
                int typ=h.get(0)&255,note=h.get(1)&255,pkt=h.getShort(2)&65535,size=h.getShort(4)&65535;
                if(received+8+size>2_000_000L)break;
                byte[] pl=sampleExact(s,size,cancel,deadline);received+=8+size;
                if(typ==0xef)break;
                if(typ==0x1f)continue;
                if(typ==0x6f){out.write(control(id,start,2,note,frame,packet));out.flush();ack=0;continue;}
                if(typ!=0x7f)throw new IOException("Pacchetto microSD inatteso");
                packet=pkt;ack++;
                int old=pending.length;pending=Arrays.copyOf(pending,old+size);System.arraycopy(pl,0,pending,old,size);
                int offset=0;
                while(pending.length-offset>=22){
                    ByteBuffer b=ByteBuffer.wrap(pending).order(ByteOrder.LITTLE_ENDIAN);
                    int ft=b.getShort(offset+4)&65535;long fs=b.getInt(offset+18)&0xffffffffL;
                    if(fs>2_000_000L)throw new IOException("Fotogramma oltre il limite della prova");
                    if(pending.length-offset<22+fs)break;
                    frame=b.getInt(offset)&0xffffffffL;
                    byte[] body=Arrays.copyOfRange(pending,offset+22,offset+22+(int)fs);offset+=22+(int)fs;
                    if(!video(ft))continue;
                    byte[] clear=payload(body,k);if(clear==null)continue;
                    boolean random=false;
                    for(int pos=NativeLiveWire.start(clear,0,clear.length);pos>=0;){
                        int n=NativeLiveWire.nal(clear,pos);int next=NativeLiveWire.start(clear,n,clear.length);
                        int end=next<0?clear.length:next;
                        if(n+2<=end){int t=(clear[n]>>1)&63;
                            if(t>=32&&t<=34&&end-pos<=65536){params.write(clear,pos,end-pos);if(params.size()>196608)throw new IOException("Parametri video oltre il limite");}
                            if(t>=16&&t<=23)random=true;
                        }pos=next;
                    }
                    if(random&&params.size()>0){
                        cancel.run();try(OutputStream f=new FileOutputStream(raw)){params.writeTo(f);f.write(clear);}
                        return new Result(raw,true,received+64);
                    }
                }
                if(offset>0)pending=Arrays.copyOfRange(pending,offset,pending.length);
                if(ack>=16){out.write(control(id,start,2,note,frame,packet));out.flush();ack=0;}
            }
            throw new IOException("Nessun fotogramma HEVC indipendente entro i limiti della prova");
        }finally{cancel.detach();}
    }
    private static byte[] sampleExact(Socket s,int len,Cancel token,long deadline)throws IOException{
        byte[] data=new byte[len];int pos=0;
        while(pos<len){token.run();long left=deadline-System.nanoTime();if(left<=0)throw new SocketTimeoutException("Tempo campione esaurito");
            s.setSoTimeout((int)Math.max(1,left/1_000_000L));int n=s.getInputStream().read(data,pos,len-pos);if(n<0)throw new EOFException();pos+=n;}
        return data;
    }
    public interface StreamSink { void video(byte[] annexb) throws Exception; void audio(byte[] pcm) throws Exception; }
    /** 0.15: progressive microSD playback with audio. Same session protocol as download; nothing is written to disk. */
    public static boolean play(String host,int port,long did,long ticket,long id,int type,long start,Cancel cancel,StreamSink sink)throws Exception{
        try(Socket s=new Socket()){
            cancel.attach(s);s.connect(new InetSocketAddress(host,port),8000);s.setSoTimeout(20000);s.setTcpNoDelay(true);
            OutputStream out=s.getOutputStream();out.write(request(did,ticket,id,type,start));out.flush();
            ByteBuffer reply=ByteBuffer.wrap(exact(s,64,cancel)).order(ByteOrder.LITTLE_ENDIAN);
            if(reply.getInt(0)!=463||reply.getInt(4)!=1000)throw new IOException("Riproduzione microSD rifiutata dalla telecamera");
            out.write(control(id,start,1,0,0,0));out.flush();
            byte[]k=key(ticket),pending=new byte[0];long frame=0;int packet=0,ack=0;
            while(true){
                cancel.run();
                ByteBuffer h=ByteBuffer.wrap(exact(s,8,cancel)).order(ByteOrder.LITTLE_ENDIAN);
                int typ=h.get(0)&255,note=h.get(1)&255,pkt=h.getShort(2)&65535,size=h.getShort(4)&65535;
                byte[]pl=exact(s,size,cancel);
                if(typ==0xef)return true;
                if(typ==0x1f)continue;
                if(typ==0x6f){out.write(control(id,start,2,note,frame,packet));out.flush();ack=0;continue;}
                if(typ!=0x7f)throw new IOException("Pacchetto inatteso: "+typ);
                packet=pkt;ack++;if(pending.length+pl.length>16*1024*1024)throw new IOException("Buffer oltre il limite");
                byte[]merged=Arrays.copyOf(pending,pending.length+pl.length);System.arraycopy(pl,0,merged,pending.length,pl.length);pending=merged;
                int offset=0;
                while(pending.length-offset>=22){
                    ByteBuffer b=ByteBuffer.wrap(pending).order(ByteOrder.LITTLE_ENDIAN);int ft=b.getShort(offset+4)&65535;long fs=b.getInt(offset+18)&0xffffffffL;
                    if(fs>8*1024*1024)throw new IOException("Fotogramma oltre il limite");if(pending.length-offset<22+fs)break;
                    frame=b.getInt(offset)&0xffffffffL;byte[]body=Arrays.copyOfRange(pending,offset+22,offset+22+(int)fs);offset+=22+(int)fs;
                    if(ft==22){sink.audio(NativeLiveWire.sdPcm(body));continue;}
                    if(!video(ft))continue;byte[]clear=payload(body,k);if(clear==null)continue;
                    sink.video(clear);
                }
                if(offset>0)pending=Arrays.copyOfRange(pending,offset,pending.length);
                if(ack>=200){out.write(control(id,start,2,note,frame,packet));out.flush();ack=0;}
            }
        }finally{cancel.detach();}
    }
    private CameraDownload(){}
}
