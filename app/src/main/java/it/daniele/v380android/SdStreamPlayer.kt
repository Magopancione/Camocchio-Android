package it.daniele.v380android

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import java.io.IOException
import java.nio.ByteBuffer

/** 0.15: progressive microSD playback with audio. A seek is a new session at the requested second. */
internal class SdStreamPlayer(
    private val config:CameraConfig, private val segment:Segment, private val offsetSec:Long, private val fps:Int,
    private val surface:Surface, private val sizeChanged:(Int,Int)->Unit, private val position:(Long)->Unit,
    private val report:(String,Boolean)->Unit) {
    private val token=CameraDownload.Cancel()
    @Volatile var volume=1f
    @Volatile private var closed=false
    fun close(){closed=true;token.cancel()}

    fun run(){
        var decoder:MediaCodec?=null
        var track:AudioTrack?=null
        val hevcSets=arrayOfNulls<ByteArray>(3)
        var avcSps:ByteArray?=null
        var avcPps:ByteArray?=null
        var hevc:Boolean?=null
        var frames=0L
        var t0=0L
        val frameUs=1_000_000L/fps.coerceIn(1,60)
        val info=MediaCodec.BufferInfo()
        fun drain(){
            val c=decoder?:return
            for(i in 0 until 16){
                val idx=c.dequeueOutputBuffer(info,0)
                if(idx==MediaCodec.INFO_TRY_AGAIN_LATER)break
                if(idx==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    val f=c.outputFormat
                    sizeChanged(f.getInteger(MediaFormat.KEY_WIDTH),f.getInteger(MediaFormat.KEY_HEIGHT))
                }else if(idx>=0){
                    c.releaseOutputBuffer(idx,t0+info.presentationTimeUs*1000)
                }
            }
        }
        try{
            val start=segment.start+offsetSec
            if(start>=segment.end){report(tr("Fine della registrazione","End of recording"),true);return}
            report(tr("Connessione alla microSD…","Connecting to the microSD…"),false)
            val login=V380Protocol.login(config)
            token.run()
            val ended=CameraDownload.play(config.host,config.port,config.deviceId,login.ticket,segment.id,segment.type,start,token,object:CameraDownload.StreamSink{
                override fun video(annexb:ByteArray){
                    if(closed)return
                    val first=NativeLiveWire.start(annexb,0,annexb.size)
                    if(first<0)return
                    if(hevc==null){val b=annexb[NativeLiveWire.nal(annexb,first)].toInt();hevc=(b and 31) !in setOf(1,5,7,8)}
                    val isHevc=hevc==true
                    var pos=first;var picture=false;var key=false
                    while(pos>=0){
                        val s=NativeLiveWire.nal(annexb,pos)
                        val next=NativeLiveWire.start(annexb,s,annexb.size)
                        val end=if(next<0)annexb.size else next
                        if(s<end){
                            val t=if(isHevc)(annexb[s].toInt() ushr 1) and 63 else annexb[s].toInt() and 31
                            val len=end-s
                            if(isHevc){
                                if(t in 32..34&&decoder==null&&len in 3..65536)hevcSets[t-32]=annexb.copyOfRange(s,end)
                                if(t<32)picture=true
                                if(t in 16..23)key=true
                            }else{
                                if(t==7&&decoder==null&&len<=65536)avcSps=annexb.copyOfRange(s,end)
                                if(t==8&&decoder==null&&len<=65536)avcPps=annexb.copyOfRange(s,end)
                                if(t in 1..5)picture=true
                                if(t==5)key=true
                            }
                        }
                        pos=next
                    }
                    val start4=byteArrayOf(0,0,0,1)
                    if(decoder==null&&key){
                        val format:MediaFormat?=if(isHevc&&hevcSets.all{it!=null}){
                            val size=AnnexBMp4.hevcDimensions(hevcSets[1]!!)
                            sizeChanged(size[0],size[1])
                            MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC,size[0],size[1]).apply{
                                setByteBuffer("csd-0",ByteBuffer.wrap(hevcSets.fold(ByteArray(0)){acc,n->acc+start4+n!!}))
                            }
                        }else if(!isHevc&&avcSps!=null&&avcPps!=null){
                            MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC,1920,1080).apply{
                                setByteBuffer("csd-0",ByteBuffer.wrap(start4+avcSps!!))
                                setByteBuffer("csd-1",ByteBuffer.wrap(start4+avcPps!!))
                            }
                        }else null
                        if(format!=null){
                            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,4*1024*1024)
                            val codec=MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
                            decoder=codec
                            codec.configure(format,surface,null,0)
                            codec.start()
                            t0=System.nanoTime()+350_000_000L
                            report(tr("In riproduzione","Playing"),false)
                        }
                    }
                    val codec=decoder?:return
                    if(!picture)return
                    drain()
                    val idx=codec.dequeueInputBuffer(200_000)
                    if(idx<0)throw IOException("Decoder video in ritardo")
                    val buf=codec.getInputBuffer(idx)?:throw IOException("Buffer video non disponibile")
                    buf.clear()
                    if(annexb.size>buf.remaining())throw IOException("Fotogramma troppo grande")
                    buf.put(annexb)
                    val pts=frames*frameUs
                    codec.queueInputBuffer(idx,0,annexb.size,pts,0)
                    frames++
                    position(offsetSec*1000+pts/1000)
                    drain()
                    // Pace reading on the wall clock; TCP back-pressure slows the camera.
                    val ahead=(t0+pts*1000)-System.nanoTime()-400_000_000L
                    if(ahead>0)Thread.sleep(ahead/1_000_000L,(ahead%1_000_000L).toInt())
                }
                override fun audio(pcm:ByteArray){
                    if(closed||decoder==null)return
                    var t=track
                    if(t==null){
                        val min=AudioTrack.getMinBufferSize(8000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT)
                        if(min<=0)return
                        t=AudioTrack.Builder()
                            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                            .setAudioFormat(AudioFormat.Builder().setSampleRate(8000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(maxOf(min,8080)).build()
                        track=t
                        t.play()
                    }
                    t.setVolume(volume)
                    t.write(pcm,0,pcm.size,AudioTrack.WRITE_NON_BLOCKING)
                }
            })
            if(!closed){
                // Let the decoder show the last queued pictures before declaring the end.
                val until=System.nanoTime()+1_500_000_000L
                while(!closed&&System.nanoTime()<until){drain();Thread.sleep(40)}
                report(if(ended)tr("Fine della registrazione","End of recording") else tr("Flusso terminato","Stream ended"),true)
            }
        }catch(e:Exception){
            if(!closed)report(tr("Riproduzione interrotta","Playback interrupted")+" (${e.javaClass.simpleName}: ${e.message?:""})",true)
        }finally{
            runCatching{track?.stop()};runCatching{track?.release()}
            runCatching{decoder?.stop()};runCatching{decoder?.release()}
        }
    }
}
