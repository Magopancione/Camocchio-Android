package it.daniele.v380android;

/** Pure scheduling logic shared by native preview extraction and host tests. */
public final class PreviewPlan {
 public final long[] timesUs; public final long delayMs;
 private PreviewPlan(long[] times,long delay){timesUs=times;delayMs=delay;}
 public static PreviewPlan create(long durationMs,int wanted,double loopSeconds,double fromSeconds,double toSeconds){
  if(durationMs<=0||durationMs>24L*60*60*1000)throw new IllegalArgumentException("Durata video non valida");
  if(!Double.isFinite(loopSeconds)||!Double.isFinite(fromSeconds)||!Double.isFinite(toSeconds))throw new IllegalArgumentException("Parametri anteprima non validi");
  if(wanted<3||wanted>60||loopSeconds<1||loopSeconds>60||fromSeconds<0||toSeconds<=fromSeconds||toSeconds>86400)throw new IllegalArgumentException("Anteprima: 3-60 frame, loop 1-60 s, intervallo crescente");
  long end=Math.min(durationMs,Math.round(toSeconds*1000));
  long start=Math.min(Math.round(fromSeconds*1000),Math.max(0,end-500));
  long span=Math.max(1,end-start);
  int count=Math.max(1,Math.min(wanted,(int)Math.max(1,span/100)));
  long[]times=new long[count];
  for(int i=0;i<count;i++)times[i]=Math.min((durationMs-1)*1000,(start+(span*i/count))*1000);
  return new PreviewPlan(times,Math.max(16,Math.round(loopSeconds*1000/count)));
 }
 private PreviewPlan(){timesUs=null;delayMs=0;}
}
