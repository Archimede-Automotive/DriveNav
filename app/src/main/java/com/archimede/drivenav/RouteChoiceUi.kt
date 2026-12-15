package com.archimede.drivenav

import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import java.util.Locale
import java.time.ZonedDateTime
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter

internal fun duration(seconds:Int):String{
 val min=(seconds+59)/60
 return if(min>=60)"${min/60} h ${min%60} min" else "$min min"
}
internal fun distance(metres:Int)=if(metres<1000)"$metres m" else String.format(Locale.ITALY,"%.1f km",metres/1000.0)
@Composable internal fun RoutePreferences(prefs:RoutePrefs,onChange:(RoutePrefs)->Unit){
 Column{
  listOf("Evita pedaggi" to prefs.toll,"Evita autostrade" to prefs.motorway,"Evita traghetti" to prefs.ferry,"Evita sterrati (preferenza)" to prefs.unpaved).forEachIndexed{i,(label,value)->
   Row(Modifier.fillMaxWidth().heightIn(min=56.dp).clickable{onChange(when(i){0->prefs.copy(toll=!value);1->prefs.copy(motorway=!value);2->prefs.copy(ferry=!value);else->prefs.copy(unpaved=!value)})}.padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
    Text(label,modifier=Modifier.weight(1f));Switch(checked=value,onCheckedChange=null)
   }
  }
 }
}
internal fun routeColor(index:Int):String=when(index){0->"#4B9DFF";1->"#F06470";else->"#E6B650"}
@Composable internal fun RouteChoicePanel(choices:List<RouteChoice>,chosen:Int,onChoose:(Int)->Unit,onStart:()->Unit,onFilters:()->Unit,onClose:()->Unit,partial:Boolean,calculating:Boolean,modifier:Modifier=Modifier){
 var now by remember{mutableStateOf(ZonedDateTime.now())}
 LaunchedEffect(Unit){while(true){now=ZonedDateTime.now();delay(15_000L)}}
 val fastest=choices.minOfOrNull{it.route.preview.seconds}
 val shortest=choices.minOfOrNull{it.route.preview.metres}
 val clock=remember{DateTimeFormatter.ofPattern("HH:mm",Locale.ITALY)}
 Column(modifier.padding(horizontal=12.dp,vertical=6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
  Row(verticalAlignment=Alignment.CenterVertically){Text("Scegli itinerario",style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f));TextButton(onClick=onFilters){Text("Filtri")};TextButton(onClick=onClose){Text("Chiudi")}}
  Column(Modifier.weight(1f,false).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
   choices.forEachIndexed{i,item->
    val p=item.route.preview
    val accent=Color(android.graphics.Color.parseColor(routeColor(i)))
    Surface(onClick={onChoose(i)},shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surface,border=BorderStroke(if(i==chosen)2.dp else 1.dp,if(i==chosen)accent else MaterialTheme.colorScheme.outlineVariant)){
     Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
      Box(Modifier.size(12.dp).background(accent,CircleShape))
      Column(Modifier.weight(1f)){
       Text(item.label,style=MaterialTheme.typography.labelLarge)
       Text(duration(p.seconds)+" · "+distance(p.metres),style=MaterialTheme.typography.titleMedium)
       if(!partial&&!calculating&&item.label=="Ottimale")Text("Il più breve e il più veloce tra i risultati",style=MaterialTheme.typography.bodySmall)
       Text("Arrivo "+now.plusSeconds(p.seconds.toLong()).format(clock)+
        if(now.plusSeconds(p.seconds.toLong()).toLocalDate()!=now.toLocalDate())" ("+now.plusSeconds(p.seconds.toLong()).format(DateTimeFormatter.ofPattern("dd/MM"))+")" else "",
        style=MaterialTheme.typography.bodySmall)
       Text(RouteChoices.tollLabel(item.route),style=MaterialTheme.typography.bodySmall,
        color=if(item.route.paid)Color(0xFFE6B650) else MaterialTheme.colorScheme.onSurfaceVariant)
       if(!partial&&!calculating){
        val extraSeconds=fastest?.let{p.seconds-it}?:0
        val extraMetres=shortest?.let{p.metres-it}?:0
        val differences=listOfNotNull(
         if(extraSeconds>0)"+"+duration(extraSeconds)+" rispetto al veloce" else null,
         if(extraMetres>0)"+"+distance(extraMetres)+" rispetto al breve" else null)
        if(differences.isNotEmpty())Text(differences.joinToString(" · "),style=MaterialTheme.typography.bodySmall)
       }
      }
      RadioButton(selected=i==chosen,onClick=null,colors=RadioButtonDefaults.colors(selectedColor=accent))
     }
    }
   }
   if(calculating){LinearProgressIndicator(Modifier.fillMaxWidth());Text("Ricerca alternative… Puoi già partire.",style=MaterialTheme.typography.bodySmall)}
   else if(partial)Text("Confronto parziale",style=MaterialTheme.typography.bodySmall)
   Text("Confronto dei percorsi trovati · stime offline, senza traffico live",style=MaterialTheme.typography.bodySmall)
  }
  val selected=choices.getOrNull(chosen)
  if(selected!=null)Button(onClick=onStart,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text("Parti · "+duration(selected.route.preview.seconds))}
 }
}
