package it.daniele.v380android;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.file.*;
import java.util.concurrent.*;
class SdSampleTest {
 static ByteBuffer le(byte[] b){return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);}
 public static void main(String[] args)throws Exception{
  byte[] media=Files.readAllBytes(Paths.get(args[0]));
  int end=media.length;boolean seen=false;
  for(int p=NativeLiveWire.start(media,0,media.length);p>=0;){
   int n=NativeLiveWire.nal(media,p),type=(media[n]>>1)&63;
   if(type<32){if(seen){end=p;break;}seen=true;}
   p=NativeLiveWire.start(media,n,media.length);
  }
  if(!seen||end>=65535-22)throw new AssertionError();
  byte[] frame=le(new byte[22+end]).putShort(4,(short)40).putInt(18,end).array();System.arraycopy(media,0,frame,22,end);
  File dir=Paths.get(args[0]).getParent().toFile();ExecutorService ex=Executors.newSingleThreadExecutor();
  try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
   long when=1795896000L;
   Future<?> peer=ex.submit(()->{try(Socket s=server.accept()){
    s.setSoTimeout(3500);DataInputStream in=new DataInputStream(s.getInputStream());OutputStream out=s.getOutputStream();
    byte[] req=new byte[64];in.readFully(req);if(!java.util.Arrays.equals(req,CameraDownload.request(7,9,13,3,when)))throw new AssertionError();
    out.write(le(new byte[64]).putInt(0,463).putInt(4,1000).array());out.flush();
    byte[] start=new byte[32];in.readFully(start);if(!java.util.Arrays.equals(start,CameraDownload.control(13,when,1,0,0,0)))throw new AssertionError();
    for(int p=0;p<frame.length;){int n=Math.min(900,frame.length-p);out.write(le(new byte[8]).put(0,(byte)127).putShort(4,(short)n).array());out.write(frame,p,n);p+=n;}
    out.flush();if(in.read()!=-1)throw new AssertionError("Expected early close without end-of-recording");
   }catch(IOException e){throw new UncheckedIOException(e);}});
   CameraDownload.Result r=CameraDownload.sample("127.0.0.1",server.getLocalPort(),7,9,13,3,when,dir,"sd_sample_test",new CameraDownload.Cancel());
   peer.get(5,TimeUnit.SECONDS);
   if(!r.hevc||r.bytes>=media.length)throw new AssertionError("No early cutoff");
   AnnexBMp4.mux(r.file,new File(dir,"sd_sample_test.mp4"),true,20,new CameraDownload.Cancel());
   System.out.println("PASS: requested position, fragmented keyframe, early close and temporary MP4");
  }finally{ex.shutdownNow();}
 }
}
