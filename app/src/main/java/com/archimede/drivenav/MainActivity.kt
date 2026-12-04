package com.archimede.drivenav

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity:ComponentActivity(){
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  val store=LibraryStore(this)
  setContent { DriveNavScreen(store) }
 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun DriveNavScreen(store:LibraryStore){
 var uri by remember{mutableStateOf(store.selected())}
 var revision by remember{mutableIntStateOf(0)}
 var status by remember{mutableStateOf<LibraryStatus?>(null)}
 var busy by remember{mutableStateOf(false)}
 var error by remember{mutableStateOf<String?>(null)}
 var theme by remember{mutableStateOf(store.theme())}
 val dark=when(theme){"dark"->true;"light"->false;else->isSystemInDarkTheme()}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){ selected ->
  if(selected!=null){
   runCatching{store.select(selected)}.onSuccess{uri=selected;revision++;error=null}.onFailure{error="Accesso persistente non disponibile. Riprova con una cartella locale."}
  }
 }
 LaunchedEffect(uri,revision){
  status=null
  val selected=uri
  if(selected!=null){
   busy=true
   try { status=withContext(Dispatchers.IO){store.scan(selected)} } finally {busy=false}
  }
 }
 val colors=if(dark) darkColorScheme(primary=Color(0xFFF06470),background=Color(0xFF0E0E10),surface=Color(0xFF1B1C20),onSurface=Color(0xFFE5E5E8)) else lightColorScheme(primary=Color(0xFFB91C30))
 MaterialTheme(colorScheme=colors){
  Scaffold(topBar={TopAppBar(title={Text("DriveNav • Sport Edition")})}){padding->
   Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
    Text("FIESTA NIGHT  /  0.1.0",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
    Text("Libreria cartografica",style=MaterialTheme.typography.headlineSmall)
    Card(Modifier.fillMaxWidth()){
     Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
      Text(status?.label ?: if(uri==null)"Nessuna cartella selezionata" else "Lettura cartella…")
      Text("Scegli la cartella DriveNav, non la radice Download.")
      Button(onClick={picker.launch(uri)},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text("Seleziona cartella")}
      OutlinedButton(onClick={revision++},enabled=uri!=null&&!busy,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text("Aggiorna libreria")}
     }
    }
    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
    status?.error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
    val labels=mapOf("maps" to "Mappe offline","routing" to "Segmenti RD5","cities" to "Catalogo città","search" to "Indirizzi e attività","voices" to "Voci (riservato)","metadata" to "Metadati")
    LibraryPolicy.folders.forEach { folder ->
     val info=status?.folders?.firstOrNull{it.name==folder}
     ListItem(headlineContent={Text(labels[folder] ?: folder)},supportingContent={Text(when{info==null->"Da configurare";!info.present->"Cartella non rilevata";folder=="voices"->"Cartella presente · supporto futuro";else->"${info.files} file candidati"+if(info.limited)" · scansione limitata" else ""})})
     HorizontalDivider()
    }
    Text("I file sono rilevati per nome ed estensione, al primo livello. Integrità, contenuto, copertura e compatibilità non ancora verificati.",style=MaterialTheme.typography.bodySmall)
    Text("Tema",style=MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
     listOf("light" to "Chiaro","dark" to "Scuro","auto" to "Auto").forEach{(key,label)->FilterChip(selected=theme==key,onClick={theme=key;store.setTheme(key)},label={Text(label)})}
    }
    Text("Versione di collaudo della libreria. Navigazione, GPS e motori offline non ancora attivi. Nessun accesso generale alla memoria e nessuna rete.",style=MaterialTheme.typography.bodyMedium)
   }
  }
 }
}
