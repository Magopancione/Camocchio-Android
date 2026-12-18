package it.daniele.v380android

import android.content.*
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import kotlinx.coroutines.delay

internal class FitSurface(ctx:Context):FrameLayout(ctx){
    val video=SurfaceView(ctx)
    private var vw=16; private var vh=9
    init{setBackgroundColor(AndroidColor.BLACK);addView(video,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT,Gravity.CENTER));video.importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
    fun aspect(w:Int,h:Int){if(w>0&&h>0&&(vw!=w||vh!=h)){vw=w;vh=h;fit(width,height)}}
    private fun fit(w:Int,h:Int){
        val size=VideoFit.inside(w,h,vw,vh);val p=video.layoutParams as LayoutParams
        if(p.width!=size[0]||p.height!=size[1]){p.width=size[0];p.height=size[1];video.layoutParams=p}
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){super.onSizeChanged(w,h,oldw,oldh);fit(w,h)}
}

@Composable internal fun LiveView(config:CameraConfig,rtspPort:String,rtspPath:String,rtspAuth:Boolean,defaultHigh:Boolean,onSettings:()->Unit){
    val ctx=LocalContext.current;val owner=LocalLifecycleOwner.current
    var high by remember(defaultHigh){mutableStateOf(defaultHigh)}
    var paused by rememberSaveable{mutableStateOf(false)}
    var retry by remember{mutableIntStateOf(0)}
    var autoRetried by remember(config,high){mutableStateOf(false)}
    var retryPending by remember{mutableStateOf(false)}
    var volume by rememberSaveable{mutableFloatStateOf(1f)};var lastVolume by rememberSaveable{mutableFloatStateOf(1f)}
    var diagnostics by rememberSaveable{mutableStateOf(false)}
    var shown by remember{mutableStateOf(false)};var status by remember{mutableStateOf("Connessione…")};var failure by remember{mutableStateOf(false)}
    var externalNote by remember{mutableStateOf("")}
    var resumed by remember(owner){mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))}
    val frame=remember(ctx){FitSurface(ctx)};var holder by remember{mutableStateOf<SurfaceHolder?>(null)}
    val executor=remember{Executors.newSingleThreadExecutor()}
    var native by remember{mutableStateOf<NativeLivePlayer?>(null)}
    val ready=config.port==8800&&NativeLiveWire.privateIpv4(config.host)&&config.deviceId in 1L..0xffffffffL&&
        config.username.toByteArray().size in 1..31&&config.password.toByteArray().size in 1..31
    val target=remember(config.host,rtspPort,rtspPath){
        val port=rtspPort.toIntOrNull();val path=rtspPath.trim()
        if(!NativeLiveWire.privateIpv4(config.host)||port==null||port !in 1..65535||!path.startsWith('/')||path.any{it in "?@# \r\n"})null
        else Uri.Builder().scheme("rtsp").encodedAuthority("${config.host}:$port").path(path).build()
    }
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
    SideEffect{native?.volume=volume}
    LaunchedEffect(retryPending,resumed,config,high){
        if(retryPending&&resumed){delay(650);retryPending=false;retry++}
    }
    DisposableEffect(holder,resumed,high,config,retry,paused){
        var accepting=true;var running:NativeLivePlayer?=null
        shown=false;failure=false
        status=when{paused->tr("In pausa · premi ▶ per tornare in diretta","Paused · press ▶ to return to live");!resumed->"Diretta sospesa";!ready->"Configura la telecamera nelle Impostazioni.";holder==null->"Attesa superficie video…";else->"Connessione…"}
        val h=holder
        if(!paused&&resumed&&ready&&h!=null&&h.surface.isValid){
            val session=NativeLivePlayer(config,high,h.surface,
                sizeChanged={w,y->frame.post{if(accepting)frame.aspect(w,y)}},
                rendered={frame.post{if(accepting)shown=true}},
                report={state->frame.post{if(accepting){
                    if(state.startsWith("Live interrotto")){
                        if(!shown&&!autoRetried&&!state.contains("V380Exception")){
                            autoRetried=true;retryPending=true;status="Riavvio automatico alla stessa qualità…"
                        }else{shown=false;failure=true;status=state}
                    }else status=state
                }}})
            session.volume=volume;running=session;native=session;executor.execute{session.run()}
        }
        onDispose{accepting=false;running?.close();native=null}
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        ElevatedCard(shape=RoundedCornerShape(24.dp)){
            Box(Modifier.fillMaxWidth().aspectRatio(16f/9f).background(Color.Black)){
                AndroidView(factory={frame},modifier=Modifier.fillMaxSize())
                if(shown&&resumed&&!failure)Surface(Modifier.align(Alignment.TopCenter).padding(10.dp),shape=RoundedCornerShape(18.dp),color=Color(0xff104230)){
                    Text("● LIVE",Modifier.padding(horizontal=12.dp,vertical=5.dp),color=Color(0xffa4ffd0),style=MaterialTheme.typography.labelLarge)
                }
                if(!paused&&!shown&&!failure&&ready&&resumed)CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp),color=Color.White)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                FilledTonalIconButton(onClick={paused=!paused},enabled=ready){
                    Icon(if(paused)CamIcons.Play else CamIcons.Pause,contentDescription=if(paused)tr("Torna in diretta","Back to live") else tr("Pausa","Pause"))
                }
                IconButton(onClick={if(volume>0){lastVolume=volume;volume=0f}else volume=lastVolume}){
                    Icon(if(volume==0f)CamIcons.VolumeOff else CamIcons.VolumeOn,contentDescription=if(volume==0f)tr("Riattiva audio","Unmute") else tr("Disattiva audio","Mute"))
                }
                Slider(value=volume,onValueChange={volume=it},modifier=Modifier.weight(1f))
            }
        }
        Text(status.lineSequence().first(),style=MaterialTheme.typography.bodyMedium,color=if(failure)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        if(!ready)FilledTonalButton(onClick=onSettings,modifier=Modifier.fillMaxWidth()){Text(tr("Configura telecamera","Set up camera"))}
        if(failure&&ready)Button(onClick={autoRetried=false;retryPending=false;retry++},modifier=Modifier.fillMaxWidth()){
            Icon(CamIcons.Refresh,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text(tr("Riprova","Retry"))
        }
        OutlinedCard(shape=RoundedCornerShape(20.dp)){
            Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(tr("Qualità · TCP 8800","Quality · TCP 8800"),style=MaterialTheme.typography.titleSmall)
                ChoicePair(tr("Bassa","Low"),tr("Alta","High"),high){if(high!=it){retryPending=false;high=it}}
                if(target!=null){
                    OutlinedButton(onClick={
                        val intent=Intent(Intent.ACTION_VIEW,target).setPackage("org.videolan.vlc")
                        try{ctx.startActivity(intent);externalNote=""}
                        catch(_:ActivityNotFoundException){externalNote=tr("Installa VLC per Android se vuoi usare il flusso RTSP.","Install VLC for Android to use the RTSP stream.")}
                        catch(_:SecurityException){externalNote=tr("Android non ha consentito l’apertura di VLC.","Android did not allow opening VLC.")}
                    },modifier=Modifier.fillMaxWidth()){Text(tr("Apri RTSP in VLC","Open RTSP in VLC"))}
                    if(externalNote.isNotEmpty())Text(externalNote,style=MaterialTheme.typography.bodySmall)
                    if(rtspAuth)Text(tr("Se richiesto, inserisci le credenziali in VLC.","If asked, enter the credentials in VLC."),style=MaterialTheme.typography.bodySmall)
                }
            }
        }
        TextButton(onClick={diagnostics=!diagnostics}){Text(if(diagnostics)tr("Nascondi diagnostica","Hide diagnostics") else tr("Mostra diagnostica","Show diagnostics"))}
        if(diagnostics){
            val text="TCP 8800 · ${if(high) "Alta" else "Bassa"}\nTentativo automatico: ${if(autoRetried) "sì" else "no"}\n$status"
            Text(text,style=MaterialTheme.typography.bodySmall)
            TextButton(onClick={val cm=ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager;cm.setPrimaryClip(ClipData.newPlainText("Camocchio Live",text))}){Text(tr("Copia diagnostica","Copy diagnostics"))}
        }
    }
}
