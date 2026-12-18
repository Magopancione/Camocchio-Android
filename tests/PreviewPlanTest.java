package it.daniele.v380android;

public class PreviewPlanTest {
 private static void require(boolean value){if(!value)throw new AssertionError();}
 private static void invalid(Runnable r){try{r.run();throw new AssertionError("Invalid settings accepted");}catch(IllegalArgumentException expected){}}
 public static void main(String[]args){
  PreviewPlan p=PreviewPlan.create(119100,50,10,10,60);
  require(p.timesUs.length==50&&p.delayMs==200&&p.timesUs[0]==10000000&&p.timesUs[49]==59000000);
  PreviewPlan fast=PreviewPlan.create(119100,60,5,0,119);
  require(fast.timesUs.length==60&&fast.delayMs==83);
  PreviewPlan shortVideo=PreviewPlan.create(2000,50,10,10,60);
  require(shortVideo.timesUs.length==5);
  for(long time:shortVideo.timesUs)require(time>=0&&time<2000000);
  PreviewPlan tiny=PreviewPlan.create(1,60,1,10,60);require(tiny.timesUs.length==1&&tiny.timesUs[0]==0);
  invalid(()->PreviewPlan.create(0,50,10,10,60));
  invalid(()->PreviewPlan.create(10000,0,10,10,60));
  invalid(()->PreviewPlan.create(10000,61,10,10,60));
  invalid(()->PreviewPlan.create(10000,50,Double.NaN,10,60));
  invalid(()->PreviewPlan.create(10000,50,Double.POSITIVE_INFINITY,10,60));
  invalid(()->PreviewPlan.create(10000,50,10,60,10));
  invalid(()->PreviewPlan.create(10000,50,10,-1,60));
  invalid(()->PreviewPlan.create(10000,50,10,0,86401));
  for(int n=3;n<=60;n++)for(long duration:new long[]{1,10,500,2000,119100,86400000}){
   PreviewPlan x=PreviewPlan.create(duration,n,5,10,60);
   require(x.timesUs.length>=1&&x.timesUs.length<=n&&x.delayMs>=16);
   long prev=-1;for(long t:x.timesUs){require(t>=0&&t<duration*1000&&t>=prev);prev=t;}
  }
  System.out.println("PASS: preview timing, continuous-loop delay, short/tiny video clipping, 348 boundary combinations, invalid/NaN/infinite input rejection");
 }
}
