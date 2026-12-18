package it.daniele.v380android;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Dependency-free Annex-B to MP4 remuxer for the camera's non-reordered H.265/H.264 stream.
 * No decoding/re-encoding. Explicit constant frame rate, no invented audio/timestamps.
 * Reordered HEVC pictures are rejected; original raw input is retained by the caller.
 */
public final class AnnexBMp4 {
    public interface Check { void run() throws IOException; }
    public static final class Result {
        public final int width,height,frames; public final String codec;
        Result(int w,int h,int f,String c){width=w;height=h;frames=f;codec=c;}
    }
    private static final int MAX_NAL=8*1024*1024, MAX_SAMPLE=16*1024*1024;
    private static byte[] box(String name,byte[]...parts)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(b);
        int size=8;for(byte[]p:parts)size=Math.addExact(size,p.length);
        d.writeInt(size);d.writeBytes(name);for(byte[]p:parts)d.write(p);return b.toByteArray();
    }
    private static byte[] ints(int...v)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(b);for(int x:v)d.writeInt(x);return b.toByteArray();}
    private static byte[] shorts(int...v)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(b);for(int x:v)d.writeShort(x);return b.toByteArray();}
    private static byte[] join(byte[]...v)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();for(byte[]x:v)b.write(x);return b.toByteArray();}
    private static byte[] full(String n,int flags,byte[]...v)throws IOException{return box(n,ints(flags),join(v));}
    private static byte[] matrix()throws IOException{return ints(65536,0,0,0,65536,0,0,0,0x40000000);}
    private static final class Bits {
        final byte[] b;int p;
        Bits(byte[]nal,int header){ByteArrayOutputStream o=new ByteArrayOutputStream();int zeros=0;for(int i=header;i<nal.length;i++){int v=nal[i]&255;if(zeros>=2&&v==3){zeros=0;continue;}o.write(v);zeros=v==0?zeros+1:0;}b=o.toByteArray();}
        int read(int n)throws IOException{if(n<0||n>32||p+n>b.length*8)throw new IOException("SPS/traccia incompleta");int x=0;while(n-->0){x=(x<<1)|((b[p>>3]>>(7-(p&7)))&1);p++;}return x;}
        void skip(int n)throws IOException{while(n>0){int k=Math.min(n,32);read(k);n-=k;}}
        int ue()throws IOException{int z=0;while(read(1)==0){if(++z>29)throw new IOException("Codice SPS non valido");}return (1<<z)-1+read(z);}
        int se()throws IOException{int x=ue();return (x&1)==1?(x+1)/2:-x/2;}
    }
    private static final class Config {
        int w,h,chroma,depthY,depthC,layers,nested,profile,level;byte[]compat,constraints;
        int avcFrameOnly=1;
    }
    private static Config hevc(byte[]s)throws IOException{
        Bits b=new Bits(s,2);Config c=new Config();b.skip(4);c.layers=b.read(3)+1;c.nested=b.read(1);c.profile=b.read(8);
        c.compat=new byte[4];for(int i=0;i<4;i++)c.compat[i]=(byte)b.read(8);
        c.constraints=new byte[6];for(int i=0;i<6;i++)c.constraints[i]=(byte)b.read(8);c.level=b.read(8);
        int[]p=new int[8],l=new int[8];for(int i=0;i<c.layers-1;i++){p[i]=b.read(1);l[i]=b.read(1);}
        if(c.layers>1)b.skip((8-(c.layers-1))*2);
        for(int i=0;i<c.layers-1;i++){if(p[i]!=0)b.skip(88);if(l[i]!=0)b.skip(8);}
        b.ue();c.chroma=b.ue();if(c.chroma>3)throw new IOException("Chroma HEVC non valido");int separate=c.chroma==3?b.read(1):0;
        c.w=b.ue();c.h=b.ue();
        if(b.read(1)!=0){int x=(c.chroma==1||c.chroma==2)&&separate==0?2:1,y=c.chroma==1&&separate==0?2:1;int left=b.ue(),right=b.ue(),top=b.ue(),bottom=b.ue();c.w-=x*(left+right);c.h-=y*(top+bottom);}
        c.depthY=b.ue();c.depthC=b.ue();b.ue();
        boolean all=b.read(1)!=0;
        for(int i=all?0:c.layers-1;i<c.layers;i++){b.ue();int reorder=b.ue();b.ue();if(reorder!=0)throw new IOException("HEVC con riordino frame: conservato originale, remux non supportato");}
        validate(c);return c;
    }
   static int[] hevcDimensions(byte[] sps) throws IOException { Config c=hevc(sps);return new int[]{c.w,c.h}; }
  private static Config avc(byte[]s)throws IOException{
        Bits b=new Bits(s,1);Config c=new Config();int profile=b.read(8);b.skip(16);b.ue();c.chroma=1;
        if(Arrays.asList(100,110,122,244,44,83,86,118,128,138,139,134,135).contains(profile)){
            c.chroma=b.ue();if(c.chroma==3)b.skip(1);c.depthY=b.ue();c.depthC=b.ue();b.skip(1);
            if(b.read(1)!=0){for(int i=0;i<(c.chroma==3?12:8);i++)if(b.read(1)!=0){int last=8,next=8;for(int j=0;j<(i<6?16:64);j++){if(next!=0)next=(last+b.se()+256)%256;last=next==0?last:next;}}}
        }
        b.ue();int poc=b.ue();if(poc==0)b.ue();else if(poc==1){b.skip(1);b.se();b.se();int n=b.ue();if(n>256)throw new IOException("SPS AVC non valido");for(int i=0;i<n;i++)b.se();}
        b.ue();b.skip(1);int width=b.ue()+1,height=b.ue()+1;c.avcFrameOnly=b.read(1);if(c.avcFrameOnly==0)b.skip(1);b.skip(1);
        int left=0,right=0,top=0,bottom=0;if(b.read(1)!=0){left=b.ue();right=b.ue();top=b.ue();bottom=b.ue();}
        int x=c.chroma==0||c.chroma==3?1:2,y=(c.chroma==1?2:1)*(2-c.avcFrameOnly);
        c.w=width*16-x*(left+right);c.h=height*16*(2-c.avcFrameOnly)-y*(top+bottom);validate(c);return c;
    }
    private static void validate(Config c)throws IOException{if(c.w<=0||c.h<=0||c.w>8192||c.h>8192)throw new IOException("Dimensioni video non valide");}
    private interface NalSink{void nal(byte[]n)throws IOException;}
    private static void nals(File f,NalSink sink,Check check)throws IOException{
        try(InputStream in=new BufferedInputStream(new FileInputStream(f),65536)){
            ByteArrayOutputStream n=new ByteArrayOutputStream();int zeros=0,v;boolean begun=false;int count=0;
            while((v=in.read())!=-1){
                if((++count&65535)==0)check.run();
                if(v==0){zeros++;continue;}
                if(v==1&&zeros>=2){if(begun&&n.size()>0)sink.nal(n.toByteArray());n.reset();begun=true;zeros=0;continue;}
                if(begun){if((long)n.size()+zeros+1>MAX_NAL)throw new IOException("NAL oltre il limite");while(zeros-->0)n.write(0);n.write(v);}zeros=0;
            }
            if(begun&&n.size()>0)sink.nal(n.toByteArray());
        }
    }
    private static final class Writer {
        final RandomAccessFile out;final boolean hevc;final Check check;
        final List<Integer>sizes=new ArrayList<>(),sync=new ArrayList<>();
        final ByteArrayOutputStream sample=new ByteArrayOutputStream();boolean vcl,key;
        byte[]vps,sps,pps;Config config;
        Writer(RandomAccessFile o,boolean h,Check c){out=o;hevc=h;check=c;}
        void nal(byte[]n)throws IOException{
            check.run();if(n.length<(hevc?3:2))throw new IOException("NAL incompleta");int t=hevc?(n[0]>>1)&63:n[0]&31;
            boolean video=hevc?t<=31:t>=1&&t<=5;
            boolean first=false;
            if(video){if(hevc)first=(n[2]&128)!=0;else{Bits b=new Bits(n,1);first=b.ue()==0;int slice=b.ue()%5;if(slice==1)throw new IOException("AVC con B-frame: remux non supportato");}}
            if(vcl&&((video&&first)||(hevc?(t>=32&&t<=35)||t==39:t==7||t==8||t==9)))flush();
            if(hevc&&t==32){vps=consistent(vps,n);return;}
            if(t==(hevc?33:7)){sps=consistent(sps,n);config=hevc?hevc(n):avc(n);return;}
            if(t==(hevc?34:8)){pps=consistent(pps,n);return;}
            if(t==(hevc?35:9)||t==(hevc?36:10)||t==(hevc?37:11))return;
            if(video){vcl=true;key|=hevc?t>=16&&t<=23:t==5;}
            if(sample.size()+4L+n.length>MAX_SAMPLE)throw new IOException("Frame oltre il limite");
            sample.write(ints(n.length));sample.write(n);
        }
        byte[]consistent(byte[]old,byte[]n)throws IOException{if(old!=null&&!Arrays.equals(old,n))throw new IOException("Parametri video cambiati durante la registrazione");return n;}
        void flush()throws IOException{if(!vcl)return;if(sizes.size()>=200000)throw new IOException("Troppi fotogrammi");sizes.add(sample.size());if(key)sync.add(sizes.size());sample.writeTo(new OutputStream(){public void write(int b)throws IOException{out.write(b);}public void write(byte[]b,int o,int l)throws IOException{out.write(b,o,l);}});sample.reset();vcl=false;key=false;}
    }
    private static byte[] codecConfig(Writer w)throws IOException{
        if(w.sps==null||w.pps==null||(w.hevc&&w.vps==null))throw new IOException("Mancano i parametri video SPS/PPS/VPS");
        if(!w.hevc){return box("avcC",new byte[]{1,w.sps[1],w.sps[2],w.sps[3],(byte)255,(byte)225},shorts(w.sps.length),w.sps,new byte[]{1},shorts(w.pps.length),w.pps);}
        Config c=w.config;ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(b);
        d.writeByte(1);d.writeByte(c.profile);d.write(c.compat);d.write(c.constraints);d.writeByte(c.level);d.writeShort(0xf000);d.writeByte(0xfc);d.writeByte(0xfc|c.chroma);d.writeByte(0xf8|c.depthY);d.writeByte(0xf8|c.depthC);d.writeShort(0);d.writeByte((c.layers<<3)|(c.nested<<2)|3);d.writeByte(3);
        byte[][]sets={w.vps,w.sps,w.pps};for(int i=0;i<3;i++){d.writeByte(0x80|32+i);d.writeShort(1);d.writeShort(sets[i].length);d.write(sets[i]);}
        return box("hvcC",b.toByteArray());
    }
    private static byte[] moov(Writer w,int fps,long offset)throws IOException{
        Config c=w.config;int n=w.sizes.size(),duration=Math.multiplyExact(n,1000),scale=fps*1000;
        byte[] mvhd=full("mvhd",0,ints(0,0,scale,duration,65536),shorts(256,0),ints(0,0),matrix(),new byte[24],ints(2));
        byte[] tkhd=full("tkhd",7,ints(0,0,1,0,duration,0,0),shorts(0,0,0,0),matrix(),ints(c.w<<16,c.h<<16));
        byte[] mdhd=full("mdhd",0,ints(0,0,scale,duration),shorts(0x55c4,0));
        byte[] hdlr=full("hdlr",0,ints(0),"vide".getBytes(StandardCharsets.US_ASCII),new byte[12],"Camocchio Video\0".getBytes(StandardCharsets.US_ASCII));
        byte[] visual=join(new byte[6],shorts(1),new byte[16],shorts(c.w,c.h),ints(0x00480000,0x00480000,0),shorts(1),new byte[32],shorts(24,65535));
        byte[] entry=box(w.hevc?"hvc1":"avc1",visual,codecConfig(w));
        byte[] stsd=full("stsd",0,ints(1),entry),stts=full("stts",0,ints(1,n,1000));
        byte[] stsc=full("stsc",0,ints(1,1,n,1));
        ByteArrayOutputStream sizes=new ByteArrayOutputStream();DataOutputStream sd=new DataOutputStream(sizes);for(int x:w.sizes)sd.writeInt(x);
        byte[] stsz=full("stsz",0,ints(0,n),sizes.toByteArray()),stco=full("stco",0,ints(1,(int)offset));
        ByteArrayOutputStream keys=new ByteArrayOutputStream();DataOutputStream kd=new DataOutputStream(keys);for(int x:w.sync)kd.writeInt(x);
        byte[] stss=full("stss",0,ints(w.sync.size()),keys.toByteArray());
        byte[] stbl=box("stbl",stsd,stts,stsc,stsz,stco,stss);
        byte[] dinf=box("dinf",full("dref",0,ints(1),full("url ",1)));
        byte[] minf=box("minf",full("vmhd",1,shorts(0,0,0,0)),dinf,stbl);
        return box("moov",mvhd,box("trak",tkhd,box("mdia",mdhd,hdlr,minf)));
    }
    public static Result mux(File input,File output,boolean hevc,int fps,Check check)throws IOException{
        if(fps<1||fps>60)throw new IOException("FPS non validi (1-60)");
        if(input.getCanonicalFile().equals(output.getCanonicalFile()))throw new IOException("Input e output coincidono");
        if(output.exists())throw new IOException("MP4 gia presente");
        boolean ok=false;
        try(RandomAccessFile out=new RandomAccessFile(output,"rw")){
            out.setLength(0);out.write(box("ftyp",join("isom".getBytes(StandardCharsets.US_ASCII),ints(512),"isomiso6mp41".getBytes(StandardCharsets.US_ASCII))));
            long mdat=out.getFilePointer();out.writeInt(0);out.writeBytes("mdat");long offset=out.getFilePointer();
            Writer w=new Writer(out,hevc,check);nals(input,w::nal,check);w.flush();
            if(w.sizes.isEmpty()||w.config==null||w.sync.isEmpty())throw new IOException("Video privo di fotogrammi/parametri validi");
            long end=out.getFilePointer();if(end-mdat>0x7fffffffL)throw new IOException("Video troppo grande");out.seek(mdat);out.writeInt((int)(end-mdat));out.seek(end);out.write(moov(w,fps,offset));out.getFD().sync();check.run();ok=true;
            return new Result(w.config.w,w.config.h,w.sizes.size(),hevc?"hevc":"h264");
        }finally{if(!ok)output.delete();}
    }
    private AnnexBMp4(){}
}
