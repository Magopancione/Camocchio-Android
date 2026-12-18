package it.daniele.v380android;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
final class NativeLiveWireTest {
 static ByteBuffer le(byte[] b){return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);}
 static void check(boolean v){if(!v)throw new AssertionError();}
 static void fragment(DataOutputStream out,int kind,int index,byte[] b,int offset,int size)throws Exception{
    byte[] h=le(new byte[12]).put(0,(byte)127).put(1,(byte)kind).putShort(3,(short)2).putShort(5,(short)index).putShort(7,(short)size).array();
    out.write(h,0,4);out.write(h,4,8);out.write(b,offset,size);
 }
 public static void main(String[] args)throws Exception{
    check(NativeLiveWire.privateIpv4("192.168.10.3"));check(!NativeLiveWire.privateIpv4("127.0.0.1"));check(!NativeLiveWire.privateIpv4("172.32.0.1"));
    byte[] adpcm=Files.readAllBytes(Paths.get(args[0])), reference=Files.readAllBytes(Paths.get(args[1]));
    ByteArrayOutputStream decoded=new ByteArrayOutputStream();
    for(int i=0;i<adpcm.length;i+=256){byte[] body=new byte[272];System.arraycopy(adpcm,i,body,16,256);decoded.write(NativeLiveWire.pcm(body));}
    check(Arrays.equals(Arrays.copyOf(decoded.toByteArray(),reference.length),reference));
    ByteArrayOutputStream sd=new ByteArrayOutputStream();
    for(int i=0;i<adpcm.length;i+=256)sd.write(NativeLiveWire.sdPcm(Arrays.copyOfRange(adpcm,i,i+256)));
    check(Arrays.equals(sd.toByteArray(),decoded.toByteArray()));
    try{NativeLiveWire.sdPcm(new byte[272]);throw new AssertionError();}catch(IOException expected){}
    for(long d=0;d<1000;d++){
      boolean accepted;
      try{accepted=!SdPreviewCadence.offsets(d).isEmpty();}catch(IllegalArgumentException ex){accepted=false;}
      check(accepted==SdPreviewCadence.eligible(d));
    }
    List<Long> at=SdPreviewCadence.offsets(120);
    check(at.size()==28&&at.get(0)==10L&&at.get(16)==58L&&at.get(17)==65L&&at.get(27)==115L);
    check(SdPreviewCadence.offsets(10).isEmpty()&&SdPreviewCadence.offsets(11).equals(Arrays.asList(10L)));
    try{SdPreviewCadence.offsets(3600);throw new AssertionError();}catch(IllegalArgumentException expected){}
    System.out.println("PASS: SD IMA equals FFmpeg reference, invalid block rejected, cadence and 60-frame bound");
    byte[] video=Files.readAllBytes(Paths.get(args[2]));
    int v=NativeLiveWire.start(video,0,video.length);boolean found=false;
    while(v>=0){int nal=NativeLiveWire.nal(video,v),next=NativeLiveWire.start(video,nal,video.length);
        if(((video[nal]>>1)&63)==33){int[] dim=AnnexBMp4.hevcDimensions(Arrays.copyOfRange(video,nal,next));check(dim[0]==160&&dim[1]==90);found=true;break;}v=next;}
    check(found);
    byte[] block=new byte[272];System.arraycopy(adpcm,0,block,16,256);
    ExecutorService pool=Executors.newSingleThreadExecutor();
    try{
      for(boolean high:new boolean[]{false,true})try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress());Socket client=new Socket(server.getInetAddress(),server.getLocalPort())){
        Future<?> f=pool.submit(()->{try(Socket peer=server.accept()){
            peer.setSoTimeout(4000);DataInputStream in=new DataInputStream(peer.getInputStream());DataOutputStream out=new DataOutputStream(peer.getOutputStream());
            byte[] request=new byte[256];in.readFully(request);check(le(request).getInt(0)==301&&le(request).getInt(26)==(high?1:0));
            out.write(le(new byte[412]).putInt(0,401).putInt(4,1001).array());out.flush();
            byte[] start=new byte[412];in.readFully(start);check(le(start).getInt(0)==303);
            fragment(out,22,0,block,0,106);fragment(out,22,1,block,106,166);out.flush();
        }catch(Exception e){throw new RuntimeException(e);}});
        List<byte[]> got=new ArrayList<>();try{NativeLiveWire.run(client,12,34,high,(k,b)->{check(k==22);got.add(b);client.close();});}finally{f.get(6,TimeUnit.SECONDS);}
        check(got.size()==1&&Arrays.equals(got.get(0),block));
      }
    }finally{pool.shutdownNow();}
    System.out.println("PASS Live wire: profiles 0/1, setup, fragmented audio, SPS 160x90, PCM byte-exact vs FFmpeg");
 }
}
