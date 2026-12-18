package it.daniele.v380android

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** 0.15: UI language. Italian is the reference; English covers the interface, not every protocol message. */
internal object Lang { var en by mutableStateOf(false) }
internal fun tr(it:String,en:String)=if(Lang.en)en else it

/** Material icon paths drawn locally: no icon library added to the APK. */
internal object CamIcons {
    private fun icon(name:String,vararg paths:String):ImageVector{
        val b=ImageVector.Builder(name=name,defaultWidth=24.dp,defaultHeight=24.dp,viewportWidth=24f,viewportHeight=24f)
        for(p in paths)b.addPath(pathData=addPathNodes(p),fill=SolidColor(Color.Black))
        return b.build()
    }
    val Live=icon("live","M17 10.5V7c0-.55-.45-1-1-1H4c-.55 0-1 .45-1 1v10c0 .55.45 1 1 1h12c.55 0 1-.45 1-1v-3.5l4 4v-11l-4 4z")
    val List=icon("list","M3 13h2v-2H3v2zm0 4h2v-2H3v2zm0-8h2V7H3v2zm4 4h14v-2H7v2zm0 4h14v-2H7v2zM7 7v2h14V7H7z")
    val Gallery=icon("gallery","M22 16V4c0-1.1-.9-2-2-2H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2zm-11-4l2.03 2.71L16 11l4 5H8l3-4zM2 6v14c0 1.1.9 2 2 2h14v-2H4V6H2z")
    val Settings=icon("settings","M19.43,12.98c0.04,-0.32 0.07,-0.65 0.07,-0.98s-0.03,-0.66 -0.07,-0.98l2.11,-1.65c0.19,-0.15 0.24,-0.42 0.12,-0.64l-2,-3.46c-0.12,-0.22 -0.39,-0.31 -0.61,-0.22l-2.49,1c-0.52,-0.4 -1.08,-0.73 -1.69,-0.98l-0.38,-2.65C14.46,2.18 14.25,2 14,2h-4c-0.25,0 -0.46,0.18 -0.49,0.42L9.13,5.07c-0.61,0.25 -1.17,0.59 -1.69,0.98l-2.49,-1c-0.23,-0.09 -0.49,0 -0.61,0.22l-2,3.46c-0.13,0.22 -0.07,0.49 0.12,0.64l2.11,1.65c-0.04,0.32 -0.07,0.65 -0.07,0.98s0.03,0.66 0.07,0.98l-2.11,1.65c-0.19,0.15 -0.24,0.42 -0.12,0.64l2,3.46c0.12,0.22 0.39,0.31 0.61,0.22l2.49,-1c0.52,0.4 1.08,0.73 1.69,0.98l0.38,2.65c0.03,0.24 0.24,0.42 0.49,0.42h4c0.25,0 0.46,-0.18 0.49,-0.42l0.38,-2.65c0.61,-0.25 1.17,-0.58 1.69,-0.98l2.49,1c0.23,0.09 0.49,0 0.61,-0.22l2,-3.46c0.12,-0.22 0.07,-0.49 -0.12,-0.64zM12,15.5c-1.93,0 -3.5,-1.57 -3.5,-3.5s1.57,-3.5 3.5,-3.5 3.5,1.57 3.5,3.5 -1.57,3.5 -3.5,3.5z")
    val Play=icon("play","M8 5v14l11-7z")
    val Pause=icon("pause","M6 19h4V5H6v14zm8-14v14h4V5h-4z")
    val Download=icon("download","M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z")
    val Image=icon("image","M21 19V5c0-1.1-.9-2-2-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2zM8.5 13.5l2.5 3.01L14.5 12l4.5 6H5l3.5-4.5z")
    val Sd=icon("sd","M18 2h-8L4.02 8 4 20c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-6 6h-2V4h2v4zm3 0h-2V4h2v4zm3 0h-2V4h2v4z")
    val Phone=icon("phone","M17 1.01L7 1c-1.1 0-2 .9-2 2v18c0 1.1.9 2 2 2h10c1.1 0 2-.9 2-2V3c0-1.1-.9-1.99-2-1.99zM17 19H7V5h10v14z")
    val Left=icon("left","M15.41 7.41L14 6l-6 6 6 6 1.41-1.41L10.83 12z")
    val Right=icon("right","M10 6L8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z")
    val Refresh=icon("refresh","M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z")
    val Delete=icon("delete","M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z")
    val Share=icon("share","M18 16.08c-.76 0-1.44.3-1.96.77L8.91 12.7c.05-.23.09-.46.09-.7s-.04-.47-.09-.7l7.05-4.11c.54.5 1.25.81 2.04.81 1.66 0 3-1.34 3-3s-1.34-3-3-3-3 1.34-3 3c0 .24.04.47.09.7L8.04 9.81C7.5 9.31 6.79 9 6 9c-1.66 0-3 1.34-3 3s1.34 3 3 3c.79 0 1.5-.31 2.04-.81l7.12 4.16c-.05.21-.08.43-.08.65 0 1.61 1.31 2.92 2.92 2.92s2.92-1.31 2.92-2.92-1.31-2.92-2.92-2.92z")
    val Close=icon("close","M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z")
    val Calendar=icon("calendar","M19 4h-1V2h-2v2H8V2H6v2H5c-1.11 0-1.99.9-1.99 2L3 20c0 1.1.89 2 2 2h14c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2zm0 16H5V9h14v11z")
    val VolumeOn=icon("vol","M3 9v6h4l5 5V4L7 9H3zm13.5 3c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02zM14 3.23v2.06c2.89.86 5 3.54 5 6.71s-2.11 5.85-5 6.71v2.06c4.01-.91 7-4.49 7-8.77s-2.99-7.86-7-8.77z")
    val VolumeOff=icon("mute","M16.5 12c0-1.77-1.02-3.29-2.5-4.03v2.21l2.45 2.45c.03-.2.05-.41.05-.63zm2.5 0c0 .94-.2 1.82-.54 2.64l1.51 1.51C20.63 14.91 21 13.5 21 12c0-4.28-2.99-7.86-7-8.77v2.06c2.89.86 5 3.54 5 6.71zM4.27 3L3 4.27 7.73 9H3v6h4l5 5v-6.73l4.25 4.25c-.67.52-1.42.93-2.25 1.18v2.06c1.38-.31 2.63-.95 3.69-1.81L19.73 21 21 19.73l-9-9L4.27 3zM12 4L9.91 6.09 12 8.18V4z")
    val Back=icon("back","M12 5V1L7 6l5 5V7c3.31 0 6 2.69 6 6s-2.69 6-6 6-6-2.69-6-6H4c0 4.42 3.58 8 8 8s8-3.58 8-8-3.58-8-8-8z")
    val Forward=icon("fwd","M12 5V1l5 5-5 5V7c-3.31 0-6 2.69-6 6s2.69 6 6 6 6-2.69 6-6h2c0 4.42-3.58 8-8 8s-8-3.58-8-8 3.58-8 8-8z")
    val Check=icon("check","M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z")
    val Info=icon("info","M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-6h2v6zm0-8h-2V7h2v2z")
    val ArrowBack=icon("arrowback","M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z")
    val Select=icon("select","M3 5h2V3c-1.1 0-2 .9-2 2zm0 8h2v-2H3v2zm4 8h2v-2H7v2zM3 9h2V7H3v2zm10-6h-2v2h2V3zm6 0v2h2c0-1.1-.9-2-2-2zM5 21v-2H3c0 1.1.9 2 2 2zm-2-4h2v-2H3v2zM9 3H7v2h2V3zm2 18h2v-2h-2v2zm8-8h2v-2h-2v2zm0 8c1.1 0 2-.9 2-2h-2v2zm0-12h2V7h-2v2zm0 8h2v-2h-2v2zm-4 4h2v-2h-2v2zm0-16h2V3h-2v2zM7 17h10V7H7v10zm2-8h6v6H9V9z")
}

/** Persisted settings. Camera credentials stay in the encrypted store used since 0.4. */
internal class Store(ctx:Context){
    val sp:SharedPreferences=EncryptedSharedPreferences.create(ctx,"v380_secure",
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    private val ap:SharedPreferences=ctx.getSharedPreferences("camocchio_appearance",Context.MODE_PRIVATE)
    var theme by mutableStateOf(Appearance.from(ap.getString("theme","BLUE")))
    var dynamic by mutableStateOf(ap.getBoolean("dynamic",false))
    var cardSize by mutableStateOf(ap.getString("cardSize","s")?.takeIf{it in setOf("s","m","l")}?:"s")
    var camera by mutableStateOf(readCamera())
    var rtspPort by mutableStateOf(sp.getString("rtspPort","554")?:"554")
    var rtspPath by mutableStateOf(sp.getString("rtspPath","/11")?:"/11")
    var rtspAuth by mutableStateOf(sp.getBoolean("rtspAuth",false))
    var liveHigh by mutableStateOf(sp.getBoolean("liveHigh",true))
    var fps by mutableStateOf(sp.getInt("mp4Fps",20))
    var timeOffsetMin by mutableStateOf(readOffset())
    var frames by mutableStateOf(sp.getInt("previewFrames",20))
    var loop by mutableStateOf(sp.getString("previewLoop","5")?:"5")
    var fromS by mutableStateOf(sp.getString("previewFrom","10")?:"10")
    var toS by mutableStateOf(sp.getString("previewTo","60")?:"60")
    var fast by mutableStateOf(sp.getBoolean("previewFast",true))
    var autoPreview by mutableStateOf(sp.getBoolean("autoPreview",true))
    var galleryAnimation by mutableStateOf(sp.getBoolean("galleryAnimation",true))
    var sdDirect by mutableStateOf(sp.getBoolean("sdDirectPreview",true))
    init{ Lang.en=ap.getString("lang","it")=="en" }

    private fun readCamera()=CameraConfig(sp.getString("host","")!!.trim(),sp.getString("port","8800")!!.toIntOrNull()?:8800,
        sp.getString("deviceId","")!!.toLongOrNull()?:0L,sp.getString("username","")!!,sp.getString("password","")!!)
    /** Minutes added to the camera clock for display only. The 0.14 "-1 hour" flag becomes -60. */
    private fun readOffset():Int=if(sp.contains("timeOffsetMin"))sp.getInt("timeOffsetMin",0).coerceIn(-1440,1440)
        else if(sp.getBoolean("timeCorrection",false))-60 else 0
    fun configured()=camera.password.isNotBlank()&&camera.deviceId>0&&camera.host.isNotBlank()
    fun saveCamera(c:CameraConfig){sp.edit().putString("host",c.host).putString("port",c.port.toString()).putString("deviceId",c.deviceId.toString()).putString("username",c.username).putString("password",c.password).apply();camera=c}
    fun savePlayback(f:Int,offset:Int,high:Boolean,port:String,path:String,auth:Boolean){
        sp.edit().putInt("mp4Fps",f).putInt("timeOffsetMin",offset).putBoolean("timeCorrection",offset!=0).putBoolean("liveHigh",high)
            .putString("rtspPort",port).putString("rtspPath",path).putBoolean("rtspAuth",auth).apply()
        fps=f;timeOffsetMin=offset;liveHigh=high;rtspPort=port;rtspPath=path;rtspAuth=auth
    }
    fun savePreview(n:Int,l:String,a:String,b:String,isFast:Boolean,auto:Boolean,anim:Boolean,direct:Boolean){
        sp.edit().putInt("previewFrames",n).putString("previewLoop",l).putString("previewFrom",a).putString("previewTo",b)
            .putBoolean("previewFast",isFast).putBoolean("autoPreview",auto).putBoolean("galleryAnimation",anim).putBoolean("sdDirectPreview",direct).apply()
        frames=n;loop=l;fromS=a;toS=b;fast=isFast;autoPreview=auto;galleryAnimation=anim;sdDirect=direct
    }
    fun chooseTheme(t:Appearance){theme=t;ap.edit().putString("theme",t.name).apply()}
    fun chooseDynamic(v:Boolean){dynamic=v;ap.edit().putBoolean("dynamic",v).apply()}
    fun chooseCardSize(v:String){cardSize=v;ap.edit().putString("cardSize",v).apply()}
    fun setEnglish(v:Boolean){Lang.en=v;ap.edit().putString("lang",if(v)"en" else "it").apply()}
    fun options():PreviewOptions{
        fun num(s:String)=s.replace(',','.').toDoubleOrNull()
        return PreviewOptions(frames,num(loop)?:5.0,num(fromS)?:10.0,num(toS)?:60.0,fast)
    }
}

internal fun appearanceScheme(a:Appearance):ColorScheme{
    val bg=Color(a.bg);val panel=Color(a.panel);val accent=Color(a.accent);val ink=Color(a.ink);val on=Color(a.onAccent)
    val base=if(a.light)lightColorScheme() else darkColorScheme()
    val lift=Color.White
    return base.copy(
        primary=accent,onPrimary=on,
        primaryContainer=lerp(panel,accent,.35f),onPrimaryContainer=ink,
        secondary=accent,onSecondary=on,
        secondaryContainer=lerp(panel,accent,.22f),onSecondaryContainer=ink,
        tertiary=Color(0xFF5BD08A),onTertiary=Color(0xFF00210F),
        background=bg,onBackground=ink,
        surface=bg,onSurface=ink,
        surfaceVariant=panel,onSurfaceVariant=ink.copy(alpha=.78f),
        surfaceContainerLowest=bg,
        surfaceContainerLow=lerp(bg,panel,.5f),
        surfaceContainer=panel,
        surfaceContainerHigh=lerp(panel,lift,.05f),
        surfaceContainerHighest=lerp(panel,lift,.09f),
        outline=ink.copy(alpha=.55f),outlineVariant=ink.copy(alpha=.2f))
}

@Composable internal fun CamocchioTheme(theme:Appearance,dynamic:Boolean,content:@Composable ()->Unit){
    val ctx=LocalContext.current
    val scheme=if(dynamic&&Build.VERSION.SDK_INT>=31){
        if(theme.light)dynamicLightColorScheme(ctx) else dynamicDarkColorScheme(ctx)
    }else appearanceScheme(theme)
    MaterialTheme(colorScheme=scheme,shapes=Shapes(
        extraSmall=RoundedCornerShape(6.dp),small=RoundedCornerShape(10.dp),medium=RoundedCornerShape(16.dp),
        large=RoundedCornerShape(24.dp),extraLarge=RoundedCornerShape(32.dp)),content=content)
}

internal val LocalGreen=Color(0xFF34C77B)
