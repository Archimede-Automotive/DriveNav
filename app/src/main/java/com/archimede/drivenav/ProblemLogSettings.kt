package com.archimede.drivenav

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private const val PREFS="problem-log"
internal fun restoreProblemLog(context:Context){
 ProblemLog.setEnabled(context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getBoolean("enabled",false))
}

@Composable internal fun ProblemLogSettings(){
 val context=LocalContext.current
 var enabled by remember{mutableStateOf(ProblemLog.enabled)}
 var message by remember{mutableStateOf<String?>(null)}
 val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){uri->
  if(uri!=null)message=runCatching{
   val version=context.packageManager.getPackageInfo(context.packageName,0).versionName
   context.contentResolver.openOutputStream(uri,"wt")!!.use{it.write(ProblemLog.export("DriveNav "+version).toByteArray())}
   "Registro salvato"
  }.getOrDefault("Salvataggio non riuscito")
 }
 ListItem(headlineContent={Text("Registro problemi")},supportingContent={Text("Conserva in memoria gli ultimi 15 minuti di navigazione (posizioni e destinazione). Niente viene inviato. Si perde se l’app viene chiusa dal sistema.")},
  trailingContent={Switch(enabled,{value->
   enabled=value;ProblemLog.setEnabled(value);message=null
   context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putBoolean("enabled",value).apply()
  })})
 if(enabled)Button(onClick={if(ProblemLog.size()==0)message="Ancora nessun dato: avvia la navigazione" else save.launch("DriveNav-problema.txt")},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text("Segnala problema · salva file")}
 message?.let{Text(it)}
}
