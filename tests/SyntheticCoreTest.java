package it.daniele.v380android;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.SecretKeySpec;

/** Host JVM test; input fixture is supplied by the user, never bundled in the source ZIP. */
public class SyntheticCoreTest {
 static void eq(byte[]a,byte[]b){if(!Arrays.equals(a,b))throw new AssertionError("Bytes differ");}
 static byte[]hex(String s){byte[]b=new byte[s.length()/2];for(int i=0;i<b.length;i++)b[i]=(byte)Integer.parseInt(s.substring(i*2,i*2+2),16);return b;}
 static byte[]read(InputStream in,int n)throws IOException{byte[]b=new byte[n];new DataInputStream(in).readFully(b);return b;}
 static void packet(OutputStream out,int type,int note,byte[]payload,int number)throws IOException{
  byte[]h=ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put((byte)type).put((byte)note).putShort((short)number).putShort((short)payload.length).array();out.write(h);out.write(payload);out.flush();
 }
 public static void main(String[]args)throws Exception{
  long ticket=0x12345678L,did=12345678,id=17,start=1795269600L;
  byte[]key=CameraDownload.key(ticket);
  eq(key,hex("785634125c79142c46238161f00d8082"));
  byte[]req=CameraDownload.request(did,ticket,id,40,start);
  if(ByteBuffer.wrap(req).order(ByteOrder.LITTLE_ENDIAN).getInt(0)!=363||req[23]!=40)throw new AssertionError();
  byte[]clear=Files.readAllBytes(new File(args[0]).toPath()),encrypted=clear.clone();
  Cipher cipher=Cipher.getInstance("AES/ECB/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"));
  for(int o=0;o+64<=encrypted.length;o+=80){byte[]x=cipher.doFinal(clear,o,64);System.arraycopy(x,0,encrypted,o,64);}
  eq(clear,CameraDownload.payload(encrypted,key));eq(clear,CameraDownload.payload(clear,key));
  File dir=Files.createTempDirectory("camocchio-core-").toFile();ExecutorService executor=Executors.newSingleThreadExecutor();
  try(ServerSocket server=new ServerSocket(0)){
   Future<?> peer=executor.submit(()->{try(Socket s=server.accept()){
    s.setSoTimeout(20000);InputStream in=s.getInputStream();OutputStream out=s.getOutputStream();eq(req,read(in,64));
    out.write(ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN).putInt(0,463).putInt(4,1000).array());out.flush();
    eq(CameraDownload.control(id,start,1,0,0,0),read(in,32));
    packet(out,0x6f,7,new byte[0],0);eq(CameraDownload.control(id,start,2,7,0,0),read(in,32));
    byte[]frame=ByteBuffer.allocate(22+encrypted.length).order(ByteOrder.LITTLE_ENDIAN).putInt(0,1).putShort(4,(short)40).putInt(18,encrypted.length).array();System.arraycopy(encrypted,0,frame,22,encrypted.length);
    packet(out,0x7f,0,Arrays.copyOfRange(frame,0,9),1);
    int n=2;for(int o=9;o<frame.length;o+=60000)packet(out,0x7f,0,Arrays.copyOfRange(frame,o,Math.min(frame.length,o+60000)),n++);
    packet(out,0xef,0,new byte[0],n);
   }catch(Exception e){throw new RuntimeException(e);}});
   CameraDownload.Result r=CameraDownload.download("127.0.0.1",server.getLocalPort(),did,ticket,id,40,start,start+120,dir,"V380_2026-11-21_14-00-00",new CameraDownload.Cancel(),n->{});
   peer.get(30,TimeUnit.SECONDS);eq(clear,Files.readAllBytes(r.file.toPath()));if(!r.hevc)throw new AssertionError("Wrong codec");
   File mp4=new File(dir,"result.mp4");AnnexBMp4.Result result=AnnexBMp4.mux(r.file,mp4,true,20,()->{});
   if(result.width!=160||result.height!=90||result.frames!=40)throw new AssertionError("Unexpected sample metadata");
   byte[]previous=Files.readAllBytes(mp4.toPath());
   try{AnnexBMp4.mux(r.file,mp4,true,20,()->{});throw new AssertionError("Overwrite allowed");}catch(IOException expected){}eq(previous,Files.readAllBytes(mp4.toPath()));
   File bad=new File(dir,"bad.mp4");
   try{AnnexBMp4.mux(r.file,bad,true,20,()->{throw new InterruptedIOException("Cancelled");});throw new AssertionError("Cancellation ignored");}catch(InterruptedIOException expected){}
   if(bad.exists()||!r.file.exists())throw new AssertionError("Cleanup failed");
   CameraDownload.Cancel token=new CameraDownload.Cancel();token.cancel();
   try{CameraDownload.download("127.0.0.1",server.getLocalPort(),did,ticket,id,40,start,start+120,dir,"V380_2026-11-21_15-00-00",token,n->{});throw new AssertionError();}catch(InterruptedIOException expected){}
   System.out.println("PASS: AES striped payload, loopback encrypted download, split frame header, flow-control ACK, byte-identical raw, synthetic MP4 160x90/40 frames, overwrite refusal, cancellation cleanup");
  }finally{executor.shutdownNow();for(File f:Objects.requireNonNull(dir.listFiles()))f.delete();dir.delete();}
 }
}
