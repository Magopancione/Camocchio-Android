package it.daniele.v380android;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/** Read-only Live session on the configured LAN camera. No discovery or fallback. */
final class NativeLiveWire {
    interface Sink { void accept(int kind, byte[] body) throws Exception; }
    private static ByteBuffer le(byte[] b) { return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN); }
    static boolean privateIpv4(String host) {
        if (!host.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) return false;
        int[] p=Arrays.stream(host.split("\\.")).mapToInt(Integer::parseInt).toArray();
        if(Arrays.stream(p).anyMatch(n->n>255))return false;
        return p[0]==10 || p[0]==172 && p[1]>=16 && p[1]<=31 || p[0]==192 && p[1]==168 || p[0]==169 && p[1]==254;
    }
    static byte[] request(long id,long ticket, boolean high) {
        return le(new byte[256]).putInt(0,301).putInt(4,(int)id).putShort(12,(short)20)
                .putInt(14,(int)ticket).putInt(22,4097).putInt(26,high?1:0).array();
    }
    private static byte[] exact(Socket s,int count,int ms) throws IOException {
        byte[] b=new byte[count];long end=System.nanoTime()+ms*1000000L;
        for(int p=0;p<count;){
            long left=end-System.nanoTime();if(left<=0)throw new SocketTimeoutException();
            s.setSoTimeout((int)Math.max(1,left/1000000L));
            int n=s.getInputStream().read(b,p,count-p);if(n<0)throw new EOFException();p+=n;
        }return b;
    }
    static void run(Socket socket,long id,long ticket,boolean high,Sink sink) throws Exception {
        OutputStream out=socket.getOutputStream();out.write(request(id,ticket,high));out.flush();
        byte[] reply=Arrays.copyOf(exact(socket,18,4000),412);
        int code=le(reply).getInt(4);
        if(le(reply).getInt(0)!=401 || (code!=402&&code!=1001&&code!=-11&&code!=-12))throw new IOException("Richiesta Live rifiutata");
        long end=System.nanoTime()+250000000L;
        for(int p=18;p<reply.length;){
            long left=end-System.nanoTime();if(left<=0)break;
            socket.setSoTimeout((int)Math.max(1,left/1000000L));
            try{int n=socket.getInputStream().read(reply,p,reply.length-p);if(n<0)throw new EOFException();p+=n;}
            catch(SocketTimeoutException e){break;}
        }
        le(reply).putInt(0,303);out.write(reply);out.flush();
        Map<Integer,Pending> pending=new HashMap<>();
        while(!socket.isClosed()){
            ByteBuffer h=le(exact(socket,12,4000));int marker=h.get(0)&255, kind=h.get(1)&255;
            if(marker==0x1f||marker==0x6f)continue;
            if(marker!=0x7f)throw new IOException("Intestazione Live non compatibile");
            int count=h.getShort(3)&65535,index=h.getShort(5)&65535,n=h.getShort(7)&65535;
            if(count>8192||index>=count||n<1||n>8192)throw new IOException("Frammento Live non valido");
            byte[] data=exact(socket,n,4000);
            if(kind!=22&&kind!=0&&kind!=1&&kind!=40&&kind!=41&&(kind<50||kind>53))continue;
            if(index==0)pending.put(kind,new Pending(count));
            Pending p=pending.get(kind);
            if(p==null||p.count!=count||p.next!=index||p.data.size()+n>2097152)throw new IOException("Sequenza Live incompleta");
            p.data.write(data);p.next++;
            if(p.next==count){pending.remove(kind);sink.accept(kind,p.data.toByteArray());}
        }
    }
    private static final class Pending {
        final int count; int next; final ByteArrayOutputStream data=new ByteArrayOutputStream();
        Pending(int count){this.count=count;}
    }
    static byte[] video(byte[] data,long ticket) throws Exception {
        int off=start(data,0,Math.min(36,data.length));
        if(off<0){
            data=data.clone();Cipher cipher=Cipher.getInstance("AES/ECB/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(CameraDownload.key(ticket),"AES"));
            for(int i=0;i+64<=data.length;i+=80)System.arraycopy(cipher.doFinal(data,i,64),0,data,i,64);
            off=start(data,0,Math.min(36,data.length));
        }
        return off<0?new byte[0]:Arrays.copyOfRange(data,off,data.length);
    }
    static int start(byte[] b,int from,int end){
        for(int i=from;i+2<end;i++) if(b[i]==0&&b[i+1]==0&&(b[i+2]==1||i+3<end&&b[i+2]==0&&b[i+3]==1))return i;
        return -1;
    }
    static int nal(byte[] b,int i){return i+(b[i+2]==1?3:4);}
    private static final int[] STEP={7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,50,55,60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,307,337,371,408,449,494,544,598,658,724,796,876,963,1060,1166,1282,1411,1552,1707,1878,2066,2272,2499,2749,3024,3327,3660,4026,4428,4871,5358,5894,6484,7132,7845,8630,9493,10442,11487,12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767};
    private static final int[] INDEX={-1,-1,-1,-1,2,4,6,8};
    static byte[] pcm(byte[] b) throws IOException {
        if(b.length!=272)throw new IOException("Audio Live IMA non compatibile");
        return decodeIma(b,16);
    }
    static byte[] sdPcm(byte[] b)throws IOException{
        if(b.length!=256)throw new IOException("Dimensione blocco IMA microSD non compatibile");
        return decodeIma(b,0);
    }
    private static byte[] decodeIma(byte[] b,int off)throws IOException{
        if((b[off+2]&255)>88||b[off+3]!=0)throw new IOException("Intestazione IMA non compatibile");
        int p=le(b).getShort(off),index=b[off+2]&255;
        ByteBuffer out=le(new byte[1010]);out.putShort((short)p);
        for(int i=off+4;i<b.length;i++)for(int shift=0;shift<=4;shift+=4){
            int v=(b[i]>>shift)&15,delta=((v&7)*2+1)*STEP[index]/8;
            p=Math.max(-32768,Math.min(32767,p+((v&8)==0?delta:-delta)));
            index=Math.max(0,Math.min(88,index+INDEX[v&7]));out.putShort((short)p);
        }
        return out.array();
    }
}
