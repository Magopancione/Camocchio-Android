package it.daniele.v380android;
import java.util.Arrays;
public final class BatchPlanTest {
 private static void invalid(Runnable r){try{r.run();throw new AssertionError("Invalid batch accepted");}catch(IllegalArgumentException expected){}}
 public static void main(String[]args){
  String a="V380_2026-11-21_09-43-52",b="V380_2026-11-21_09-45-52";
  if(!Arrays.equals(BatchPlan.unique(new String[]{a,b,a},20),new String[]{a,b}))throw new AssertionError("Order or dedup");
  if(BatchPlan.unique(new String[0],20).length!=0)throw new AssertionError();
  String[]twenty=new String[20];for(int i=0;i<20;i++)twenty[i]="V380_2026-11-21_09-43-"+i;
  if(BatchPlan.unique(twenty,20).length!=20)throw new AssertionError();
  String[]over=Arrays.copyOf(twenty,21);over[20]="V380_2026-11-21_10-00-00";
  invalid(()->BatchPlan.unique(over,20));
  invalid(()->BatchPlan.unique(new String[]{"../escape"},20));
  invalid(()->BatchPlan.unique(new String[]{null},20));
  invalid(()->BatchPlan.unique(null,20));
  invalid(()->BatchPlan.unique(new String[]{a},0));
  invalid(()->BatchPlan.unique(new String[]{a},101));
  System.out.println("PASS: batch stable order, deduplication, 20-item limit, empty input, unsafe/null name rejection");
 }
}
