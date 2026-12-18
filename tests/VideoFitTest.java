package it.daniele.v380android;
import java.util.Arrays;
class VideoFitTest {
 static void eq(int[] got,int w,int h){if(!Arrays.equals(got,new int[]{w,h}))throw new AssertionError(Arrays.toString(got));}
 public static void main(String[] args){
  eq(VideoFit.inside(1600,900,1920,1080),1600,900);
  eq(VideoFit.inside(1600,900,640,480),1200,900);
  eq(VideoFit.inside(1600,900,1080,1920),506,900);
  eq(VideoFit.inside(450,800,1920,1080),450,253);
  eq(VideoFit.inside(1600,900,0,0),1600,900);
  eq(VideoFit.inside(0,800,640,480),0,0);
  System.out.println("PASS: proportional landscape, 4:3 and portrait sizing");
 }
}
