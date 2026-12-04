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
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.platform.LocalContext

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
 val context=LocalContext.current
 val scope=rememberCoroutineScope()
 var showMap by remember{mutableStateOf(false)}
 var verifyText by remember{mutableStateOf<String?>(null)}
 var verifyProgress by remember{mutableFloatStateOf(0f)}
 var verifying by remember{mutableStateOf(false)}
 var verifyJob by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
 var query by remember{mutableStateOf("")}
 var results by remember{mutableStateOf<List<CityResult>>(emptyList())}
 var target by remember{mutableStateOf<CityResult?>(null)}
 var searchBusy by remember{mutableStateOf(false)}
 var searchError by remember{mutableStateOf<String?>(null)}
 LaunchedEffect(uri,revision){verifyText=null;showMap=false;target=null;results=emptyList()}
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
    Text("FIESTA NIGHT  /  0.2.1",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
    val selected=uri
    if(selected!=null && status?.error==null && status!=null){
     Button(onClick={showMap=!showMap},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text(if(showMap)"Chiudi mappa" else "Apri mappa offline")}
     if(showMap){
      OfflineMapPanel(store,selected,dark,target)
      OutlinedTextField(value=query,onValueChange={query=it},label={Text("Città o comune")},singleLine=true,modifier=Modifier.fillMaxWidth())
      Button(enabled=query.trim().length>=2&&!searchBusy,onClick={
       scope.launch {
        searchBusy=true;searchError=null;results=emptyList()
        try{results=withContext(Dispatchers.IO){CityCatalog(context,store,selected).search(query)};if(results.isEmpty())searchError="Nessuna località trovata"}
        catch(e:CancellationException){throw e}catch(_:Exception){searchError="Catalogo non leggibile o non compatibile"}finally{searchBusy=false}
       }
      },modifier=Modifier.fillMaxWidth()){Text(if(searchBusy)"Ricerca…" else "Cerca città")}
      searchError?.let{Text(it)}
      results.forEach{item->TextButton(onClick={target=item;results=emptyList()},modifier=Modifier.fillMaxWidth()){Text(CityDedup.label(item,results))}}
     }
    }
    Text("Libreria cartografica",style=MaterialTheme.typography.headlineSmall)
    Card(Modifier.fillMaxWidth()){
     Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
      Text(status?.label ?: if(uri==null)"Nessuna cartella selezionata" else "Lettura cartella…")
      Text(uri?.let{store.readablePath(it)} ?: "Scegli la cartella DriveNav, non la radice Download.")
      if(status?.error==null && status!=null)Text("Collegata · Accesso in lettura")
      Button(onClick={picker.launch(uri)},enabled=!verifying&&!searchBusy,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text("Seleziona cartella")}
      OutlinedButton(onClick={revision++},enabled=uri!=null&&!busy&&!verifying&&!searchBusy,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text("Aggiorna libreria")}
     }
    }
    if(selected!=null && status?.error==null && status!=null){
     OutlinedButton(enabled=!verifying,onClick={
      verifying=true;verifyProgress=0f;verifyText="Verifica manifest…"
      verifyJob=scope.launch{
       try{
        val verifier=DataVerifier(store,selected)
        val entries=withContext(Dispatchers.IO){verifier.entries()}
        var done=0L;val total=entries.sumOf{it.bytes}
        entries.forEachIndexed{i,e->
         verifyText="Verifica "+(i+1)+"/"+entries.size+" · "+e.name
         withContext(Dispatchers.IO){verifier.check(e){n->verifyProgress=((done+n).toDouble()/total).toFloat().coerceIn(0f,1f)}}
         done+=e.bytes
        }
        verifyText="Checksum coerenti con il manifest: "+entries.size+" file"
       }catch(e:CancellationException){verifyText="Verifica annullata";throw e}
        catch(_:Exception){verifyText="Verifica non riuscita: dati mancanti o checksum diversi"}
       finally{verifying=false}
      }
     },modifier=Modifier.fillMaxWidth()){Text("Verifica integrità dati")}
     if(verifying){LinearProgressIndicator(progress={verifyProgress},modifier=Modifier.fillMaxWidth());TextButton(onClick={verifyJob?.cancel()}){Text("Annulla verifica")}}
     verifyText?.let{Text(it)}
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
    Text("Conteggi per nome ed estensione. La verifica SHA-256 confronta il manifest locale: non prova autenticità o copertura.",style=MaterialTheme.typography.bodySmall)
    Text("Tema",style=MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
     listOf("light" to "Chiaro","dark" to "Scuro","auto" to "Auto").forEach{(key,label)->FilterChip(selected=theme==key,onClick={theme=key;store.setTheme(key)},label={Text(label)})}
    }
    Text("Versione di collaudo mappa e città. GPS, indirizzi dettagliati, routing e voce non ancora attivi. Nessuna rete né accesso generale alla memoria.",style=MaterialTheme.typography.bodyMedium)
   }
  }
 }
}
