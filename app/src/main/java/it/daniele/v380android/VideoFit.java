package it.daniele.v380android;

/** Fit the decoded image inside the viewport, preserving its aspect ratio. */
final class VideoFit {
    static int[] inside(int width,int height,int videoWidth,int videoHeight) {
        if(width<=0 || height<=0)return new int[]{0,0};
        if(videoWidth<=0 || videoHeight<=0){videoWidth=16;videoHeight=9;}
        if((long)width*videoHeight <= (long)height*videoWidth)
            return new int[]{width,Math.max(1,(int)((long)width*videoHeight/videoWidth))};
        return new int[]{Math.max(1,(int)((long)height*videoWidth/videoHeight)),height};
    }
}
