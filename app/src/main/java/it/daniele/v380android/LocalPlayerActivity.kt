package it.daniele.v380android

import android.media.MediaPlayer
import android.os.Bundle
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File

/** 0.15: saved MP4 player rebuilt with Material 3. Same controls as 0.13/0.14: 1×/2×, −5 s and jumps. */
class LocalPlayerActivity:ComponentActivity(){
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        enableEdgeToEdge()
        val name=intent.getStringExtra("stem")?:run{finish();return}
        if(!PreviewStore.valid(name)){finish();return}
        val file=PreviewStore.video(this,name)?.takeIf{it.extension=="mp4"}?:run{finish();return}
        val ap=getSharedPreferences("camocchio_appearance",MODE_PRIVATE)
        val theme=Appearance.from(ap.getString("theme","BLUE"))
        val dynamic=ap.getBoolean("dynamic",false)
        Lang.en=ap.getString("lang","it")=="en"
        setContent{CamocchioTheme(theme,dynamic){LocalPlayer(name,file){finish()}}}
    }
}

private fun mmss(ms:Int):String{val s=(ms/1000).coerceAtLeast(0);return "%d:%02d".format(s/60,s%60)}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun LocalPlayer(name:String,file:File,onClose:()->Unit){
    val ctx=LocalContext.current;val owner=LocalLifecycleOwner.current
    val view=remember{VideoView(ctx)}
    var player by remember{mutableStateOf<MediaPlayer?>(null)}
    var playing by remember{mutableStateOf(false)}
    var rate by remember{mutableFloatStateOf(1f)}
    var pos by remember{mutableIntStateOf(0)}
    var dur by remember{mutableIntStateOf(0)}
    var dragging by remember{mutableStateOf<Float?>(null)}
    var message by remember{mutableStateOf("")}
    DisposableEffect(view){
        view.setOnPreparedListener{p->player=p;dur=view.duration;view.start();playing=true}
        view.setOnErrorListener{_,_,_->player=null;playing=false;message=tr("MP4 non riproducibile nel player interno. Prova «Apri con un altro player».","MP4 not playable here. Try “Open with another player”.");true}
        view.setOnCompletionListener{playing=false}
        view.setVideoPath(file.absolutePath)
        onDispose{view.stopPlayback()}
    }
    DisposableEffect(owner){
        val o=LifecycleEventObserver{_,_->if(!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)&&view.isPlaying){view.pause();playing=false}}
        owner.lifecycle.addObserver(o);onDispose{owner.lifecycle.removeObserver(o)}
    }
    LaunchedEffect(player){while(isActive){if(player!=null){pos=view.currentPosition;if(dur<=0)dur=view.duration};delay(250)}}
    fun seekBy(deltaMs:Int){
        if(player==null||dur<=0)return
        val from=view.currentPosition
        val target=LabReport.seekMs(from,deltaMs,dur)
        LabReport.add(LabReport.Event.LOCAL_SEEK,from.toLong(),target.toLong(),dur.toLong())
        view.seekTo(target);pos=target
    }
    Scaffold(topBar={TopAppBar(title={Text(name.removePrefix("V380_"),style=MaterialTheme.typography.titleMedium)},
        navigationIcon={IconButton(onClick=onClose){Icon(CamIcons.ArrowBack,tr("Chiudi","Close"))}})}){pad->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Box(Modifier.fillMaxWidth().aspectRatio(16f/9f).clip(RoundedCornerShape(24.dp)).background(Color.Black),contentAlignment=Alignment.Center){
                AndroidView(factory={view},modifier=Modifier.fillMaxSize())
            }
            val max=dur.coerceAtLeast(1).toFloat()
            Slider(value=(dragging?:pos.toFloat()).coerceIn(0f,max),valueRange=0f..max,enabled=player!=null,
                onValueChange={dragging=it},onValueChangeFinished={dragging?.let{seekBy(it.toInt()-view.currentPosition)};dragging=null})
            Row{Text(mmss(dragging?.toInt()?:pos),style=MaterialTheme.typography.labelLarge);Spacer(Modifier.weight(1f));Text(mmss(dur),style=MaterialTheme.typography.labelLarge)}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
                OutlinedButton(onClick={seekBy(-5000)},enabled=player!=null){Icon(CamIcons.Back,null,Modifier.size(18.dp));Spacer(Modifier.width(4.dp));Text("5 s")}
                LargeFloatingActionButton(onClick={
                    if(player==null)return@LargeFloatingActionButton
                    if(view.isPlaying){view.pause();playing=false}else{view.start();playing=true}
                },shape=RoundedCornerShape(28.dp)){Icon(if(playing)CamIcons.Pause else CamIcons.Play,if(playing)tr("Pausa","Pause") else tr("Riproduci","Play"),Modifier.size(36.dp))}
                OutlinedButton(onClick={seekBy(5000)},enabled=player!=null){Text("5 s");Spacer(Modifier.width(4.dp));Icon(CamIcons.Forward,null,Modifier.size(18.dp))}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                listOf(10,30).forEach{s->AssistChip(onClick={seekBy(s*1000)},label={Text("+$s s")},enabled=player!=null)}
            }
            Text(tr("Velocità","Speed"),style=MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()){
                listOf(1f,2f).forEachIndexed{i,r->
                    SegmentedButton(selected=rate==r,onClick={
                        val p=player
                        if(p!=null)try{p.playbackParams=p.playbackParams.setSpeed(r);rate=r;playing=true}catch(e:Exception){message=tr("Velocità non supportata dal telefono","Speed not supported by this phone")}
                    },shape=SegmentedButtonDefaults.itemShape(i,2),enabled=player!=null){Text("${r.toInt()}×")}
                }
            }
            if(message.isNotEmpty())Text(message,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        }
    }
}
