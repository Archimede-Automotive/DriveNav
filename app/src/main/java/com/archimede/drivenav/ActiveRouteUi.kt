package com.archimede.drivenav
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable internal fun ActiveRoutePanel(destination:String,route:RoutePreview?,onEnd:()->Unit){
 Surface(color=MaterialTheme.colorScheme.surface,tonalElevation=3.dp,shape=MaterialTheme.shapes.extraLarge){
  Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
   Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
    Column(Modifier.weight(1f)){
     Text(destination,style=MaterialTheme.typography.titleMedium,maxLines=2)
     if(route!=null)Text(duration(route.seconds)+" · "+distance(route.metres),style=MaterialTheme.typography.headlineSmall)
     Text("Stima alla partenza",style=MaterialTheme.typography.labelMedium)
    }
    OutlinedButton(onClick=onEnd,modifier=Modifier.heightIn(min=56.dp)){Text("Termina")}
   }
   Text("Anteprima percorso · indicazioni di svolta non attive",style=MaterialTheme.typography.bodySmall)
  }
 }
}
@Composable internal fun EndRouteDialog(destination:String,onContinue:()->Unit,onEnd:()->Unit){
 AlertDialog(onDismissRequest=onContinue,title={Text("Terminare il percorso?")},
  text={Text(if(destination.isBlank())"Tornerai alla mappa. Il GPS resterà attivo." else "Interrompere il percorso verso "+destination+"? Il GPS resterà attivo.")},
  confirmButton={Button(onClick=onEnd,modifier=Modifier.heightIn(min=48.dp)){Text("Termina")}},
  dismissButton={TextButton(onClick=onContinue,modifier=Modifier.heightIn(min=48.dp)){Text("Continua")}})
}
