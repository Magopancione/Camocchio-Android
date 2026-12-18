package it.daniele.v380android;
import java.util.LinkedHashSet;
/** Bounded stable deduplication: only one task per recording per user batch. */
public final class BatchPlan {
 public static String[] unique(String[] names,int max){
  if(names==null||max<1||max>100)throw new IllegalArgumentException("Coda non valida");
  LinkedHashSet<String> unique=new LinkedHashSet<>();
  for(String name:names){
   if(name==null||!name.matches("V380_[0-9_-]+"))throw new IllegalArgumentException("Nome registrazione non valido");
   unique.add(name);if(unique.size()>max)throw new IllegalArgumentException("Massimo "+max+" video per coda");
  }
  return unique.toArray(new String[0]);
 }
 private BatchPlan(){}
}
