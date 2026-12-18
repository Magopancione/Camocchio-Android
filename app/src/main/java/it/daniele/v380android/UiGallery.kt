package it.daniele.v380android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.*

@Composable internal fun GalleryScreen(vm:VM,store:Store,onOpen:(String)->Unit){
    val app=LocalContext.current.applicationContext
    val busy=vm.loading||vm.downloading
    val gallery=remember(vm.revision){PreviewStore.gallery(app)}
    val gridState=rememberLazyGridState()
    val visible by remember{derivedStateOf{gridState.layoutInfo.visibleItemsInfo.mapNotNull{it.key as? String}.toSet()}}
    var confirm by remember{mutableStateOf(false)}
    val parse=remember{SimpleDateFormat("yyyy-MM-dd_HH-mm-ss",Locale.US)}
    val dayFmt=remember(Lang.en){SimpleDateFormat("d MMM",if(Lang.en)Locale.UK else Locale.ITALY)}
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Text("${gallery.size} "+tr("elementi sul telefono","items on the phone"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
            IconButton(onClick={vm.revision++}){Icon(CamIcons.Refresh,tr("Aggiorna","Refresh"))}
        }
        FilledTonalButton(onClick={confirm=true},enabled=!busy){Icon(CamIcons.Image,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text(tr("Crea anteprime mancanti","Create missing previews"))}
        Spacer(Modifier.height(6.dp))
        QueueCard(vm)
        if(gallery.isEmpty())Text(tr("Nessun video o anteprima salvati. Scaricali da Registrazioni.","No saved videos or previews. Download them from Recordings."),
            color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=24.dp))
        LazyVerticalGrid(state=gridState,columns=GridCells.Adaptive(160.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalArrangement=Arrangement.spacedBy(10.dp),
            contentPadding=PaddingValues(vertical=8.dp),modifier=Modifier.weight(1f)){
            items(gallery,key={it.name}){entry->
                ElevatedCard(onClick={onOpen(entry.name)},shape=RoundedCornerShape(18.dp)){
                    PreviewImage(entry.preview,store.galleryAnimation&&entry.name in visible&&!busy,vm.revision,Modifier.fillMaxWidth().aspectRatio(16f/9f).clip(RoundedCornerShape(topStart=18.dp,topEnd=18.dp)))
                    Column(Modifier.padding(horizontal=12.dp,vertical=10.dp)){
                        val raw=entry.source?.segment?.start
                        val label=if(raw!=null){
                            dayFmt.format(Date((raw+store.timeOffsetMin*60L)*1000))+" · "+shownTime(raw,store.timeOffsetMin)
                        }else runCatching{val d=parse.parse(entry.name.removePrefix("V380_"))!!;dayFmt.format(d)+" · "+SimpleDateFormat("HH:mm:ss",Locale.US).format(d)}.getOrDefault(entry.name.removePrefix("V380_"))
                        Text(label,style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Icon(if(entry.video!=null)CamIcons.Phone else CamIcons.Sd,null,Modifier.size(14.dp),tint=if(entry.video!=null)LocalGreen else MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                            Text(if(entry.video!=null)tr("Video salvato","Video saved") else tr("Solo anteprima","Preview only"),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(tr("Crea anteprime mancanti","Create missing previews"))},
        text={Text(tr("Solo per i video MP4 sul telefono. Le anteprime esistenti non vengono sovrascritte.","Only for MP4 videos on the phone. Existing previews are not overwritten."))},
        confirmButton={Button(onClick={confirm=false;vm.missingPreviews(app,store.fps,store.options())}){Text(tr("Crea","Create"))}},
        dismissButton={TextButton(onClick={confirm=false}){Text(tr("Annulla","Cancel"))}})
}
