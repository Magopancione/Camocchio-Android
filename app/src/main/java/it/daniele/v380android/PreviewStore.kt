package it.daniele.v380android

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.max
import kotlin.math.roundToInt

/** Independent video, preview and source-record storage. No credentials in metadata. */
data class PreviewOptions(val frames:Int=20,val loopSeconds:Double=5.0,val start:Double=10.0,val end:Double=60.0,val fast:Boolean=true)
data class PreviewData(val frames:List<File>,val delayMs:Long,val mode:String="unknown",val fallback:String="",val eventCount:Int?=null)
data class SourceRecord(val segment:Segment,val host:String,val deviceId:Long)
data class GalleryEntry(val name:String,val video:File?,val preview:PreviewData?,val source:SourceRecord?)
object PreviewStore {
 private fun syncTimestamps(mp4:File,times:LongArray,token:CameraDownload.Cancel):LongArray{
  val extractor=MediaExtractor()
  try{
   extractor.setDataSource(mp4.absolutePath)
   val track=(0 until extractor.trackCount).firstOrNull{extractor.getTrackFormat(it).getString("mime")?.startsWith("video/")==true}?:return times
   extractor.selectTrack(track)
   return LongArray(times.size){i ->token.run();extractor.seekTo(times[i],MediaExtractor.SEEK_TO_CLOSEST_SYNC);extractor.sampleTime.takeIf{it>=0}?:times[i]}
  }catch(e:java.io.InterruptedIOException){throw e}
  catch(e:Exception){return times}
  finally{extractor.release()}
 }

 fun valid(name:String)=name.matches(Regex("V380_[0-9_-]+"))
 fun stem(g:Segment)="V380_"+SimpleDateFormat("yyyy-MM-dd_HH-mm-ss",Locale.US).format(Date(g.start*1000))
 fun videos(ctx:Context)=File(ctx.filesDir,"videos")
 private fun root(ctx:Context)=File(ctx.filesDir,"previews")
 private fun records(ctx:Context)=File(ctx.filesDir,"recordings")
 fun video(ctx:Context,name:String):File?{
  require(valid(name)){"Nome video non valido"}
  return listOf("mp4","h265","h264").map{File(videos(ctx),"$name.$it")}.firstOrNull{it.isFile&&it.length()>0}
 }
 fun saveSource(ctx:Context,g:Segment,c:CameraConfig){
  val dir=records(ctx);check(dir.isDirectory||dir.mkdirs()){"Metadati non salvabili"}
  val j=JSONObject().put("id",g.id).put("type",g.type).put("start",g.start).put("end",g.end).put("host",c.host).put("deviceId",c.deviceId)
  val f=File(dir,"${stem(g)}.json");val tmp=File(dir,"${stem(g)}.json.part")
  tmp.writeText(j.toString());if(!tmp.renameTo(f)){tmp.delete();throw IllegalStateException("Salvataggio metadati non riuscito")}
 }
 fun source(ctx:Context,name:String):SourceRecord?=try{
  require(valid(name));val j=JSONObject(File(records(ctx),"$name.json").readText())
  SourceRecord(Segment(j.getLong("id"),j.getInt("type"),j.getLong("start"),j.getLong("end")),j.getString("host"),j.getLong("deviceId"))
 }catch(e:Exception){null}
 fun preview(ctx:Context,name:String):PreviewData? { return try{
  require(valid(name));val dir=File(root(ctx),name)
  if(!File(dir,"preview.json").exists()){
   val cover=File(root(ctx),"$name.cover.jpg")
   require(cover.isFile&&cover.length()>0)
   return PreviewData(listOf(cover),1000)
  }
  val j=JSONObject(File(dir,"preview.json").readText());val n=j.getInt("frames")
  require(n in 1..60);val frames=(0 until n).map{File(dir,String.format(Locale.US,"frame_%03d.jpg",it))}
  require(frames.all{it.isFile&&it.length()>0});PreviewData(frames,j.getLong("delayMs").coerceIn(16,60000),j.optString("mode","unknown"),j.optString("fallback",""),j.optInt("eventCount",-1).takeIf{it>=0})
 }catch(e:Exception){null}
 }
 fun gallery(ctx:Context):List<GalleryEntry>{
  val names=mutableSetOf<String>()
  videos(ctx).listFiles()?.filter{it.isFile&&it.extension in listOf("mp4","h265","h264")&&valid(it.nameWithoutExtension)}?.forEach{names+=it.nameWithoutExtension}
  root(ctx).listFiles()?.filter{it.isDirectory&&valid(it.name)}?.forEach{names+=it.name}
  root(ctx).listFiles()?.filter{it.isFile&&it.name.endsWith(".cover.jpg")&&valid(it.name.removeSuffix(".cover.jpg"))}?.forEach{names+=it.name.removeSuffix(".cover.jpg")}
  return names.map{GalleryEntry(it,video(ctx,it),preview(ctx,it),source(ctx,it))}.filter{it.video!=null||it.preview!=null}.sortedByDescending{it.name}
 }
 fun deleteVideo(ctx:Context,name:String){
  require(valid(name));for(ext in listOf("mp4","h265","h264","pcm")){val f=File(videos(ctx),"$name.$ext");check(!f.exists()||f.delete()){"Impossibile eliminare $ext"}}
 }
 fun deletePreview(ctx:Context,name:String){require(valid(name));val d=File(root(ctx),name);check(!d.exists()||d.deleteRecursively()){"Impossibile eliminare anteprima"};val cover=File(root(ctx),"$name.cover.jpg");check(!cover.exists()||cover.delete()){"Impossibile eliminare copertina"}}
 fun sdSample(ctx:Context,g:Segment,c:CameraConfig,fps:Int,token:CameraDownload.Cancel,replace:Boolean=false,onProgress:(Int)->Unit):String{
  require(c.port==8800&&NativeLiveWire.privateIpv4(c.host)){"Serve una telecamera locale sulla porta 8800"}
  val name=stem(g);val base=root(ctx);check(base.isDirectory||base.mkdirs());val dest=File(base,name)
  check(replace||(preview(ctx,name)==null&&!dest.exists())){"Anteprima già presente: non verrà sovrascritta"}
  val previous=source(ctx,name);check(previous==null||(previous.deviceId==c.deviceId&&previous.segment.id==g.id)){"Registrazione associata a un altro filmato"}
  val tmp=java.nio.file.Files.createTempDirectory(base.toPath(),"sd-test-").toFile()
  var received=0L
  var offsetInProgress=-1L;var stage=0L
  val distinct=mutableSetOf<String>()
  try{
   val login=V380Protocol.login(c);token.run()
   val span=g.end-g.start;require(span>0){"Intervallo registrazione non valido"}
   val offsets=SdPreviewCadence.offsets(span)
   require(offsets.isNotEmpty()){"Il video termina prima del primo campione al secondo 10"}
   for((i,offset) in offsets.withIndex()){
    token.run();onProgress(i+1);offsetInProgress=offset;stage=1
    val began=android.os.SystemClock.elapsedRealtime()
    val result=CameraDownload.sample(c.host,c.port,c.deviceId,login.ticket,g.id,g.type,g.start+offset,tmp,"sample",token)
    received+=result.bytes
    LabReport.add(LabReport.Event.SD_SAMPLE,offset,result.bytes,android.os.SystemClock.elapsedRealtime()-began)
    stage=2
    val clip=File(tmp,"sample.mp4");val decoder=MediaMetadataRetriever()
    try{
     AnnexBMp4.mux(result.file,clip,true,fps,token)
     decoder.setDataSource(clip.absolutePath)
     val image=decoder.getFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?:error("Fotogramma SD non decodificabile")
     try{
      val factor=minOf(1.0,480.0/image.width,480.0/image.height)
      val resized=Bitmap.createScaledBitmap(image,maxOf(1,(image.width*factor).toInt()),maxOf(1,(image.height*factor).toInt()),true)
      try{File(tmp,String.format(Locale.US,"frame_%03d.jpg",i)).outputStream().use{check(resized.compress(Bitmap.CompressFormat.JPEG,80,it))}}
      finally{if(resized!==image)resized.recycle()}
     }finally{image.recycle()}
    }finally{decoder.release();result.file.delete();clip.delete()}
    distinct+=java.security.MessageDigest.getInstance("SHA-256").digest(File(tmp,String.format(Locale.US,"frame_%03d.jpg",i)).readBytes()).joinToString(""){"%02x".format(it.toInt() and 255)}
   }
   stage=3;token.run();File(tmp,"preview.json").writeText(JSONObject().put("frames",offsets.size).put("delayMs",850).put("mode","sd_sample").put("requestedOffsets",offsets.joinToString(",")).put("bytesReceived",received).toString())
   saveSource(ctx,g,c)
   val backup=File(base,"$name.backup")
   if(backup.exists())check(backup.deleteRecursively()){"Backup anteprima non eliminabile"}
   if(dest.exists())check(replace&&dest.renameTo(backup)){"Anteprima precedente non spostabile"}
   if(!tmp.renameTo(dest)){if(backup.exists())backup.renameTo(dest);throw IllegalStateException("Anteprima non salvata")}
   backup.deleteRecursively();File(base,"$name.cover.jpg").delete()
   LabReport.add(LabReport.Event.SD_PREVIEW_END,offsets.size.toLong(),received,distinct.size.toLong())
   return "Anteprima SD: ${offsets.size} immagini · $received byte ricevuti · posizione non verificata"
  }catch(e:Exception){LabReport.add(LabReport.Event.SD_SAMPLE_FAIL,offsetInProgress,stage,if(token.isCancelled)1 else 0);throw e}
  finally{tmp.deleteRecursively()}
 }
 fun generate(ctx:Context,name:String,mp4:File,options:PreviewOptions,token:CameraDownload.Cancel,onProgress:(Int,Int)->Unit){
  require(valid(name));require(mp4.isFile&&mp4.extension=="mp4"){"Serve un MP4 completo"}
  val base=root(ctx);check(base.isDirectory||base.mkdirs()){"Cartella anteprime non disponibile"}
  val dest=File(base,name);val tmp=File(base,"$name.building");val backup=File(base,"$name.backup")
  if(backup.exists()&&!dest.exists())check(backup.renameTo(dest)){"Ripristino anteprima non riuscito"}
  check(!tmp.exists()||tmp.deleteRecursively()){"File temporanei anteprima non eliminabili"};check(tmp.mkdirs()){"Cartella temporanea non disponibile"}
  val retriever=MediaMetadataRetriever()
  try{
   token.run();retriever.setDataSource(mp4.absolutePath)
   val duration=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:throw IllegalStateException("Durata MP4 non disponibile")
   val plan=PreviewPlan.create(duration,options.frames,options.loopSeconds,options.start,options.end)
   val chosenTimes=plan.timesUs
   val width=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?:1920
   val height=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?:1080
   val edge=if(options.fast)320 else 480
   val ratio=minOf(1.0,edge.toDouble()/max(1,max(width,height)))
   val targetW=max(1,(width*ratio).roundToInt());val targetH=max(1,(height*ratio).roundToInt())
   val useSync=options.fast
   val syncTimes=if(useSync)syncTimestamps(mp4,chosenTimes,token) else chosenTimes
   var previousTime=Long.MIN_VALUE
   var previousFrame:File?=null
   chosenTimes.forEachIndexed{i,time ->
    token.run()
    val frameFile=File(tmp,String.format(Locale.US,"frame_%03d.jpg",i))
    // Rapid mode uses nearby sync frames. Avoid decoding the same sync frame repeatedly.
    val requestMode=if(useSync)MediaMetadataRetriever.OPTION_CLOSEST_SYNC else MediaMetadataRetriever.OPTION_CLOSEST
    val syncTime=syncTimes[i]
    if(previousFrame!=null&&syncTime==previousTime){
     previousFrame!!.copyTo(frameFile,overwrite=true)
    }else{
     val original=if(Build.VERSION.SDK_INT>=27){
      try{retriever.getScaledFrameAtTime(syncTime,requestMode,targetW,targetH)?:retriever.getFrameAtTime(syncTime,requestMode)}catch(e:RuntimeException){retriever.getFrameAtTime(syncTime,requestMode)}
     }else retriever.getFrameAtTime(syncTime,requestMode)
     requireNotNull(original){"Fotogramma ${i+1} non decodificabile dal telefono"}
     var scaled:Bitmap?=null
     try{
      val factor=minOf(1.0,edge.toDouble()/max(original.width,original.height))
      scaled=if(factor<1.0)Bitmap.createScaledBitmap(original,max(1,(original.width*factor).roundToInt()),max(1,(original.height*factor).roundToInt()),true) else original
      frameFile.outputStream().use{out ->check(scaled!!.compress(Bitmap.CompressFormat.JPEG,if(options.fast)75 else 80,out)){"Salvataggio fotogramma non riuscito"}}
     }finally{if(scaled!=null&&scaled!==original)scaled!!.recycle();original.recycle()}
    }
    previousTime=syncTime;previousFrame=frameFile
    // Publish a single usable cover immediately only if there is no completed old preview.
    if(i==0&&!File(dest,"preview.json").exists()){
     val cover=File(base,"$name.cover.jpg");val part=File(base,"$name.cover.part")
     try{frameFile.copyTo(part,overwrite=true);check(part.renameTo(cover)){"Copertina non salvabile"}}finally{part.delete()}
    }
    onProgress(i+1,chosenTimes.size)
   }
   File(tmp,"preview.json").writeText(JSONObject().put("frames",chosenTimes.size).put("delayMs",plan.delayMs).put("source",name).put("start",options.start).put("end",minOf(options.end,duration/1000.0)).put("mode","uniform").toString())
   token.run()
   if(backup.exists())check(backup.deleteRecursively()){"Backup anteprima non eliminabile"}
   if(dest.exists())check(dest.renameTo(backup)){"Anteprima precedente non spostabile"}
   if(!tmp.renameTo(dest)){if(backup.exists())backup.renameTo(dest);throw IllegalStateException("Anteprima non salvata")}
   backup.deleteRecursively()
   File(base,"$name.cover.jpg").delete()
  }finally{try{retriever.release()}finally{tmp.deleteRecursively()}}
 }
}
