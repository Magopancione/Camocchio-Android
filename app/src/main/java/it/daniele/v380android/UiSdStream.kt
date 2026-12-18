package it.daniele.v380android

import android.view.SurfaceHolder
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executors

private fun clock(sec:Long)="%d:%02d".format(sec/60,sec%60)

/** 0.15: in-app microSD playback with audio. Pause, −5 s and jumps open a new session at the chosen second. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun SdStreamScreen(config:CameraConfig,segment:Segment,fps:Int,title:String,onClose:()->Unit,onDownload:()->Unit){
    val ctx=LocalContext.current;val owner=LocalLifecycleOwner.current
    val duration=(segment.end-segment.start).coerceAtLeast(1L)
    var posMs by remember{mutableLongStateOf(0L)}
    var offset by remember{mutableLongStateOf(0L)}
    var gen by remember{mutableIntStateOf(0)}
    var playing by remember{mutableStateOf(true)}
    var ended by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("")}
    var volume by remember{mutableFloatStateOf(1f)}
    var lastVolume by remember{mutableFloatStateOf(1f)}
    var dragging by remember{mutableStateOf<Float?>(null)}
    var resumed by remember(owner){mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))}
    val frame=remember(ctx){FitSurface(ctx)}
    var holder by remember{mutableStateOf<SurfaceHolder?>(null)}
    val executor=remember{Executors.newSingleThreadExecutor()}
    var player by remember{mutableStateOf<SdStreamPlayer?>(null)}
    val seekFlag=remember{booleanArrayOf(false)}
    BackHandler{onClose()}
    DisposableEffect(owner,frame){
        val observer=LifecycleEventObserver{_,_->resumed=owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)}
        fun publish(h:SurfaceHolder){if(h.surface.isValid)holder=h}
        val cb=object:SurfaceHolder.Callback{
            override fun surfaceCreated(h:SurfaceHolder){publish(h)}
            override fun surfaceDestroyed(h:SurfaceHolder){holder=null}
            override fun surfaceChanged(h:SurfaceHolder,f:Int,w:Int,y:Int){publish(h)}
        }
        owner.lifecycle.addObserver(observer);frame.video.holder.addCallback(cb);publish(frame.video.holder)
        onDispose{owner.lifecycle.removeObserver(observer);frame.video.holder.removeCallback(cb);executor.shutdown()}
    }
    SideEffect{player?.volume=volume}
    DisposableEffect(holder,resumed,playing,gen){
        var accepting=true
        var running:SdStreamPlayer?=null
        val h=holder
        if(h!=null&&h.surface.isValid&&resumed&&playing){
            ended=false
            val p=SdStreamPlayer(config,segment,offset,fps,h.surface,
                {w,y->frame.post{if(accepting)frame.aspect(w,y)}},
                {ms->frame.post{if(accepting)posMs=ms}},
                {msg,end->frame.post{if(accepting){status=msg;if(end){ended=true;playing=false}}}})
            p.volume=volume;running=p;player=p;executor.execute{p.run()}
        }
        onDispose{
            accepting=false
            running?.let{it.close();if(!seekFlag[0])offset=(posMs/1000).coerceIn(0L,duration-1)}
            seekFlag[0]=false
            player=null
        }
    }
    fun seek(sec:Long){
        val target=sec.coerceIn(0L,duration-1)
        seekFlag[0]=true;posMs=target*1000;offset=target;ended=false;playing=true;gen++
    }
    Scaffold(topBar={
        TopAppBar(title={Column{Text(title,style=MaterialTheme.typography.titleMedium);Text(tr("Dalla microSD","From microSD"),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}},
            navigationIcon={IconButton(onClick=onClose){Icon(CamIcons.ArrowBack,tr("Chiudi","Close"))}},
            actions={IconButton(onClick=onDownload){Icon(CamIcons.Download,tr("Scarica video","Download video"))}})
    }){pad->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Box(Modifier.fillMaxWidth().aspectRatio(16f/9f).clip(RoundedCornerShape(24.dp)).background(Color.Black)){
                AndroidView(factory={frame},modifier=Modifier.fillMaxSize())
                if(playing&&posMs<=offset*1000&&!ended)CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp),color=Color.White)
            }
            val shownSec=dragging?.toLong()?:(posMs/1000)
            Slider(value=(dragging?:(posMs/1000f)).coerceIn(0f,duration.toFloat()),valueRange=0f..duration.toFloat(),
                onValueChange={dragging=it},onValueChangeFinished={dragging?.let{seek(it.toLong())};dragging=null})
            Row{Text(clock(shownSec),style=MaterialTheme.typography.labelLarge);Spacer(Modifier.weight(1f));Text(clock(duration),style=MaterialTheme.typography.labelLarge)}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
                OutlinedButton(onClick={seek(posMs/1000-5)}){Icon(CamIcons.Back,null,Modifier.size(18.dp));Spacer(Modifier.width(4.dp));Text("5 s")}
                LargeFloatingActionButton(onClick={
                    if(playing)playing=false
                    else{if(ended)seek(0) else{playing=true;gen++}}
                },shape=RoundedCornerShape(28.dp)){Icon(if(playing)CamIcons.Pause else CamIcons.Play,if(playing)tr("Pausa","Pause") else tr("Riproduci","Play"),Modifier.size(36.dp))}
                OutlinedButton(onClick={seek(posMs/1000+10)}){Text("10 s");Spacer(Modifier.width(4.dp));Icon(CamIcons.Forward,null,Modifier.size(18.dp))}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                listOf(30L,60L).forEach{s->AssistChip(onClick={seek(posMs/1000+s)},label={Text("+$s s")})}
                AssistChip(onClick={seek(0)},label={Text(tr("Dall’inizio","From start"))})
            }
            Row(verticalAlignment=Alignment.CenterVertically){
                IconButton(onClick={if(volume>0){lastVolume=volume;volume=0f}else volume=lastVolume}){Icon(if(volume==0f)CamIcons.VolumeOff else CamIcons.VolumeOn,tr("Audio","Audio"))}
                Slider(value=volume,onValueChange={volume=it},modifier=Modifier.weight(1f))
            }
            Text(status,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(tr("Pausa e salti riaprono la riproduzione dal secondo scelto; la posizione può essere arrotondata al fotogramma chiave più vicino. Niente viene salvato sul telefono.",
                "Pause and jumps reopen playback at the chosen second; the position may be rounded to the nearest keyframe. Nothing is saved on the phone."),
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
