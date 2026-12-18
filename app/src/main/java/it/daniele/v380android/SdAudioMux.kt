package it.daniele.v380android

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** Offline AAC-LC encoding; copies the original compressed video without recoding it. */
internal object SdAudioMux {
    private const val RATE=8000
    private const val AAC="audio/mp4a-latm"
    fun merge(video:File,pcm:File,target:File,token:CameraDownload.Cancel){
        val extractor=MediaExtractor()
        var encoder:MediaCodec?=null
        var muxer:MediaMuxer?=null
        var muxStarted=false
        try {
            extractor.setDataSource(video.absolutePath)
            val source=(0 until extractor.trackCount).first{extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/")==true}
            extractor.selectTrack(source)
            val writer=MediaMuxer(target.absolutePath,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);muxer=writer
            val videoTrack=writer.addTrack(extractor.getTrackFormat(source))
            val codec=MediaCodec.createEncoderByType(AAC);encoder=codec
            val format=MediaFormat.createAudioFormat(AAC,RATE,1)
            format.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            format.setInteger(MediaFormat.KEY_BIT_RATE,16000)
            codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);codec.start()
            var audioTrack=-1;var eosIn=false;var eosOut=false;var audioWritten=0;var samples=0L
            val info=MediaCodec.BufferInfo();var lastProgress=System.nanoTime()
            pcm.inputStream().buffered().use{input->
                // Each input block is a whole decoded IMA block, so sample boundaries are preserved.
                val chunk=ByteArray(1010)
                while(!eosOut){
                    token.run();check(System.nanoTime()-lastProgress<10_000_000_000L){"Timeout del codificatore AAC"}
                    if(!eosIn){
                        val idx=codec.dequeueInputBuffer(5000)
                        if(idx>=0){
                            var n=0
                            while(n<chunk.size){val k=input.read(chunk,n,chunk.size-n);if(k<0)break;n+=k}
                            val buf=checkNotNull(codec.getInputBuffer(idx));buf.clear();check(n%2==0&&n<=buf.remaining());buf.put(chunk,0,n)
                            eosIn=n==0
                            codec.queueInputBuffer(idx,0,n,samples*1_000_000/RATE,if(eosIn)MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                            samples+=n/2;lastProgress=System.nanoTime()
                        }
                    }
                    when(val idx=codec.dequeueOutputBuffer(info,5000)){
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED->{check(!muxStarted);audioTrack=writer.addTrack(codec.outputFormat);writer.start();muxStarted=true;lastProgress=System.nanoTime()}
                        else->if(idx>=0){
                            if(info.size>0&&(info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                                check(muxStarted);val buf=checkNotNull(codec.getOutputBuffer(idx));buf.position(info.offset);buf.limit(info.offset+info.size)
                                writer.writeSampleData(audioTrack,buf,info);audioWritten++
                            }
                            eosOut=(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0
                            codec.releaseOutputBuffer(idx,false);lastProgress=System.nanoTime()
                        }
                    }
                }
            }
            check(audioWritten>0){"Nessun campione AAC generato"}
            val buffer=ByteBuffer.allocateDirect(16*1024*1024)
            while(extractor.sampleTime>=0){
                token.run();buffer.clear()
                val length=extractor.readSampleData(buffer,0);if(length<0)break
                info.set(0,length,extractor.sampleTime,if((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC)!=0)MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                writer.writeSampleData(videoTrack,buffer,info);extractor.advance()
            }
            writer.stop();muxStarted=false
        } finally {
            if(muxStarted)runCatching{muxer?.stop()}
            runCatching{muxer?.release()};runCatching{encoder?.release()};extractor.release()
        }
    }
}
