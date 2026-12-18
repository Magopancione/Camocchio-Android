package it.daniele.v380android;
import java.util.concurrent.*;
class LabReportTest {
 static void eq(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
    eq(LabReport.seekMs(2000,-5000,10000)==0);
    eq(LabReport.seekMs(5000,-5000,10000)==0);
    eq(LabReport.seekMs(5010,-5000,10000)==10);
    eq(LabReport.seekMs(9000,5000,10000)==9999);
    eq(LabReport.seekMs(0,0,0)==0);
    eq(LabReport.seekMs(Integer.MAX_VALUE,Integer.MAX_VALUE,Integer.MAX_VALUE)==Integer.MAX_VALUE-1);
    LabReport.clear();
    for(int i=0;i<240;i++)LabReport.add(LabReport.Event.SD_SAMPLE,i,100,10);
    String[] lines=LabReport.snapshot().split("\n");
    eq(lines.length==201&&lines[1].equals("SD_SAMPLE 40 100 10")&&lines[200].equals("SD_SAMPLE 239 100 10"));
    ExecutorService pool=Executors.newFixedThreadPool(3);
    try{
        Future<?>[] done=new Future<?>[3];
        for(int p=0;p<3;p++)done[p]=pool.submit(()->{for(int j=0;j<250;j++)LabReport.add(LabReport.Event.DAY_ITEM,j,1,0);});
        for(Future<?> f:done)f.get(3,TimeUnit.SECONDS);
    }finally{pool.shutdownNow();}
    lines=LabReport.snapshot().split("\n");eq(lines.length==201);
    for(int i=1;i<lines.length;i++)eq(lines[i].matches("DAY_ITEM [0-9]+ 1 0"));
    LabReport.clear();eq(LabReport.snapshot().trim().equals("Camocchio Android 0.16 Test"));
    System.out.println("PASS: seek boundaries, bounded report, concurrent writes and clear");
 }
}
