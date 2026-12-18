package it.daniele.v380android

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** 0.16: the six Mac palettes plus Material dark and Material light. Old 0.10–0.15 names are migrated. */
internal enum class Appearance(val title:String,val bg:Long,val panel:Long,val accent:Long,val ink:Long,val onAccent:Long,val light:Boolean=false) {
    PURPLE("Viola originale",0xff150728,0xff401067,0xffe747f5,0xfff6ecff,0xff2a0636),
    GREEN("Verde bosco",0xff06230d,0xff17562b,0xff83d548,0xffeaffef,0xff0b2a06),
    MAGENTA("Magenta",0xff350424,0xff7d125d,0xfff558cf,0xffffecf8,0xff3a0530),
    ORANGE("Arancio ambra",0xff401205,0xff94400d,0xffffba50,0xfffff3e6,0xff3d2000),
    BLUE("Blu indaco",0xff041b3e,0xff163d82,0xff49c9ff,0xffeaf4ff,0xff00243f),
    TEAL("Turchese petrolio",0xff032e32,0xff086e70,0xff5de0d1,0xffe6fffc,0xff00332f),
    DARK("Material scuro",0xff141218,0xff2b2930,0xffd0bcff,0xffe6e0e9,0xff381e72),
    LIGHT("Material chiaro",0xfffef7ff,0xffece6f0,0xff6750a4,0xff1d1b20,0xffffffff,true);
    companion object {
        fun from(name:String?):Appearance=when(name){"OLED"->DARK;"AMBER"->ORANGE;null->BLUE;else->entries.firstOrNull{it.name==name}?:BLUE}
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun ChoicePair(a:String,b:String,second:Boolean,change:(Boolean)->Unit){
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf(a,b).forEachIndexed { index,label ->
            SegmentedButton(selected=second==(index==1),onClick={change(index==1)},
                shape=SegmentedButtonDefaults.itemShape(index,2)) { Text(label) }
        }
    }
}
