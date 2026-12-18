package it.daniele.v380android;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
/** 0.15: progressive microSD stream to sinks, interleaved IMA audio, end marker, cancellation. Loopback only. */
class SdStreamTest {
 static ByteBuffer le(byte[] b){return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);}
 static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
 static byte[] frame(int type,byte[] body){byte[] f=le(new byte[22+body.length]).putShort(4,(short)type).putInt(18,body.length).array();System.arraycopy(body,0,f,22,body.length);return f;}
 static void send(OutputStream out,byte[] all,boolean end)throws IOException{for(int p=0,n=1;p<all.length;n++){int c=Math.min(700,all.length-p);out.write(le(new byte[8]).put(0,(byte)127).putShort(2,(short)n).putShort(4,(short)c).array());out.write(all,p,c);p+=c;}if(end)out.write(le(new byte[8]).put(0,(byte)0xef).array());out.flush();}
 public static void main(String[] a)throws Exception{
  byte[] video=Files.readAllBytes(Paths.get(a[0])), ima=Files.readAllBytes(Paths.get(a[1]));
  ByteArrayOutputStream all=new ByteArrayOutputStream();
  all.write(frame(40,video));for(int i=0;i+256<=ima.length&&i<256*4;i+=256)all.write(frame(22,Arrays.copyOfRange(ima,i,i+256)));all.write(frame(41,new byte[]{0,0,0,1,2,1,9}));
  byte[] stream=all.toByteArray();ExecutorService ex=Executors.newSingleThreadExecutor();
  try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
   long when=1795896000L;
   Future<?> peer=ex.submit(()->{try(Socket s=server.accept()){DataInputStream in=new DataInputStream(s.getInputStream());OutputStream out=s.getOutputStream();
    byte[] req=new byte[64];in.readFully(req);check(Arrays.equals(req,CameraDownload.request(7,9,13,3,when)),"request");
    out.write(le(new byte[64]).putInt(0,463).putInt(4,1000).array());out.flush();byte[] st=new byte[32];in.readFully(st);
    send(out,stream,true);}catch(IOException e){throw new UncheckedIOException(e);}});
   List<byte[]> v=new ArrayList<>(),au=new ArrayList<>();
   boolean ended=CameraDownload.play("127.0.0.1",server.getLocalPort(),7,9,13,3,when,new CameraDownload.Cancel(),new CameraDownload.StreamSink(){
    public void video(byte[] b){v.add(b);} public void audio(byte[] p){au.add(p);}});
   peer.get(5,TimeUnit.SECONDS);
   check(ended,"end marker");check(v.size()==2&&Arrays.equals(v.get(0),video),"video frames");check(au.size()==4&&au.get(0).length==1010,"audio blocks");
   // cancellation stops a stream that never ends
   CameraDownload.Cancel token=new CameraDownload.Cancel();
   Future<?> peer2=ex.submit(()->{try(Socket s=server.accept()){DataInputStream in=new DataInputStream(s.getInputStream());OutputStream out=s.getOutputStream();
    in.readFully(new byte[64]);out.write(le(new byte[64]).putInt(0,463).putInt(4,1000).array());out.flush();in.readFully(new byte[32]);send(out,stream,false);Thread.sleep(3000);}catch(Exception e){}});
   int[] n={0};
   try{CameraDownload.play("127.0.0.1",server.getLocalPort(),7,9,13,3,when,token,new CameraDownload.StreamSink(){
    public void video(byte[] b){if(++n[0]==1)token.cancel();} public void audio(byte[] p){}});throw new AssertionError("not cancelled");}
   catch(IOException expected){}
   peer2.get(6,TimeUnit.SECONDS);
   System.out.println("PASS: SD stream to sinks, HEVC frames intact, 4 IMA blocks to PCM, end marker, cancellation closes socket");
  }finally{ex.shutdownNow();}
 }
}
