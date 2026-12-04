package com.archimede.drivenav

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import java.util.Locale
import java.time.LocalTime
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
@Composable internal fun RouteChoicePanel(choices:List<RouteChoice>,chosen:Int,onChoose:(Int)->Unit,onStart:()->Unit,onFilters:()->Unit,onClose:()->Unit,partial:Boolean,modifier:Modifier=Modifier){
 Column(modifier.verticalScroll(rememberScrollState()).padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
  Row(verticalAlignment=Alignment.CenterVertically){Text("Scegli itinerario",style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f));TextButton(onClick=onFilters){Text("Filtri")};TextButton(onClick=onClose){Text("Chiudi")}}
  choices.forEachIndexed{i,item->
   val p=item.route.preview
   Card(onClick={onChoose(i)},colors=CardDefaults.cardColors(containerColor=if(i==chosen)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)){
    Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
     RadioButton(selected=i==chosen,onClick=null)
     Column(Modifier.weight(1f)){
      Text(item.label,style=MaterialTheme.typography.titleMedium)
      Text(duration(p.seconds)+" · "+distance(p.metres),style=MaterialTheme.typography.titleLarge)
      Text("Arrivo stimato "+LocalTime.now().plusSeconds(p.seconds.toLong()).format(DateTimeFormatter.ofPattern("HH:mm"))+" · "+RouteChoices.tollLabel(item.route),style=MaterialTheme.typography.bodySmall)
     }
    }
   }
  }
  if(partial)Text("Una parte dei calcoli non è riuscita; confronto non completo.",style=MaterialTheme.typography.bodySmall)
  Text("Stime offline, senza traffico in tempo reale.",style=MaterialTheme.typography.bodySmall)
  Button(onClick=onStart,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text("Parti")}
 }
}
@Composable internal fun DepartureReminder(onDismiss:()->Unit,onStart:()->Unit){
 AlertDialog(onDismissRequest=onDismiss,title={Text("Pronto a partire?")},text={Column(verticalArrangement=Arrangement.spacedBy(14.dp)){Text("Controlla i fari",style=MaterialTheme.typography.titleLarge);Text("Allaccia la cintura",style=MaterialTheme.typography.titleLarge);Text("Verifica anche le cinture dei passeggeri.")}},confirmButton={Button(onClick=onStart,modifier=Modifier.heightIn(min=56.dp)){Text("Parti")}},dismissButton={TextButton(onClick=onDismiss){Text("Annulla")}})
}
