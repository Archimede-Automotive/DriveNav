package com.archimede.drivenav
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable internal fun ActiveRoutePanel(destination:String,progress:RouteProgress?,state:ProgressState,onEnd:()->Unit,onRecalculate:()->Unit){
 Surface(color=MaterialTheme.colorScheme.surface,tonalElevation=3.dp,shape=MaterialTheme.shapes.extraLarge){
  Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
   Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
    Column(Modifier.weight(1f)){
     Text(destination,style=MaterialTheme.typography.titleMedium,maxLines=1)
     if(state==ProgressState.ON_ROUTE&&progress!=null){
      Text(duration(progress.seconds)+" · "+distance(progress.metres),style=MaterialTheme.typography.headlineSmall)
      Text("Arrivo stimato "+LocalTime.now().plusSeconds(progress.seconds.toLong()).format(DateTimeFormatter.ofPattern("HH:mm")),style=MaterialTheme.typography.labelLarge)
     }else{
      Text("— min · — km",style=MaterialTheme.typography.headlineSmall)
      Text(if(state==ProgressState.OFF_ROUTE)"Fuori percorso" else "In attesa di GPS preciso",style=MaterialTheme.typography.labelLarge)
     }
    }
    OutlinedButton(onClick=onEnd,modifier=Modifier.heightIn(min=56.dp)){Text("Termina")}
   }
   if(state==ProgressState.OFF_ROUTE)Button(onClick=onRecalculate,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Ricalcola da fermo")}
   Text("Stime offline · svolte non ancora attive",style=MaterialTheme.typography.bodySmall)
  }
 }
}
@Composable internal fun EndRouteDialog(destination:String,onContinue:()->Unit,onEnd:()->Unit){
 AlertDialog(onDismissRequest=onContinue,title={Text("Terminare il percorso?")},
  text={Text(if(destination.isBlank())"Tornerai alla mappa. Il GPS resterà attivo." else "Interrompere il percorso verso "+destination+"? Il GPS resterà attivo.")},
  confirmButton={Button(onClick=onEnd,modifier=Modifier.heightIn(min=48.dp)){Text("Termina")}},
  dismissButton={TextButton(onClick=onContinue,modifier=Modifier.heightIn(min=48.dp)){Text("Continua")}})
}
