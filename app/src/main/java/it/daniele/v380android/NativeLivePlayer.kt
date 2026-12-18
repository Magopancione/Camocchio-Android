package it.daniele.v380android

import android.media.*
import android.os.SystemClock
import android.view.Surface
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer

/** Foreground-only single stream. Timing is estimated from receipt, not camera timestamps. */
internal class NativeLivePlayer(private val config:CameraConfig, private val high:Boolean,
    private val surface:Surface, private val sizeChanged:(Int,Int)->Unit, private val rendered:()->Unit, private val report:(String)->Unit) {
    private val socket=Socket()
    @Volatile private var closed=false
    @Volatile var volume=1f
    private val requested=SystemClock.elapsedRealtime()
    fun close(){closed=true;runCatching{socket.close()}}
    fun run(){
        var decoder:MediaCodec?=null
        var track:AudioTrack?=null
        var phase="configurazione"
        var received=0L
        try {
            if(closed)return
            require(config.port==8800 && NativeLiveWire.privateIpv4(config.host) && config.deviceId in 1L..0xffffffffL &&
                    config.username.toByteArray().size in 1..31 && config.password.toByteArray().size in 1..31)
            {"Configura IPv4 privata, porta 8800, Device ID e credenziali"}
            phase="login"
            val ticket=V380Protocol.login(config).ticket
            LabReport.add(LabReport.Event.LIVE_LOGIN_MS,SystemClock.elapsedRealtime()-requested,if(high)1 else 0,0)
            if(closed)return
            require(ticket!=0L){"Login senza sessione"}
            phase="connessione streaming"
            val connectStart=SystemClock.elapsedRealtime()
            socket.connect(InetSocketAddress(config.host,8800),4000)
            LabReport.add(LabReport.Event.LIVE_CONNECT_MS,SystemClock.elapsedRealtime()-connectStart,0,0)
            socket.tcpNoDelay=true
            val sets=arrayOfNulls<ByteArray>(3)
            var pictures=0L;var blocks=0L;var invalid=0L;var dropped=0L
            val first=java.util.concurrent.atomic.AtomicLong(-1L);var lastUi=0L;var lastLab=0L
            val info=MediaCodec.BufferInfo()
            fun drain(wait:Long=0){
                val codec=decoder?:return
                for(i in 0 until 16){
                    val idx=codec.dequeueOutputBuffer(info,if(i==0)wait else 0)
                    if(idx==MediaCodec.INFO_TRY_AGAIN_LATER)break
                    if(idx>=0){codec.releaseOutputBuffer(idx,true)}
                    if(idx==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){val f=codec.outputFormat;sizeChanged(f.getInteger(MediaFormat.KEY_WIDTH),f.getInteger(MediaFormat.KEY_HEIGHT))}
                }
            }
            phase="attesa pacchetti"
            NativeLiveWire.run(socket,config.deviceId,ticket,high){kind,body ->
                received++
                val now=SystemClock.elapsedRealtime()
                if(first.get()<0 && now-requested>18000)throw IOException("Nessun fotogramma decodificato")
                phase=if(decoder==null)"attesa parametri HEVC e fotogramma chiave" else if(first.get()<0)"attesa primo video dal decoder" else "riproduzione"
                if(kind==22){
                    if(decoder!=null){
                        val pcm=try{NativeLiveWire.pcm(body)}catch(e:IOException){invalid++;null}
                        if(pcm!=null){
                            if(track==null){
                                val size=AudioTrack.getMinBufferSize(8000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT)
                                if(size<=0)throw IOException("Audio PCM non disponibile sul dispositivo")
                                track=AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                                    .setAudioFormat(AudioFormat.Builder().setSampleRate(8000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                                    .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(maxOf(4040,size)).build()
                                track!!.setVolume(volume);track!!.play()
                            }
                            val audio=track!!;audio.setVolume(volume)
                            val n=audio.write(pcm,0,pcm.size,AudioTrack.WRITE_NON_BLOCKING)
                            if(n<0)throw IOException("Uscita audio non disponibile")
                            if(n<pcm.size)dropped++
                            blocks++
                        }
                    }
                }else {
                    val data=NativeLiveWire.video(body,ticket)
                    var pos=NativeLiveWire.start(data,0,data.size);var picture=false;var key=false
                    while(pos>=0){
                        val start=NativeLiveWire.nal(data,pos)
                        val next=NativeLiveWire.start(data,start,data.size)
                        if(start+2<=data.size){
                            val type=(data[start].toInt() ushr 1) and 63
                            if(type in 32..34 && decoder==null){
                                val length=(if(next<0)data.size else next)-start
                                if(length in 3..65536)sets[type-32]=data.copyOfRange(start,start+length)
                            }
                            if(type<32)picture=true
                            if(type in 16..23)key=true
                        }
                        pos=next
                    }
                    if(decoder==null && key && sets.all{it!=null}) {
                        val size=AnnexBMp4.hevcDimensions(sets[1]!!)
                        val format=MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC,size[0],size[1])
                        format.setByteBuffer("csd-0",ByteBuffer.wrap(sets.fold(ByteArray(0)){a,n->a+byteArrayOf(0,0,0,1)+n!!}))
                        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,2097152)
                        val codec=MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_HEVC)
                        decoder=codec;sizeChanged(size[0],size[1]);codec.configure(format,surface,null,0)
                        codec.setOnFrameRenderedListener({_,_,_->if(!closed&&first.compareAndSet(-1,SystemClock.elapsedRealtime()-requested)){LabReport.add(LabReport.Event.LIVE_FIRST_FRAME_MS,first.get(),if(high)1 else 0,0);rendered()}},android.os.Handler(android.os.Looper.getMainLooper()))
                        codec.start()
                    }
                    val codec=decoder
                    if(codec!=null && picture){
                        drain()
                        val idx=codec.dequeueInputBuffer(12000)
                        if(idx<0)throw IOException("Decoder video in ritardo: riavvia a qualità Bassa")
                        val buf=codec.getInputBuffer(idx)?:throw IOException("Buffer video non disponibile")
                        buf.clear();if(data.size>buf.remaining())throw IOException("Fotogramma troppo grande")
                        buf.put(data);codec.queueInputBuffer(idx,0,data.size,(now-requested)*1000,0);pictures++
                    }
                }
                drain()
                if(now-lastUi>=500){
                    val text=if(first.get()<0)"Attesa video" else if(blocks==0L)"Video attivo · audio in attesa" else "Video e traccia audio attivi"
                    report("$text\nPrimo video: ${first.get().takeIf{it>=0}?.let{"$it ms"} ?: "non ancora"} · frame: $pictures\nBlocchi IMA: $blocks · non validi: $invalid · uscita parziale: $dropped")
                    if(now-lastLab>=5000){LabReport.add(LabReport.Event.LIVE_AUDIO,blocks,invalid,dropped);lastLab=now}
                    lastUi=now
                }
            }
        }catch(e:Exception){if(!closed)LabReport.add(LabReport.Event.LIVE_END,received,SystemClock.elapsedRealtime()-requested,1);if(!closed)report("Live interrotto (${e.javaClass.simpleName}). Fase: $phase · pacchetti media: $received.")}
        finally{close();runCatching{track?.release()};runCatching{decoder?.release()}}
    }
}
