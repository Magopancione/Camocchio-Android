package it.daniele.v380android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private fun hours(min:Int):String{
    val sign=if(min<0)"−" else if(min>0)"+" else ""
    val h=kotlin.math.abs(min)/60;val m=kotlin.math.abs(min)%60
    return sign+(if(m==0)"$h h" else "$h h $m′")
}

@Composable private fun Section(title:String){
    Text(title,style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(top=12.dp,bottom=4.dp))
}

@Composable private fun SwitchRow(title:String,detail:String?,checked:Boolean,onChange:(Boolean)->Unit){
    ListItem(headlineContent={Text(title)},supportingContent=if(detail!=null){{Text(detail)}}else null,
        trailingContent={Switch(checked=checked,onCheckedChange=onChange)},
        colors=ListItemDefaults.colors(containerColor=Color.Transparent),
        modifier=Modifier.clickable{onChange(!checked)})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun Segments(options:List<String>,selected:Int,onSelect:(Int)->Unit){
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()){
        options.forEachIndexed{i,label->
            SegmentedButton(selected=selected==i,onClick={onSelect(i)},shape=SegmentedButtonDefaults.itemShape(i,options.size)){Text(label)}
        }
    }
}

@Composable internal fun SettingsScreen(vm:VM,store:Store,activity:MainActivity){
    var page by rememberSaveable{mutableStateOf(if(store.configured())"home" else "camera")}
    var error by remember{mutableStateOf("")}
    val busy=vm.loading||vm.downloading
    BackHandler(enabled=page!="home"){page="home";error=""}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(page!="home")TextButton(onClick={page="home";error=""}){Icon(CamIcons.ArrowBack,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text(tr("Tutte le impostazioni","All settings"))}
        when(page){
            "home"->{
                val items=listOf(
                    Triple("camera",tr("Telecamera","Camera"),if(store.configured())store.camera.host else tr("Da configurare","Not configured")),
                    Triple("playback",tr("Live e orario","Live and clock"),"TCP 8800 · "+(if(store.liveHigh)tr("Alta","High") else tr("Bassa","Low"))+" · "+tr("orario ","clock ")+hours(store.timeOffsetMin)),
                    Triple("preview",tr("Anteprime","Previews"),(if(store.fast)tr("Rapido","Fast") else tr("Dettagliato","Detailed"))+" · "+(if(store.sdDirect)tr("da microSD senza video","from microSD without video") else tr("solo da video scaricati","from downloaded videos only"))),
                    Triple("appearance",tr("Aspetto e lingua","Appearance and language"),store.theme.title+" · "+(if(Lang.en)"English" else "Italiano")),
                    Triple("storage",tr("Archiviazione","Storage"),tr("Video e anteprime sul telefono","Videos and previews on the phone")),
                    Triple("lab",tr("Diagnostica","Diagnostics"),tr("Rapporto tecnico senza dati personali","Technical report without personal data")))
                items.forEach{(id,title,summary)->
                    ElevatedCard(onClick={page=id;error=""},shape=RoundedCornerShape(20.dp),modifier=Modifier.fillMaxWidth()){
                        ListItem(headlineContent={Text(title,fontWeight=FontWeight.SemiBold)},supportingContent={Text(summary)},
                            trailingContent={Icon(CamIcons.Right,null)},colors=ListItemDefaults.colors(containerColor=Color.Transparent))
                    }
                }
                Text("Camocchio Android 0.16 Test",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=8.dp))
            }
            "camera"->{
                var host by remember{mutableStateOf(store.camera.host)}
                var did by remember{mutableStateOf(store.camera.deviceId.takeIf{it>0}?.toString()?:"")}
                var pass by remember{mutableStateOf(store.camera.password)}
                Section(tr("Telecamera","Camera"))
                OutlinedTextField(host,{host=it},label={Text(tr("Indirizzo IP locale","Local IP address"))},singleLine=true,modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri))
                OutlinedTextField(did,{did=it.filter(Char::isDigit)},label={Text(tr("Device ID (usato anche come username)","Device ID (also used as username)"))},singleLine=true,modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                OutlinedTextField(pass,{pass=it},label={Text(tr("Password dispositivo","Device password"))},visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth())
                Text(tr("Porta TCP 8800 · le credenziali restano cifrate sul telefono.","TCP port 8800 · credentials stay encrypted on the phone."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                if(error.isNotEmpty())Text(error,color=MaterialTheme.colorScheme.error)
                Button(onClick={
                    val id=did.toLongOrNull()?:0
                    if(!NativeLiveWire.privateIpv4(host.trim())||id !in 1L..0xffffffffL||pass.isBlank()||pass.toByteArray().size>31)
                        error=tr("Verifica IPv4 privata, Device ID e password.","Check private IPv4, Device ID and password.")
                    else{store.saveCamera(CameraConfig(host.trim(),8800,id,id.toString(),pass));error="";page="home"}
                },enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(tr("Salva","Save"))}
            }
            "playback"->{
                var fps by remember{mutableStateOf(store.fps.toString())}
                var offset by remember{mutableIntStateOf(store.timeOffsetMin)}
                var high by remember{mutableStateOf(store.liveHigh)}
                var port by remember{mutableStateOf(store.rtspPort)}
                var path by remember{mutableStateOf(store.rtspPath)}
                var auth by remember{mutableStateOf(store.rtspAuth)}
                Section(tr("Correzione orario telecamera","Camera clock correction"))
                OutlinedCard(shape=RoundedCornerShape(20.dp)){
                    Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                        FilledTonalIconButton(onClick={offset=(offset-30).coerceAtLeast(-1440)}){Text("−",style=MaterialTheme.typography.titleLarge)}
                        Text(hours(offset),style=MaterialTheme.typography.headlineSmall,modifier=Modifier.weight(1f),textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                        FilledTonalIconButton(onClick={offset=(offset+30).coerceAtMost(1440)}){Text("+",style=MaterialTheme.typography.titleLarge)}
                    }
                    TextButton(onClick={offset=0},modifier=Modifier.padding(start=8.dp)){Text(tr("Azzera","Reset"))}
                }
                Text(tr("Valore negativo se la telecamera è avanti (es. −2 h). Cambia solo la visualizzazione: i video già scaricati restano riconosciuti.",
                    "Negative if the camera clock is ahead (e.g. −2 h). Display only: downloaded videos stay recognised."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Section("Live")
                Text(tr("Qualità predefinita TCP 8800","Default TCP 8800 quality"))
                Segments(listOf(tr("Bassa","Low"),tr("Alta","High")),if(high)1 else 0){high=it==1}
                OutlinedTextField(fps,{fps=it.filter(Char::isDigit)},label={Text(tr("FPS video microSD (1–60, verificato 20)","microSD video FPS (1–60, verified 20)"))},singleLine=true,modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                Section(tr("RTSP in VLC (facoltativo)","RTSP in VLC (optional)"))
                OutlinedTextField(port,{port=it.filter(Char::isDigit)},label={Text(tr("Porta RTSP","RTSP port"))},singleLine=true,modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                OutlinedTextField(path,{path=it},label={Text(tr("Percorso RTSP","RTSP path"))},singleLine=true,modifier=Modifier.fillMaxWidth())
                SwitchRow(tr("Il profilo RTSP richiede autenticazione","RTSP profile needs authentication"),tr("Le credenziali si inseriscono in VLC","Credentials are entered in VLC"),auth){auth=it}
                if(error.isNotEmpty())Text(error,color=MaterialTheme.colorScheme.error)
                Button(onClick={
                    val f=fps.toIntOrNull();val rp=port.toIntOrNull()
                    if(f==null||f !in 1..60||rp==null||rp !in 1..65535||!path.startsWith('/')||path.any{it in "?@# \r\n"})error=tr("Controlla FPS, porta e percorso RTSP.","Check FPS, RTSP port and path.")
                    else{store.savePlayback(f,offset,high,port,path,auth);error="";page="home";if(store.configured()&&vm.loadedDay!=null)vm.revision++}
                },enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(tr("Salva","Save"))}
            }
            "preview"->{
                var fast by remember{mutableStateOf(store.fast)}
                var frames by remember{mutableStateOf(store.frames.toString())}
                var loop by remember{mutableStateOf(store.loop)}
                var from by remember{mutableStateOf(store.fromS)}
                var to by remember{mutableStateOf(store.toS)}
                var auto by remember{mutableStateOf(store.autoPreview)}
                var anim by remember{mutableStateOf(store.galleryAnimation)}
                var direct by remember{mutableStateOf(store.sdDirect)}
                Section(tr("Registrazioni solo sulla microSD","Recordings only on the microSD"))
                SwitchRow(tr("Anteprime dalla microSD senza scaricare il video","Previews from microSD without downloading the video"),
                    tr("Un fotogramma ogni 3 s dal secondo 10 al 60, poi ogni 5 s.","One frame every 3 s from second 10 to 60, then every 5 s."),direct){direct=it}
                Section(tr("Anteprime dai video scaricati","Previews from downloaded videos"))
                Segments(listOf(tr("Rapido","Fast"),tr("Dettagliato","Detailed")),if(fast)0 else 1){
                    val f=it==0
                    if(f!=fast){fast=f;frames=if(f)"20" else "50";loop=if(f)"5" else "10"}
                }
                SwitchRow(tr("Crea anteprima dopo il download","Create preview after download"),null,auto){auto=it}
                SwitchRow(tr("Anima le anteprime in Galleria","Animate previews in Gallery"),null,anim){anim=it}
                OutlinedTextField(frames,{frames=it.filter(Char::isDigit)},label={Text(tr("Fotogrammi (3–60)","Frames (3–60)"))},singleLine=true,modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                OutlinedTextField(loop,{loop=it},label={Text(tr("Durata di un giro (1–60 s)","Loop length (1–60 s)"))},singleLine=true,modifier=Modifier.fillMaxWidth())
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedTextField(from,{from=it},label={Text(tr("Da (s)","From (s)"))},singleLine=true,modifier=Modifier.weight(1f))
                    OutlinedTextField(to,{to=it},label={Text(tr("A (s)","To (s)"))},singleLine=true,modifier=Modifier.weight(1f))
                }
                if(error.isNotEmpty())Text(error,color=MaterialTheme.colorScheme.error)
                Button(onClick={
                    fun num(s:String)=s.replace(',','.').toDoubleOrNull()
                    val n=frames.toIntOrNull();val l=num(loop);val a=num(from);val b=num(to)
                    if(n==null||n !in 3..60||l==null||l !in 1.0..60.0||a==null||b==null||!a.isFinite()||!b.isFinite()||a<0||b<=a||b>86400)
                        error=tr("3–60 fotogrammi, giro 1–60 s e intervallo crescente entro 24 ore.","3–60 frames, loop 1–60 s and an increasing interval within 24 hours.")
                    else{store.savePreview(n,loop,from,to,fast,auto,anim,direct);error="";page="home"}
                },enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(tr("Salva","Save"))}
                Text(tr("Le modifiche valgono per le nuove anteprime.","Changes apply to new previews."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            "appearance"->{
                Section(tr("Lingua","Language"))
                Segments(listOf("🇮🇹 Italiano","🇬🇧 English"),if(Lang.en)1 else 0){store.setEnglish(it==1)}
                Section(tr("Tema","Theme"))
                Column(Modifier.selectableGroup(),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Appearance.entries.forEach{item->
                        val chosen=store.theme==item&&!store.dynamic
                        Surface(modifier=Modifier.fillMaxWidth().selectable(selected=chosen,role=Role.RadioButton,onClick={store.chooseDynamic(false);store.chooseTheme(item)}),
                            shape=RoundedCornerShape(18.dp),color=Color(item.bg),contentColor=Color(item.accent),
                            border=BorderStroke(if(chosen)2.dp else 1.dp,if(chosen)Color(item.accent) else MaterialTheme.colorScheme.outlineVariant)){
                            Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                                Box(Modifier.size(22.dp).clip(CircleShape).background(Color(item.panel)))
                                Spacer(Modifier.width(6.dp))
                                Box(Modifier.size(12.dp).clip(CircleShape).background(Color(item.accent)))
                                Spacer(Modifier.width(12.dp))
                                Text(item.title,modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,color=Color(item.ink))
                                if(chosen)Icon(CamIcons.Check,null)
                            }
                        }
                    }
                }
                if(Build.VERSION.SDK_INT>=31)SwitchRow(tr("Colori Material You del telefono","Phone Material You colours"),tr("Usa la palette dello sfondo (Android 12+)","Uses the wallpaper palette (Android 12+)"),store.dynamic){store.chooseDynamic(it)}
                Section(tr("Dimensione riquadri registrazioni","Recording card size"))
                Segments(listOf(tr("Piccoli","Small"),tr("Medi","Medium"),tr("Grandi","Large")),when(store.cardSize){"m"->1;"l"->2;else->0}){store.chooseCardSize(listOf("s","m","l")[it])}
                Text(tr("Tutti i riquadri hanno la stessa altezza: Medi = 1,5 × Piccoli, Grandi = 2 × Piccoli.","All cards share the same height: Medium = 1.5 × Small, Large = 2 × Small."),
                    style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            "storage"->{
                val app=activity.applicationContext
                val sizes by produceState<Pair<Long,Long>?>(null,vm.revision){value=withContext(Dispatchers.IO){
                    fun bytes(dir:File)=dir.walkTopDown().filter{it.isFile}.sumOf{it.length()}
                    bytes(PreviewStore.videos(app)) to bytes(File(app.filesDir,"previews"))
                }}
                Section(tr("Spazio usato","Space used"))
                val s=sizes
                if(s==null)LinearProgressIndicator(Modifier.fillMaxWidth())
                else{
                    ListItem(headlineContent={Text(tr("Video","Videos"))},trailingContent={Text("%.1f MB".format(Locale.ITALY,s.first/1048576.0))},leadingContent={Icon(CamIcons.Phone,null)})
                    ListItem(headlineContent={Text(tr("Anteprime","Previews"))},trailingContent={Text("%.1f MB".format(Locale.ITALY,s.second/1048576.0))},leadingContent={Icon(CamIcons.Image,null)})
                }
                Text(tr("Elimina video o anteprime dal pannello di ogni elemento. La microSD non viene mai modificata.","Delete videos or previews from each item’s panel. The microSD is never changed."),
                    style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            "lab"->{
                var text by remember{mutableStateOf(LabReport.snapshot())}
                Section(tr("Rapporto tecnico","Technical report"))
                Text(tr("Solo misure numeriche: niente immagini, audio, IP, credenziali o identificativi.","Numbers only: no images, audio, IP, credentials or identifiers."),style=MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    FilledTonalButton(onClick={text=LabReport.snapshot();val cm=activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager;cm.setPrimaryClip(ClipData.newPlainText("Camocchio",text))}){Text(tr("Copia","Copy"))}
                    OutlinedButton(onClick={LabReport.clear();text=LabReport.snapshot()},enabled=!busy){Text(tr("Azzera","Clear"))}
                }
                Surface(shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surfaceContainer){Text(text,style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(12.dp).fillMaxWidth())}
            }
        }
    }
}
