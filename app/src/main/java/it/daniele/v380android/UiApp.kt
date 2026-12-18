package it.daniele.v380android

import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

internal enum class Tab{LIVE,RECORDINGS,GALLERY,SETTINGS}
internal data class RecRow(val index:Int,val segment:Segment,val name:String,val local:Boolean,val preview:PreviewData?)

/** Seconds shown for a camera timestamp, after the display offset. Identity stays on the raw time. */
internal fun shownTime(raw:Long,offsetMin:Int):String=SimpleDateFormat("HH:mm:ss",Locale.getDefault()).format(Date((raw+offsetMin*60L)*1000))
/** Local second of the day shown on the timeline, consistent with shownTime(). */
internal fun secondOfDay(raw:Long,offsetMin:Int):Int{
    val ms=(raw+offsetMin*60L)*1000
    val local=(ms+TimeZone.getDefault().getOffset(ms))/1000
    return (((local%86400)+86400)%86400).toInt()
}
internal fun cardHeight(size:String):Dp=when(size){"m"->96.dp;"l"->128.dp;else->64.dp}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun CamocchioApp(activity:MainActivity,vm:VM=viewModel()){
    val app=activity.applicationContext
    val store=remember{Store(app)}
    CamocchioTheme(store.theme,store.dynamic){
        var tab by rememberSaveable{mutableStateOf(if(store.configured())Tab.LIVE else Tab.SETTINGS)}
        var day by rememberSaveable{mutableStateOf(SimpleDateFormat("yyyy-MM-dd",Locale.US).format(Date()))}
        var streaming by remember{mutableStateOf<Segment?>(null)}
        var selected by remember{mutableStateOf<String?>(null)}
        val busy=vm.loading||vm.downloading
        DisposableEffect(vm.downloading,streaming){
            val keep=vm.downloading||streaming!=null
            if(keep)activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose{activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)}
        }
        val stream=streaming
        if(stream!=null){
            SdStreamScreen(store.camera,stream,store.fps,shownTime(stream.start,store.timeOffsetMin),
                onClose={streaming=null},
                onDownload={streaming=null;vm.transfer(app,store.camera,stream,store.fps,store.options(),autoPreview=store.autoPreview);tab=Tab.RECORDINGS})
            return@CamocchioTheme
        }
        Scaffold(
            topBar={
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start=20.dp,end=20.dp,top=10.dp,bottom=4.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(when(tab){Tab.LIVE->tr("Diretta","Live");Tab.RECORDINGS->tr("Registrazioni microSD","microSD recordings");Tab.GALLERY->tr("Galleria sul telefono","Phone gallery");Tab.SETTINGS->tr("Impostazioni","Settings")},
                        style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if(vm.connected)LocalGreen else MaterialTheme.colorScheme.outlineVariant))
                }
            },
            bottomBar={
                NavigationBar(containerColor=MaterialTheme.colorScheme.surfaceContainer){
                    listOf(Triple(Tab.LIVE,CamIcons.Live,tr("Live","Live")),Triple(Tab.RECORDINGS,CamIcons.List,tr("Registrazioni","Recordings")),
                        Triple(Tab.GALLERY,CamIcons.Gallery,tr("Galleria","Gallery")),Triple(Tab.SETTINGS,CamIcons.Settings,tr("Impostazioni","Settings"))).forEach{(t,icon,label)->
                        NavigationBarItem(selected=tab==t,onClick={if(t!=Tab.LIVE||!busy)tab=t},icon={Icon(icon,null)},
                            label={Text(label,maxLines=1,overflow=TextOverflow.Ellipsis)})
                    }
                }
            }
        ){pad->
            Box(Modifier.padding(pad).fillMaxSize()){
                when(tab){
                    Tab.LIVE->LiveView(store.camera,store.rtspPort,store.rtspPath,store.rtspAuth,store.liveHigh){tab=Tab.SETTINGS}
                    Tab.RECORDINGS->RecordingsScreen(vm,store,day,{day=it},{selected=it},{if(!busy)streaming=it})
                    Tab.GALLERY->GalleryScreen(vm,store){selected=it}
                    Tab.SETTINGS->SettingsScreen(vm,store,activity)
                }
            }
        }
        selected?.let{name->DetailSheet(name,vm,store,activity,{selected=null},{selected=null;if(!busy)streaming=it})}
    }
}

/** 0.16: shown while an operation runs; the final result stays 4 s, then the card disappears. */
@Composable internal fun QueueCard(vm:VM){
    val busy=vm.loading||vm.downloading
    var linger by remember{mutableStateOf(false)}
    var report by remember{mutableStateOf(false)}
    LaunchedEffect(busy,vm.status){
        if(!busy&&vm.status.isNotBlank()&&vm.status!="Pronto"){linger=true;kotlinx.coroutines.delay(4000);linger=false}
    }
    AnimatedVisibility(visible=busy||linger){
        Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.secondaryContainer),shape=RoundedCornerShape(20.dp),modifier=Modifier.fillMaxWidth().padding(vertical=4.dp)){
            Column(Modifier.padding(horizontal=14.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text(vm.status,style=MaterialTheme.typography.bodyMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                if(vm.queueStatus.isNotEmpty())Text(vm.queueStatus,style=MaterialTheme.typography.labelMedium)
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                Row{
                    if(vm.downloading)TextButton(onClick={vm.cancel()}){Text(tr("Annulla operazione e coda","Cancel operation and queue"))}
                    if(!busy&&vm.queueReport.size>1)TextButton(onClick={report=true}){Text(tr("Dettagli","Details"))}
                }
            }
        }
    }
    if(report)AlertDialog(onDismissRequest={report=false},title={Text(tr("Esito operazioni","Results"))},
        text={Column(Modifier.verticalScroll(rememberScrollState())){vm.queueReport.forEach{Text(it,style=MaterialTheme.typography.bodySmall)}}},
        confirmButton={TextButton(onClick={report=false}){Text(tr("Chiudi","Close"))}})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun DayPickerDialog(day:String,onDismiss:()->Unit,onPick:(String)->Unit){
    val f=remember{SimpleDateFormat("yyyy-MM-dd",Locale.US).apply{timeZone=TimeZone.getTimeZone("UTC")}}
    val initial=remember(day){runCatching{f.parse(day)?.time}.getOrNull()}
    val state=rememberDatePickerState(initialSelectedDateMillis=initial)
    DatePickerDialog(onDismissRequest=onDismiss,
        confirmButton={TextButton(onClick={state.selectedDateMillis?.let{onPick(f.format(Date(it)))};onDismiss()}){Text("OK")}},
        dismissButton={TextButton(onClick=onDismiss){Text(tr("Annulla","Cancel"))}}){DatePicker(state=state)}
}

/** Day timeline 00–24: one mark per recording at its shown hour; tap selects the nearest. */
@Composable internal fun DayTimeline(seconds:List<Int>,local:List<Boolean>,selected:Int?,onPick:(Int)->Unit){
    val measurer=rememberTextMeasurer()
    val rail=MaterialTheme.colorScheme.outlineVariant
    val labels=MaterialTheme.colorScheme.onSurfaceVariant
    val sd=MaterialTheme.colorScheme.primary
    val pick by rememberUpdatedState(onPick)
    val marks by rememberUpdatedState(seconds)
    Canvas(Modifier.fillMaxWidth().height(58.dp).pointerInput(Unit){
        detectTapGestures{o->
            val list=marks
            if(list.isNotEmpty()&&size.width>0){
                val frac=o.x/size.width
                val i=list.indices.minByOrNull{kotlin.math.abs(list[it]/86400f-frac)}
                if(i!=null)pick(i)
            }
        }
    }){
        val y=size.height*.38f
        drawLine(rail,Offset(6.dp.toPx(),y),Offset(size.width-6.dp.toPx(),y),strokeWidth=4.dp.toPx(),cap=StrokeCap.Round)
        for(h in 0..24 step 4){
            val x=(size.width-12.dp.toPx())*h/24f+6.dp.toPx()
            val text="%02d".format(h)
            val layout=measurer.measure(text,TextStyle(color=labels,fontSize=10.sp))
            drawText(layout,topLeft=Offset((x-layout.size.width/2f).coerceIn(0f,size.width-layout.size.width),y+12.dp.toPx()))
        }
        seconds.forEachIndexed{i,s->
            val x=(size.width-12.dp.toPx())*(s.coerceIn(0,86399)/86400f)+6.dp.toPx()
            val c=if(local.getOrElse(i){false})LocalGreen else sd
            if(i==selected){
                drawCircle(c.copy(alpha=.28f),radius=13.dp.toPx(),center=Offset(x,y))
                drawCircle(c,radius=6.dp.toPx(),center=Offset(x,y))
            }else drawRoundRect(c,topLeft=Offset(x-2.5.dp.toPx(),y-9.dp.toPx()),size=Size(5.dp.toPx(),18.dp.toPx()),cornerRadius=CornerRadius(2.5.dp.toPx()))
        }
    }
}

@Composable internal fun RecordingsScreen(vm:VM,store:Store,day:String,onDay:(String)->Unit,onOpen:(String)->Unit,onStream:(Segment)->Unit){
    val ctx=LocalContext.current;val app=ctx.applicationContext
    val busy=vm.loading||vm.downloading
    var picker by remember{mutableStateOf(false)}
    var filter by rememberSaveable{mutableStateOf(0)}
    var highlight by remember{mutableStateOf<Int?>(null)}
    var confirmDay by remember{mutableStateOf(false)}
    var confirmPreviews by remember{mutableStateOf(false)}
    var selectMode by remember{mutableStateOf(false)}
    var picked by remember{mutableStateOf<Set<String>>(emptySet())}
    val listState=rememberLazyListState()
    val scope=rememberCoroutineScope()
    LaunchedEffect(day,store.camera){if(store.configured()&&vm.loadedDay!=day&&!busy)vm.load(store.camera,day)}
    fun shift(n:Int){
        if(busy)return
        val f=SimpleDateFormat("yyyy-MM-dd",Locale.US)
        val c=Calendar.getInstance().apply{time=f.parse(day)?:Date();add(Calendar.DAY_OF_MONTH,n)}
        picked=emptySet();onDay(f.format(c.time))
    }
    val all=remember(vm.segments,vm.revision){vm.segments.mapIndexed{i,g->val n=PreviewStore.stem(g);RecRow(i,g,n,PreviewStore.video(app,n)?.extension=="mp4",PreviewStore.preview(app,n))}}
    val rows=all.filter{when(filter){1->!it.local;2->it.local;else->true}}
    val h=cardHeight(store.cardSize)
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick={shift(-1)},enabled=!busy){Icon(CamIcons.Left,tr("Giorno precedente","Previous day"))}
            FilledTonalButton(onClick={picker=true},enabled=!busy,modifier=Modifier.weight(1f)){
                Icon(CamIcons.Calendar,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp))
                Text(runCatching{SimpleDateFormat("EEE d MMM yyyy",if(Lang.en)Locale.UK else Locale.ITALY).format(SimpleDateFormat("yyyy-MM-dd",Locale.US).parse(day)!!)}.getOrDefault(day))
            }
            IconButton(onClick={shift(1)},enabled=!busy){Icon(CamIcons.Right,tr("Giorno successivo","Next day"))}
            IconButton(onClick={if(store.configured())vm.load(store.camera,day)},enabled=!busy){Icon(CamIcons.Refresh,tr("Aggiorna microSD","Refresh microSD"))}
        }
        if(!store.configured())Text(tr("Configura la telecamera nelle Impostazioni.","Set up the camera in Settings."),color=MaterialTheme.colorScheme.error)
        QueueCard(vm)
        if(!busy&&vm.segments.isNotEmpty())Text("${vm.segments.size} "+tr("registrazioni","recordings")+" · "+all.count{it.local}+" "+tr("sul telefono","on phone"),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            FilledTonalButton(onClick={confirmDay=true},enabled=!busy&&vm.segments.isNotEmpty()){Icon(CamIcons.Download,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text(tr("Scarica giornata","Download day"))}
            FilledTonalButton(onClick={confirmPreviews=true},enabled=!busy&&vm.segments.isNotEmpty()&&store.sdDirect&&vm.loadedDay==day){Icon(CamIcons.Image,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text(tr("Anteprime giornata","Day previews"))}
            OutlinedButton(onClick={selectMode=!selectMode;picked=emptySet()},enabled=!busy){Icon(CamIcons.Select,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text(if(selectMode)tr("Fine selezione","Done") else tr("Seleziona","Select"))}
        }
        if(selectMode)Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Text("${picked.size}/20",style=MaterialTheme.typography.labelLarge)
            Button(onClick={vm.batch(app,store.camera,picked.toList(),store.fps,store.options(),false,store.autoPreview);picked=emptySet();selectMode=false},enabled=!busy&&picked.isNotEmpty()){Text(tr("Scarica","Download"))}
            OutlinedButton(onClick={vm.batch(app,store.camera,picked.toList(),store.fps,store.options(),true,store.autoPreview);picked=emptySet();selectMode=false},enabled=!busy&&picked.isNotEmpty()){Text(tr("Anteprime","Previews"))}
        }
        if(all.isNotEmpty()){
            DayTimeline(all.map{secondOfDay(it.segment.start,store.timeOffsetMin)},all.map{it.local},highlight){i->
                highlight=i
                if(filter!=0&&rows.none{it.index==i})filter=0
                scope.launch{val pos=all.filter{when(filter){1->!it.local;2->it.local;else->true}}.indexOfFirst{it.index==i};if(pos>=0)listState.animateScrollToItem(pos)}
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            listOf(tr("Tutte","All"),tr("Solo microSD","microSD only"),tr("Sul telefono","On phone")).forEachIndexed{i,label->
                FilterChip(selected=filter==i,onClick={filter=i},label={Text(label)},leadingIcon=if(filter==i){{Icon(CamIcons.Check,null,Modifier.size(16.dp))}}else null)
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(state=listState,verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=16.dp),modifier=Modifier.weight(1f)){
            items(rows,key={it.name+":"+it.index}){r->
                val on=highlight==r.index||(selectMode&&r.name in picked)
                ElevatedCard(onClick={
                    if(selectMode){picked=if(r.name in picked)picked-r.name else if(picked.size<20)picked+r.name else picked}
                    else{highlight=r.index;onOpen(r.name)}
                },shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth().height(h),
                    colors=CardDefaults.elevatedCardColors(containerColor=if(on)MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)){
                    Row(Modifier.fillMaxSize().padding(horizontal=10.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                        Box(Modifier.fillMaxHeight().aspectRatio(16f/9f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant),contentAlignment=Alignment.Center){
                            if(r.preview!=null)PreviewImage(r.preview,false,vm.revision,Modifier.fillMaxSize())
                            else Icon(if(r.local)CamIcons.Phone else CamIcons.Sd,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)){
                            Text("${shownTime(r.segment.start,store.timeOffsetMin)} – ${shownTime(r.segment.end,store.timeOffsetMin)}",
                                style=if(store.cardSize=="s")MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold,maxLines=1)
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Icon(if(r.local)CamIcons.Phone else CamIcons.Sd,null,Modifier.size(14.dp),tint=if(r.local)LocalGreen else MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(4.dp))
                                Text("N.${r.index+1} · ${(r.segment.end-r.segment.start)/60}′${"%02d".format((r.segment.end-r.segment.start)%60)}″"+(if(r.preview!=null)" · "+tr("anteprima","preview") else ""),
                                    style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
                            }
                        }
                        if(selectMode)Checkbox(checked=r.name in picked,onCheckedChange=null)
                        else{
                            FilledTonalIconButton(onClick={onStream(r.segment)},enabled=!busy){Icon(CamIcons.Play,tr("Riproduci dalla microSD","Play from microSD"))}
                            if(!r.local)IconButton(onClick={vm.transfer(app,store.camera,r.segment,store.fps,store.options(),autoPreview=store.autoPreview)},enabled=!busy){Icon(CamIcons.Download,tr("Scarica video","Download video"))}
                        }
                    }
                }
            }
        }
    }
    if(picker)DayPickerDialog(day,{picker=false}){picked=emptySet();onDay(it)}
    if(confirmDay)AlertDialog(onDismissRequest={confirmDay=false},title={Text(tr("Scarica giornata","Download day"))},
        text={Text(tr("Scaricare in coda i video del giorno caricato? Gli MP4 già presenti non vengono sovrascritti.","Queue every video of the loaded day? Existing MP4 files are not overwritten."))},
        confirmButton={Button(onClick={confirmDay=false;vm.downloadDay(app,store.camera,store.fps,store.options(),store.autoPreview)}){Text(tr("Scarica","Download"))}},
        dismissButton={TextButton(onClick={confirmDay=false}){Text(tr("Annulla","Cancel"))}})
    if(confirmPreviews)AlertDialog(onDismissRequest={confirmPreviews=false},title={Text(tr("Anteprime giornata","Day previews"))},
        text={Text(tr("Crea le anteprime mancanti leggendo singoli fotogrammi dalla microSD, senza scaricare i video: dal secondo 10 ogni 3 s fino al 60, poi ogni 5 s. Puoi annullare la coda e conservare quelle completate.",
            "Create missing previews by reading single frames from the microSD, without downloading the videos: from second 10 every 3 s up to 60, then every 5 s. You can cancel and keep the finished ones."))},
        confirmButton={Button(onClick={confirmPreviews=false;vm.sampleDay(app,store.camera,day,store.fps)}){Text(tr("Crea","Create"))}},
        dismissButton={TextButton(onClick={confirmPreviews=false}){Text(tr("Annulla","Cancel"))}})
}

/** One sheet for recordings and gallery items: the same actions as 0.14, grouped by purpose. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun DetailSheet(name:String,vm:VM,store:Store,activity:MainActivity,onClose:()->Unit,onStream:(Segment)->Unit){
    val app=activity.applicationContext
    val busy=vm.loading||vm.downloading
    val state=rememberModalBottomSheetState(skipPartiallyExpanded=true)
    val file=remember(name,vm.revision){PreviewStore.video(app,name)}
    val preview=remember(name,vm.revision){PreviewStore.preview(app,name)}
    val record=remember(name,vm.revision){PreviewStore.source(app,name)}
    val segment=record?.segment?:vm.segments.firstOrNull{PreviewStore.stem(it)==name}
    val canFetch=segment!=null&&(record==null||record.deviceId==store.camera.deviceId)
    var animate by remember{mutableStateOf(true)}
    var pendingDelete by remember{mutableStateOf<String?>(null)}
    ModalBottomSheet(onDismissRequest=onClose,sheetState=state){
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=20.dp).padding(bottom=28.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            val title=segment?.let{"${shownTime(it.start,store.timeOffsetMin)} – ${shownTime(it.end,store.timeOffsetMin)}"}?:name.removePrefix("V380_")
            Text(title,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.SemiBold)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                AssistChip(onClick={},label={Text(if(file!=null)tr("Video sul telefono","Video on phone") else tr("Solo microSD","microSD only"))},
                    leadingIcon={Icon(if(file!=null)CamIcons.Phone else CamIcons.Sd,null,Modifier.size(16.dp))})
                if(preview!=null)AssistChip(onClick={},label={Text("${preview.frames.size} "+tr("fotogrammi","frames"))},leadingIcon={Icon(CamIcons.Image,null,Modifier.size(16.dp))})
            }
            if(preview!=null){
                PreviewImage(preview,animate,vm.revision,Modifier.fillMaxWidth().aspectRatio(16f/9f).clip(RoundedCornerShape(16.dp)))
                Row(verticalAlignment=Alignment.CenterVertically){
                    TextButton(onClick={animate=!animate}){Text(if(animate)tr("Pausa anteprima","Pause preview") else tr("Riprendi anteprima","Resume preview"))}
                    Spacer(Modifier.weight(1f))
                    Text(tr("Metodo: ","Method: ")+when(preview.mode){"sd_sample"->tr("campioni microSD","microSD samples");"uniform"->tr("uniforme","uniform");"motion"->tr("parti significative","significant parts");else->"—"},
                        style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(tr("Guarda","Watch"),style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
            if(file?.extension=="mp4")Button(onClick={activity.startActivity(Intent(activity,LocalPlayerActivity::class.java).putExtra("stem",name))},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                Icon(CamIcons.Play,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text(tr("Riproduci video salvato","Play saved video"))}
            if(segment!=null&&canFetch){
                val label=tr("Riproduci dalla microSD con audio","Play from microSD with audio")
                if(file?.extension=="mp4")OutlinedButtonBox(label,!busy){onStream(segment)} else ButtonBox(label,!busy){onStream(segment)}
            }
            Text(tr("Salva e anteprime","Save and previews"),style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
            val canSd=segment!=null&&canFetch&&store.sdDirect
            if(file?.extension=="mp4"||canSd){
                Text(tr("Metodo per questa anteprima (le impostazioni generali non cambiano)","Method for this preview (general settings unchanged)"),style=MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.horizontalScroll(rememberScrollState())){
                    if(file?.extension=="mp4"){
                        FilterChip(selected=preview!=null&&preview.mode=="uniform"&&preview.frames.size<=20,enabled=!busy,onClick={onClose();vm.createPreview(app,name,store.fps,store.options().copy(fast=true,frames=20,loopSeconds=5.0),store.camera,segment)},label={Text(tr("Uniforme rapido","Uniform fast"))})
                        FilterChip(selected=preview!=null&&preview.mode=="uniform"&&preview.frames.size>20,enabled=!busy,onClick={onClose();vm.createPreview(app,name,store.fps,store.options().copy(fast=false,frames=50,loopSeconds=10.0),store.camera,segment)},label={Text(tr("Uniforme dettagliato","Uniform detailed"))})
                    }
                    if(canSd)FilterChip(selected=preview?.mode=="sd_sample",enabled=!busy,onClick={segment?.let{onClose();vm.sampleSd(app,store.camera,it,store.fps,replace=true)}},label={Text(tr("Fotogrammi microSD","microSD frames"))})
                }
            }
            if(file==null)FilledTonalButton(onClick={segment?.let{onClose();vm.transfer(app,store.camera,it,store.fps,store.options(),autoPreview=store.autoPreview)}},enabled=!busy&&canFetch,modifier=Modifier.fillMaxWidth()){
                Icon(CamIcons.Download,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text(tr("Scarica video","Download video"))}
            else if(file.extension!="mp4")FilledTonalButton(onClick={onClose();vm.convert(file,store.fps)},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(tr("Crea MP4","Create MP4"))}
            if(file==null&&preview==null&&canFetch&&store.sdDirect)OutlinedButton(onClick={segment?.let{onClose();vm.sampleSd(app,store.camera,it,store.fps)}},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                Icon(CamIcons.Image,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text(tr("Anteprima dalla microSD (senza video)","Preview from microSD (no video)"))}
            if(file!=null)OutlinedButton(onClick={onClose();vm.createPreview(app,name,store.fps,store.options(),store.camera,segment)},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                Text(if(preview!=null)tr("Rigenera anteprima","Regenerate preview") else tr("Crea anteprima dal video","Create preview from video"))}
            if(file!=null)OutlinedButton(onClick={openFile(activity,file,true)?.let{vm.status=it}},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                Icon(CamIcons.Share,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text(tr("Esporta / Condividi","Export / Share"))}
            if(file?.extension=="mp4")TextButton(onClick={openFile(activity,file,false)?.let{vm.status=it}},enabled=!busy){Text(tr("Apri con un altro player","Open with another player"))}
            if(!canFetch&&file==null)Text(tr("Per riscaricare serve la stessa telecamera e una registrazione ancora presente sulla microSD.","Re-downloading needs the same camera and a recording still on the microSD."),style=MaterialTheme.typography.bodySmall)
            if(file!=null||preview!=null){
                HorizontalDivider()
                Row{
                    if(file!=null)TextButton(onClick={pendingDelete="video"},enabled=!busy){Icon(CamIcons.Delete,null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.error);Spacer(Modifier.width(6.dp));Text(tr("Elimina video","Delete video"),color=MaterialTheme.colorScheme.error)}
                    if(preview!=null)TextButton(onClick={pendingDelete="preview"},enabled=!busy){Icon(CamIcons.Delete,null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.error);Spacer(Modifier.width(6.dp));Text(tr("Elimina anteprima","Delete preview"),color=MaterialTheme.colorScheme.error)}
                }
            }
        }
    }
    pendingDelete?.let{kind->
        AlertDialog(onDismissRequest={pendingDelete=null},title={Text(tr("Conferma eliminazione","Confirm deletion"))},
            text={Text(if(kind=="video")tr("Eliminare il video locale? L’anteprima resta; la microSD non viene modificata.","Delete the local video? The preview stays; the microSD is not changed.")
                else tr("Eliminare solo l’anteprima? Il video resta.","Delete only the preview? The video stays."))},
            confirmButton={TextButton(onClick={pendingDelete=null;onClose();vm.delete(app,name,kind=="preview")}){Text(tr("Elimina","Delete"),color=MaterialTheme.colorScheme.error)}},
            dismissButton={TextButton(onClick={pendingDelete=null}){Text(tr("Annulla","Cancel"))}})
    }
}

@Composable private fun ButtonBox(label:String,enabled:Boolean,onClick:()->Unit){
    Button(onClick=onClick,enabled=enabled,modifier=Modifier.fillMaxWidth()){Icon(CamIcons.Sd,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text(label)}
}
@Composable private fun OutlinedButtonBox(label:String,enabled:Boolean,onClick:()->Unit){
    OutlinedButton(onClick=onClick,enabled=enabled,modifier=Modifier.fillMaxWidth()){Icon(CamIcons.Sd,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text(label)}
}
