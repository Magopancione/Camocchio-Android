package it.daniele.v380android

import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.SystemClock
import android.util.LruCache
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/** 0.15: Material 3 shell. Protocol, Live, downloads and previews are the collaudated 0.13/0.14 code paths. */
class MainActivity:ComponentActivity(){
 override fun onCreate(b:Bundle?){
  super.onCreate(b)
  enableEdgeToEdge()
  setContent{CamocchioApp(this)}
 }
}
class VM:ViewModel(){
 var segments by mutableStateOf<List<Segment>>(emptyList())
 var loadedDay by mutableStateOf<String?>(null)
 private var loadedConfig:CameraConfig?=null
 var status by mutableStateOf("Pronto")
 var connected by mutableStateOf(false)
 var loading by mutableStateOf(false)
 var downloading by mutableStateOf(false)
 var revision by mutableStateOf(0)
 var queueStatus by mutableStateOf("")
 var queueReport by mutableStateOf<List<String>>(emptyList())
 private var stopQueue=false
 private var cancelToken:CameraDownload.Cancel?=null
 private data class Work(val label:String,val run:suspend(CameraDownload.Cancel)->String)
 fun load(c:CameraConfig,day:String){
  if(loading||downloading)return
  loading=true;loadedDay=null;loadedConfig=null
  viewModelScope.launch{
   try{status="Connessione…";val r=withContext(Dispatchers.IO){val l=V380Protocol.login(c);l to V380Protocol.listRecordings(c,l.ticket,day)};connected=true;segments=r.second;loadedDay=day;loadedConfig=c;LabReport.add(LabReport.Event.SD_LIST,r.second.size.toLong(),r.first.version.toLong(),0);status="${segments.size} registrazioni · dispositivo v${r.first.version}"}
   catch(e:CancellationException){throw e}
   catch(e:Exception){connected=false;segments=emptyList();LabReport.add(LabReport.Event.SD_LIST,0,0,1);status="Errore: ${e.message}"}
   finally{loading=false}
  }
 }
 private fun mp4(raw:File,fps:Int,token:CameraDownload.Cancel):File{
  val target=File(raw.parentFile,"${raw.nameWithoutExtension}.mp4")
  if(target.exists())throw IllegalStateException("MP4 gia presente")
  val temp=File(raw.parentFile,"${raw.nameWithoutExtension}.mp4.part")
  if(temp.exists()&&!temp.delete())throw IllegalStateException("File temporaneo non disponibile")
  val pcm=File(raw.parentFile,"${raw.nameWithoutExtension}.pcm")
  val av=File(raw.parentFile,"${raw.nameWithoutExtension}.av.part")
  if(av.exists()&&!av.delete())error("File temporaneo audio non disponibile")
  try{
   AnnexBMp4.mux(raw,temp,raw.extension=="h265",fps,token)
   val ready=if(pcm.isFile&&pcm.length()>0){SdAudioMux.merge(temp,pcm,av,token);av}else temp
   token.run();check(ready.renameTo(target)){"Impossibile completare MP4"}
   raw.delete();pcm.delete();inspectLocalMp4(target);return target
  }finally{temp.delete();av.delete()}

 }
 private fun operation(task:suspend(CameraDownload.Cancel)->String){runWorks(listOf(Work("Operazione",task)))}
 private fun runWorks(works:List<Work>){
  if(loading||downloading||works.isEmpty())return
  downloading=true;stopQueue=false;queueReport=emptyList()
  viewModelScope.launch{
   var completed=0;var failed=0
   try{
    for((i,work) in works.withIndex()){
     if(stopQueue)break
     val token=CameraDownload.Cancel();cancelToken=token
     queueStatus=if(works.size>1)"Coda ${i+1}/${works.size} · ${work.label}" else ""
     try{
      status="Operazione in corso…"
      status=withContext(Dispatchers.IO){work.run(token)}
      completed++;queueReport=queueReport+"OK · ${work.label}"
     }catch(e:CancellationException){token.cancel();throw e}
     catch(e:Exception){
      if(token.isCancelled){stopQueue=true;status="Operazione annullata; file completi conservati"}
      else{failed++;status="Errore: ${e.message}. File completi conservati.";queueReport=queueReport+"ERRORE · ${work.label} · ${e.javaClass.simpleName}"}
     }finally{cancelToken=null;revision++}
    }
    if(works.size>1)status=if(stopQueue)"Coda interrotta · $completed completati, $failed errori" else "Coda terminata · $completed completati, $failed errori"
   }finally{downloading=false;cancelToken=null;queueStatus="";revision++}
  }
 }
 private suspend fun makePreview(ctx:Context,name:String,file:File,o:PreviewOptions,token:CameraDownload.Cancel){
  withContext(Dispatchers.Main){status="Estrazione fotogrammi…"}
  PreviewStore.generate(ctx,name,file,o,token){i,n ->viewModelScope.launch{status="Anteprima: $i/$n fotogrammi";if(i==1)revision++}}
 }
 private fun resolve(c:CameraConfig,ticket:Long,g:Segment):Segment{
  val f=SimpleDateFormat("yyyy-MM-dd",Locale.US)
  for(offset in listOf(0,1,-1)){
   val cal=Calendar.getInstance().apply{timeInMillis=g.start*1000;add(Calendar.DAY_OF_MONTH,offset)}
   val matches=V380Protocol.listRecordings(c,ticket,f.format(cal.time)).filter{it.start==g.start&&it.end==g.end}
   if(matches.size>1)throw IllegalStateException("Registrazione SD ambigua")
   if(matches.size==1)return matches.first()
  }
  throw IllegalStateException("Registrazione non piu presente sulla microSD")
 }
 fun transfer(ctx:Context,c:CameraConfig,g:Segment,fps:Int,o:PreviewOptions,previewOnly:Boolean=false,autoPreview:Boolean=true){
  operation{token ->transferNow(ctx,c,g,fps,o,previewOnly,autoPreview,token)}
 }
 fun sampleSd(ctx:Context,c:CameraConfig,g:Segment,fps:Int,replace:Boolean=false){
  operation{token->withContext(Dispatchers.IO){PreviewStore.sdSample(ctx,g,c,fps,token,replace){n->viewModelScope.launch{status="Anteprima microSD: richiesta fotogramma $n"}}}}
 }
 private suspend fun transferNow(ctx:Context,c:CameraConfig,g:Segment,fps:Int,o:PreviewOptions,previewOnly:Boolean,autoPreview:Boolean,token:CameraDownload.Cancel):String{
   val name=PreviewStore.stem(g)
   val record=PreviewStore.source(ctx,name)
   require(record==null||record.deviceId==c.deviceId){"Il file appartiene a un altro Device ID"}
   val existing=PreviewStore.video(ctx,name)
   val wasLocal=existing!=null
   val file=if(existing!=null){if(existing.extension=="mp4")existing else mp4(existing,fps,token)}else{
    val login=V380Protocol.login(c);token.run()
    val fresh=resolve(c,login.ticket,g);token.run()
    PreviewStore.saveSource(ctx,fresh,c)
    var last=0L
    val raw=CameraDownload.download(c.host,c.port,c.deviceId,login.ticket,fresh.id,fresh.type,fresh.start,fresh.end,PreviewStore.videos(ctx),name,token){bytes ->
     val now=System.nanoTime();if(now-last>250000000){last=now;viewModelScope.launch{status="Scaricati %.1f MB".format(Locale.ITALY,bytes/1048576.0)}}
    }
    withContext(Dispatchers.Main){status="Salvataggio MP4 (video copiato, senza ricodifica)…"}
    mp4(raw.file,fps,token)
   }
   if(record==null)PreviewStore.saveSource(ctx,g,c)
   if(previewOnly||autoPreview){
    makePreview(ctx,name,file,o,token)
    // Never delete a video that existed before a preview-only request.
    if(previewOnly&&!wasLocal){token.run();check(file.delete()){"Anteprima pronta, ma video temporaneo non eliminabile"}}
   }
   return if(previewOnly)"Anteprima pronta"+(if(wasLocal)" · video locale conservato" else " · solo anteprima conservata") else "MP4 pronto"+(if(autoPreview)" con anteprima" else "")
 }
 fun createPreview(ctx:Context,name:String,fps:Int,o:PreviewOptions,c:CameraConfig?=null,g:Segment?=null){
  operation{token ->createPreviewNow(ctx,name,fps,o,c,g,token)}
 }
 private suspend fun createPreviewNow(ctx:Context,name:String,fps:Int,o:PreviewOptions,c:CameraConfig?,g:Segment?,token:CameraDownload.Cancel):String{
  if(PreviewStore.source(ctx,name)==null&&c!=null&&g!=null)PreviewStore.saveSource(ctx,g,c)
  val raw=PreviewStore.video(ctx,name)?:throw IllegalStateException("Video assente: usa Scarica o Crea solo anteprima dalla microSD")
  val file=if(raw.extension=="mp4")raw else mp4(raw,fps,token)
  makePreview(ctx,name,file,o,token);return "Anteprima pronta · video conservato"
 }
 fun batch(ctx:Context,c:CameraConfig,names:List<String>,fps:Int,o:PreviewOptions,previewsOnly:Boolean,autoPreview:Boolean){
  if(loading||downloading)return
  val unique=BatchPlan.unique(names.toTypedArray(),20).toList()
  val snapshot=segments.toList()
  val works=unique.map{name ->Work(name.removePrefix("V380_")) {token ->
   val source=PreviewStore.source(ctx,name)
   require(source==null||source.deviceId==c.deviceId){"Il file appartiene a un altro Device ID"}
   val segment=source?.segment?:snapshot.firstOrNull{PreviewStore.stem(it)==name}
   val existing=PreviewStore.video(ctx,name)
   if(previewsOnly&&existing!=null)createPreviewNow(ctx,name,fps,o,c,segment,token)
   else if(!previewsOnly&&existing!=null&&(!autoPreview||PreviewStore.preview(ctx,name)?.frames?.size?.let{it>1}==true)){
    if(existing.extension!="mp4")mp4(existing,fps,token)
    "Gia presente · nessun download duplicato"
   }else if(!previewsOnly&&existing!=null){createPreviewNow(ctx,name,fps,o,c,segment,token)}
   else{
    requireNotNull(segment){"Metadati SD assenti: apri il giorno corrispondente nella microSD"}
    transferNow(ctx,c,segment,fps,o,previewsOnly,autoPreview,token)
   }
  }}
  runWorks(works)
 }
 private fun inspectLocalMp4(file:File){
  val reader=android.media.MediaExtractor()
  try{
   reader.setDataSource(file.absolutePath)
   var video=-1L;var audio=-1L;var hz=0L
   for(i in 0 until reader.trackCount){
    val fmt=reader.getTrackFormat(i)
    val mime=fmt.getString(android.media.MediaFormat.KEY_MIME).orEmpty()
    val duration=if(fmt.containsKey(android.media.MediaFormat.KEY_DURATION))fmt.getLong(android.media.MediaFormat.KEY_DURATION)/1000 else -1L
    if(mime.startsWith("video/"))video=duration
    if(mime.startsWith("audio/")){audio=duration;if(fmt.containsKey(android.media.MediaFormat.KEY_SAMPLE_RATE))hz=fmt.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE).toLong()}
   }
   LabReport.add(LabReport.Event.MP4_TRACKS,video,audio,hz)
  }catch(e:Exception){LabReport.add(LabReport.Event.MP4_TRACKS,-1,-1,-1)}finally{runCatching{reader.release()}}
 }
 fun sampleDay(ctx:Context,c:CameraConfig,day:String,fps:Int){
  if(loading||downloading||loadedDay!=day||loadedConfig!=c)return
  val eligible=segments.distinctBy{PreviewStore.stem(it)}.filter{g->
   val name=PreviewStore.stem(g)
   PreviewStore.preview(ctx,name)==null&&SdPreviewCadence.eligible(g.end-g.start)
  }
  if(eligible.isEmpty()){status="Nessuna registrazione idonea senza anteprima";return}
  runWorks(eligible.mapIndexed{i,g->Work("Anteprima ${i+1}/${eligible.size}"){token->
   try{val result=PreviewStore.sdSample(ctx,g,c,fps,token){n->viewModelScope.launch{status="Anteprima ${i+1}/${eligible.size}: campione $n"}}
    LabReport.add(LabReport.Event.DAY_ITEM,(i+1).toLong(),1,0);result
   }catch(e:Exception){LabReport.add(LabReport.Event.DAY_ITEM,(i+1).toLong(),if(token.isCancelled)2 else 0,0);throw e}
  }})
 }
 fun downloadDay(ctx:Context,c:CameraConfig,fps:Int,o:PreviewOptions,autoPreview:Boolean){
  val snapshot=segments.distinctBy{PreviewStore.stem(it)}.toList()
  runWorks(snapshot.map{g->Work(PreviewStore.stem(g).removePrefix("V380_")){token->
   val name=PreviewStore.stem(g)
   if(PreviewStore.video(ctx,name)?.extension=="mp4")"MP4 già presente" else transferNow(ctx,c,g,fps,o,false,autoPreview,token)
  }})
 }
 fun missingPreviews(ctx:Context,fps:Int,o:PreviewOptions){
  if(loading||downloading)return
  val missing=PreviewStore.gallery(ctx).filter{it.video?.extension=="mp4"&&it.preview==null}
  if(missing.isEmpty()){status="Nessuna anteprima mancante";return}
  runWorks(missing.map{entry->Work(entry.name.removePrefix("V380_")){token->createPreviewNow(ctx,entry.name,fps,o,null,null,token)}})
 }
 fun convert(raw:File,fps:Int){operation{token ->mp4(raw,fps,token);"MP4 pronto"}}
 fun delete(ctx:Context,name:String,preview:Boolean){operation{token ->
  token.run();if(preview)PreviewStore.deletePreview(ctx,name) else PreviewStore.deleteVideo(ctx,name)
  if(preview)"Anteprima eliminata · video invariato" else "Video eliminato · anteprima invariata"
 }}
 fun cancel(){stopQueue=true;cancelToken?.cancel();status="Annullamento e svuotamento coda…"}
 override fun onCleared(){cancelToken?.cancel();super.onCleared()}
}
internal fun openFile(ctx:Context,file:File,share:Boolean):String?=try{
 val uri=FileProvider.getUriForFile(ctx,"${ctx.packageName}.files",file)
 val mime=if(file.extension=="mp4")"video/mp4" else "application/octet-stream"
 val i=if(share)Intent(Intent.ACTION_SEND).apply{type=mime;putExtra(Intent.EXTRA_STREAM,uri)} else Intent(Intent.ACTION_VIEW).apply{setDataAndType(uri,mime)}
 i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);i.clipData=ClipData.newRawUri(file.name,uri)
 if(share)ctx.startActivity(Intent.createChooser(i,"Esporta video"))
 else try{ctx.startActivity(Intent(i).setPackage("org.videolan.vlc"))}catch(e:ActivityNotFoundException){ctx.startActivity(Intent.createChooser(i,"Apri video"))}
 null
}catch(e:Exception){"Apertura/esportazione non riuscita: ${e.message}"}


/** Bounded shared decoded-image cache. Evicted bitmaps are not recycled while Compose may hold them. */
internal object PreviewCache {
 private val cache=object:LruCache<String,Bitmap>(16*1024*1024){override fun sizeOf(key:String,value:Bitmap)=value.allocationByteCount}
 fun load(path:String,revision:Int):Bitmap?{
  val file=File(path);val key="$path:${file.lastModified()}:${file.length()}:$revision"
  cache.get(key)?.let{return it}
  val image=BitmapFactory.decodeFile(path)?:return null
  cache.put(key,image);return image
 }
}
/** Gallery animation is enabled only for actually visible cards and pauses behind a panel. */
@Composable internal fun PreviewImage(data:PreviewData?,animate:Boolean,revision:Int,modifier:Modifier=Modifier){
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 var index by remember(data,revision){mutableStateOf(0)}
 LaunchedEffect(data,animate,revision,lifecycle){
  if(data!=null&&animate&&data.frames.size>1)lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
   var next=SystemClock.elapsedRealtime()
   while(isActive){next+=data.delayMs;delay((next-SystemClock.elapsedRealtime()).coerceAtLeast(1));index=(index+1)%data.frames.size}
  }
 }
 val path=data?.frames?.getOrNull(index)?.absolutePath
 val bitmap by produceState<Bitmap?>(null,path,revision){value=if(path==null)null else withContext(Dispatchers.IO){PreviewCache.load(path,revision)}}
 Box(modifier.background(Color.Black.copy(alpha=.35f)),contentAlignment=Alignment.Center){
  val image=bitmap
  if(image!=null)Image(image.asImageBitmap(),contentDescription="Anteprima registrazione",contentScale=ContentScale.Fit,modifier=Modifier.fillMaxSize())
  else Text(if(data==null)"Anteprima assente" else "Caricamento…",color=Color.White.copy(alpha=.7f),style=MaterialTheme.typography.bodySmall)
 }
}
