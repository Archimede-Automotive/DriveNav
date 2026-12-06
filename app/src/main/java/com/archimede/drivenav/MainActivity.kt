package com.archimede.drivenav

import android.os.Bundle
import android.Manifest
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import org.maplibre.android.camera.CameraPosition

class MainActivity:ComponentActivity(){
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  val store=LibraryStore(this)
  val session=ViewModelProvider(this)[RouteSession::class.java]
  setContent { DriveNavScreen(store,session){moveTaskToBack(true)} }
 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun DriveNavScreen(store:LibraryStore,session:RouteSession,minimize:()->Unit){
 var uri by remember{mutableStateOf(store.selected())}
 var revision by remember{mutableIntStateOf(0)}
 var status by remember{mutableStateOf<LibraryStatus?>(null)}
 var busy by remember{mutableStateOf(false)}
 var error by remember{mutableStateOf<String?>(null)}
 var theme by remember{mutableStateOf(store.theme())}
 var screen by rememberSaveable{mutableStateOf("map")}
 var verifyText by remember{mutableStateOf<String?>(null)}
 var verifyProgress by remember{mutableFloatStateOf(0f)}
 var verifying by remember{mutableStateOf(false)}
 var verifyJob by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
 var target by session.target
 var routePrefs by remember{mutableStateOf(store.routePrefs())}
 var draftPrefs by remember{mutableStateOf(routePrefs)}
 var routeGeneration by session.routeGeneration
 var reminder by remember{mutableStateOf(store.reminder())}
 var routes by session.routes
 var chosen by session.chosen
 var routeBusy by session.routeBusy
 var routeError by session.routeError
 var routePartial by session.routePartial
 var routeJob by session.routeJob
 var filterDialog by remember{mutableStateOf(false)}
 var departurePulse by remember{mutableIntStateOf(0)}
 var routeFollowing by session.routeFollowing
 var endDialog by remember{mutableStateOf(false)}
 var overview by session.overview
 var arrivalNotice by session.arrivalNotice
 var gestureActive by remember{mutableStateOf(false)}
 var showDrivingControls by remember{mutableStateOf(false)}
 var lastReroute by remember{mutableLongStateOf(-60_000L)}
 var headingUp by remember{mutableStateOf(store.headingUp())}
 var autoZoom by remember{mutableStateOf(store.autoZoom())}
 var zoomButtons by remember{mutableStateOf(store.zoomButtons())}
 var perspective by remember{mutableStateOf(store.perspective())}
 var camera by remember{mutableStateOf<CameraPosition?>(null)}
 val scope=rememberCoroutineScope()
 val context=LocalContext.current
 val voice=rememberOfflineVoice(context)
 var voiceEnabled by remember{mutableStateOf(store.voiceEnabled())}
 var voiceVolume by remember{mutableFloatStateOf(store.voiceVolume())}
 var speedWarningEnabled by remember{mutableStateOf(store.speedWarning())}
 var gpsEnabled by rememberSaveable{mutableStateOf(store.gpsEnabled(preciseGpsAllowed(context)))}
 var pendingRoute by remember{mutableStateOf(false)}
 var gestureTick by remember{mutableIntStateOf(0)}
 var gpsPermission by remember{mutableStateOf(preciseGpsAllowed(context))}
 var following by rememberSaveable{mutableStateOf(gpsEnabled)}
 var recenter by remember{mutableIntStateOf(0)}
 val locationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){result->
  gpsPermission=result[Manifest.permission.ACCESS_FINE_LOCATION]==true || preciseGpsAllowed(context)
  if(gpsPermission){gpsEnabled=true;store.setGpsEnabled(true);if(!pendingRoute){following=true;recenter++}}
  else{gpsEnabled=false;store.setGpsEnabled(false);pendingRoute=false;routeError="Posizione precisa non autorizzata."}
 }
 val gps=rememberGps(gpsEnabled,gpsPermission)
 val latestFix by rememberUpdatedState(gps.fix)
 val activePreview=if(routeFollowing)routes.getOrNull(chosen)?.route?.preview else null
 var routeProgress by session.routeProgress
 var progressState by session.progressState
 val tracker=remember(activePreview){activePreview?.let{RouteProgressTracker(it)}}
 var deviation by remember(activePreview){mutableStateOf(DeviationEvidence())}
 val rawManeuver=if(progressState==ProgressState.ON_ROUTE && !routeBusy && gps.fix!=null&&session.trackedPreview===activePreview)tracker?.maneuver(routeProgress) else null
 var exitInfo by remember(activePreview,rawManeuver?.hint?.index){mutableStateOf<HighwayExit?>(null)}
 val maneuver=rawManeuver?.let{it.copy(hint=it.hint.copy(highway=exitInfo))}
 val roadLimit=if(progressState==ProgressState.ON_ROUTE&&session.trackedPreview===activePreview&&gps.fix!=null)tracker?.limit(routeProgress)else null
 val speedWarning=remember(activePreview,speedWarningEnabled){SpeedWarning()}
 LaunchedEffect(roadLimit,gps.fix,routeProgress?.elapsedNanos,progressState,speedWarningEnabled,voiceEnabled){
  val fix=gps.fix
  if(speedWarningEnabled&&voiceEnabled&&fix!=null){
   if(progressState!=ProgressState.ON_ROUTE)speedWarning.observe(null,null,fix.elapsedNanos)
   else if(routeProgress?.elapsedNanos==fix.elapsedNanos&&speedWarning.observe(roadLimit,gps.kmh,fix.elapsedNanos)&&!voice.busy)voice.speak("Limite di velocità superato.",voiceVolume)
  }
 }
 val guidance=remember(activePreview){VoiceGuidance()}
 LaunchedEffect(activePreview,maneuver,gps.fix,voice.ready,voice.busy,voiceEnabled,voiceVolume,screen,routeBusy,endDialog){
  if(routeFollowing&&session.trackedPreview===activePreview&&screen=="map"&&voiceEnabled&&voice.ready&&!voice.busy&&!routeBusy&&!endDialog&&progressState==ProgressState.ON_ROUTE&&routeProgress?.elapsedNanos==gps.fix?.elapsedNanos){
   guidance.candidate(maneuver,gps.fix?.speed)?.let{if(voice.speak(it.text,voiceVolume))guidance.mark(it)}
  }
 }
 LaunchedEffect(tracker,gps.fix,screen){
  if(session.trackedPreview!==activePreview){session.trackedPreview=activePreview;routeProgress=null;progressState=ProgressState.WAITING}
  val t=tracker?:return@LaunchedEffect
  val fix=gps.fix
  if(screen!="map"||fix==null||fix.accuracy>35f){deviation=DeviationEvidence();progressState=ProgressState.WAITING;return@LaunchedEffect}
  val previousProgress=routeProgress
  val (match,clear)=withContext(Dispatchers.Default){val m=t.match(fix,previousProgress);m to (m==null&&t.clearDeviation(fix,previousProgress))}
  if(match==null){
   deviation=deviation.observe(fix.elapsedNanos,fix.accuracy,clear)
   progressState=if(deviation.confirmed)ProgressState.OFF_ROUTE else ProgressState.VERIFYING
  }else{
   if(routeFollowing&&routeBusy&&(progressState==ProgressState.OFF_ROUTE||progressState==ProgressState.VERIFYING)){
    routeGeneration++;routeJob?.cancel();routeBusy=false;routeError=null
   }
   deviation=DeviationEvidence();routeProgress=match;progressState=ProgressState.ON_ROUTE
  }
 }
 LaunchedEffect(routeFollowing,following,overview,gestureTick,gestureActive,screen,endDialog,showDrivingControls){
  if(routeFollowing&&!gestureActive&&screen=="map"&&!endDialog&&(showDrivingControls||!following||overview)){
   delay(10_000L);showDrivingControls=false;overview=false;if(!following&&gpsEnabled){following=true;recenter++}
  }
 }
 fun showControls(){if(routeFollowing){showDrivingControls=true;gestureTick++}}
 fun showOverview(){if(routeFollowing){showControls();gestureActive=false;overview=true;following=false;gestureTick++}}
 fun locate(){
  overview=false;gestureActive=false;showDrivingControls=false;gpsEnabled=true;store.setGpsEnabled(true);following=true;recenter++
  gpsPermission=preciseGpsAllowed(context)
  if(!gpsPermission)locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))
 }
 fun clearRoute(){voice.stop();pendingRoute=false;endDialog=false;overview=false;gestureActive=false;showDrivingControls=false;arrivalNotice=null;departurePulse=0;routeGeneration++;routeJob?.cancel();routeBusy=false;routes=emptyList();chosen=0;routeFollowing=false;routeError=null;routePartial=false;routeProgress=null;progressState=ProgressState.WAITING;session.trackedPreview=null}
 fun calculateRoute(){
  val destination=target?:return
  val from=gps.fix
  val tree=uri
  if(from==null||from.accuracy>35f){
   if(!pendingRoute){pendingRoute=true;gpsEnabled=true;store.setGpsEnabled(true);gpsPermission=preciseGpsAllowed(context);routeError=null
    if(!gpsPermission)locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))}
   return
  }
  if(tree==null)return
  clearRoute();following=false;routeBusy=true
  val generation=routeGeneration
  val prefs=routePrefs
  routeJob=session.viewModelScope.launch{
   try{
    val result=DriveRouter(context.applicationContext,store).calculate(tree,RoutePoint(from.lat,from.lon),RoutePoint(destination.lat,destination.lon),prefs,onUpdate={batch->
     session.viewModelScope.launch{if(generation==routeGeneration && !routeFollowing){val selected=routes.getOrNull(chosen)?.route?.preview;routes=batch.choices;chosen=routes.indexOfFirst{it.route.preview==selected}.coerceAtLeast(0);routePartial=true}}
    })
    if(generation==routeGeneration){val selected=routes.getOrNull(chosen)?.route?.preview;routes=result.choices;chosen=routes.indexOfFirst{it.route.preview==selected}.coerceAtLeast(0);routeError=result.error;routePartial=result.partial}
   }finally{if(generation==routeGeneration)routeBusy=false}
  }
 }
 LaunchedEffect(pendingRoute,gps.fix,screen){if(pendingRoute&&screen=="map"&&gps.fix?.let{it.accuracy<=35f}==true)calculateRoute()}
 LaunchedEffect(pendingRoute){if(pendingRoute){delay(45000);pendingRoute=false;routeError="Posizione non ancora precisa. Riprova all’aperto con GPS attivo."}}
 fun startRoute(){
  if(routes.isEmpty())return
  // Starting the selected first result cancels only the optional comparisons.
  routeGeneration++;routeJob?.cancel();routeBusy=false
  routes=listOf(routes[chosen]);chosen=0;routeFollowing=true;overview=false;showDrivingControls=false;following=true;arrivalNotice=null;recenter++;lastReroute=-60_000L
  if(reminder){departurePulse++;voice.speak("Controlla i fari e allaccia le cinture.",voiceVolume)}
 }
 fun reroute(){
  val destination=target?:return
  val from=gps.fix?:return
  val tree=uri?:return
  if(!routeFollowing||routeBusy||from.accuracy>25f)return
  lastReroute=SystemClock.elapsedRealtime()
  if(voiceEnabled&&routeError==null)voice.speak("Ricalcolo del percorso.",voiceVolume,true)
  val previous=routes.getOrNull(chosen)?.route
  val prefs=if(previous!=null && !previous.paid && previous.tagsComplete)routePrefs.copy(toll=true) else routePrefs
  val generation=++routeGeneration
  routeBusy=true;routeError=null
  routeJob=session.viewModelScope.launch{
   try{
    val result=DriveRouter(context.applicationContext,store).calculate(tree,RoutePoint(from.lat,from.lon),RoutePoint(destination.lat,destination.lon),prefs,single=true,shortOnly=previous?.origin=="distance")
    if(generation==routeGeneration && routeFollowing){
     val choice=result.choices.firstOrNull()
     val now=SystemClock.elapsedRealtimeNanos()
     val recent=GpsPolicy.fresh(latestFix,now)?.takeIf{now-it.elapsedNanos<=3_000_000_000L}
     val newPreview=choice?.route?.preview
     val validated=if(newPreview!=null&&recent!=null)withContext(Dispatchers.Default){RouteProgressTracker(newPreview).match(recent,null)}else null
     if(generation==routeGeneration&&routeFollowing){
      if(choice!=null&&newPreview!=null&&validated!=null&&latestFix?.elapsedNanos?.let{it-validated.elapsedNanos in 0L..1_500_000_000L}==true){
       session.trackedPreview=newPreview;routeProgress=validated;progressState=ProgressState.ON_ROUTE;routes=listOf(choice);chosen=0;routePartial=result.partial;routeError=null
      }else if(progressState!=ProgressState.ON_ROUTE)routeError="Nuovo percorso non ancora agganciato · riprovo"
     }
    }
   }finally{if(generation==routeGeneration){routeBusy=false;lastReroute=SystemClock.elapsedRealtime()}}
  }
 }
 LaunchedEffect(routeFollowing,progressState,gps.fix,routeBusy,endDialog){
  if(routeFollowing && !endDialog && progressState==ProgressState.OFF_ROUTE && !routeBusy && SystemClock.elapsedRealtime()-lastReroute>=10_000L)reroute()
 }
 fun endRoute(){clearRoute();target=null;following=gpsEnabled;recenter++}
 var arrivalEvidence by remember(activePreview){mutableStateOf(ArrivalEvidence())}
 LaunchedEffect(activePreview,gps.fix,routeProgress,progressState,routeBusy,screen){
  val preview=activePreview
  val fix=gps.fix
  val progress=routeProgress
  if(!routeFollowing||preview==null||fix==null||progressState!=ProgressState.ON_ROUTE||routeBusy||screen!="map"){
   arrivalEvidence=ArrivalEvidence();return@LaunchedEffect
  }
  // Wait for the progress calculation associated with this exact GPS fix.
  if(progress==null||progress.elapsedNanos!=fix.elapsedNanos)return@LaunchedEffect
  val endpoint=preview.points.lastOrNull()?:return@LaunchedEffect
  arrivalEvidence=arrivalEvidence.observe(fix,progress,endpoint,SystemClock.elapsedRealtimeNanos())
  if(arrivalEvidence.confirmed && routeFollowing){
   val destination=target
   val nearPin=destination!=null && ArrivalPolicy.distance(endpoint,RoutePoint(destination.lat,destination.lon))<=60.0
   val title=if(nearPin)"Sei arrivato!" else "Fine del percorso"
   val message=if(nearPin)"Sei arrivato a destinazione." else "Sei arrivato al termine del percorso, vicino alla destinazione."
   val name=destination?.name.orEmpty()
   endRoute()
   arrivalNotice=ArrivalNotice(title,name,SystemClock.elapsedRealtime()+5000L)
   if(voiceEnabled)voice.speak(message,voiceVolume,true)
  }
 }
 LaunchedEffect(arrivalNotice){
  val notice=arrivalNotice?:return@LaunchedEffect
  delay((notice.untilMillis-SystemClock.elapsedRealtime()).coerceAtLeast(0L))
  if(arrivalNotice==notice)arrivalNotice=null
 }
 var importing by remember{mutableStateOf(false)}
 var importProgress by remember{mutableFloatStateOf(0f)}
 var importMessage by remember{mutableStateOf<String?>(null)}
 var importJob by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
 var showCredit by rememberSaveable{mutableStateOf(true)}
 LaunchedEffect(Unit){delay(6500);showCredit=false}
 fun importLibrary(source:android.net.Uri,zip:Boolean){
  if(importing || verifying)return
  importing=true;importProgress=0f;importMessage="Preparazione libreria…"
  importJob=scope.launch{
   try{
    val installer=LibraryInstaller(context,store)
    val root=withContext(Dispatchers.IO){
     val progress:(String,Float)->Unit={label,value->importMessage=label;importProgress=value}
     if(zip)installer.fromZip(source,progress) else installer.fromFolder(source,progress)
    }
    uri=store.activateManaged(root);revision++;importMessage="Libreria installata e verificata. Prova mappa e ricerca in modalità aereo prima di rimuovere i file originali."
   }catch(e:CancellationException){importMessage="Importazione annullata. Dati precedenti conservati.";throw e}
   catch(e:Exception){importMessage="Importazione non riuscita: "+(e.message?.take(160)?:"controlla spazio e pacchetto")+". Dati precedenti conservati."}
   finally{importing=false}
  }
 }
 val zipPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){file->if(file!=null)importLibrary(file,true)}
 val solar=rememberSolarSchedule(gps.fix,gpsEnabled)
 val dark=SolarTheme.dark(theme,solar.now,solar.day,isSystemInDarkTheme())
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){ selected ->
  if(selected!=null){
   runCatching{store.select(selected)}.onSuccess{uri=selected;revision++;error=null;target=null;camera=null}.onFailure{error="Accesso persistente non disponibile. Riprova con una cartella locale."}
  }
 }
 LaunchedEffect(uri,revision){
  val libraryKey=uri?.toString()
  if(session.libraryKey!=libraryKey || revision!=0){clearRoute();target=null;camera=null}
  session.libraryKey=libraryKey;status=null;verifyText=null
  val selected=uri
  if(selected!=null){
   busy=true
   try { status=withContext(Dispatchers.IO){store.scan(selected)} } finally {busy=false}
  }
 }
 val selected=uri
 val connected=selected!=null && status!=null && status?.error==null
 BackHandler(screen!="map"||routeFollowing||routeBusy){if(!importing){if(screen!="map")screen="map" else if(routeFollowing)endDialog=true else minimize()}}
 val colors=if(dark) darkColorScheme(primary=Color(0xFFF06470),onPrimary=Color(0xFF211015),background=Color(0xFF0E0E10),surface=Color(0xFF1B1C20),onSurface=Color(0xFFE5E5E8)) else lightColorScheme(primary=Color(0xFFB91C30),onPrimary=Color.White)
 MaterialTheme(colorScheme=colors){
  if(filterDialog)AlertDialog(onDismissRequest={filterDialog=false},title={Text("Preferenze itinerario")},text={RoutePreferences(draftPrefs){draftPrefs=it}},confirmButton={Button(onClick={routePrefs=draftPrefs;store.setRoutePrefs(routePrefs);filterDialog=false;clearRoute();calculateRoute()}){Text("Calcola")}},dismissButton={TextButton(onClick={filterDialog=false}){Text("Chiudi")}})
  if(endDialog)EndRouteDialog(target?.name.orEmpty(),routeProgress,dark,{endDialog=false},{endRoute()})
  Scaffold(contentWindowInsets=WindowInsets.systemBars.union(WindowInsets.displayCutout)){padding->
   val body=Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
   when(screen){
    "search"->if(selected!=null && connected){
     SearchScreen(store,selected,body,gps.fix?.let{RoutePoint(it.lat,it.lon)},{screen="map"}){item->clearRoute();target=item;following=false;camera=null;screen="map";calculateRoute()}
    }else{
     Column(body.padding(16.dp)){Text("Libreria non disponibile");Button(onClick={screen="settings"}){Text("Impostazioni")}}
    }
    "settings"->Column(body){
     TopAppBar(title={Text("Impostazioni")},navigationIcon={TextButton(onClick={screen="map"},enabled=!importing,modifier=Modifier.heightIn(min=48.dp)){Text("Indietro")}})
     Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
      Text("Libreria cartografica",style=MaterialTheme.typography.titleLarge)
      Card(Modifier.fillMaxWidth()){
       Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(status?.label ?: if(uri==null)"Nessuna cartella selezionata" else "Lettura cartella…",style=MaterialTheme.typography.titleMedium)
        Text(uri?.let{store.readablePath(it)} ?: "Collega la cartella DriveNav estratta sul dispositivo.")
        if(connected)Text("Collegata · Accesso in lettura")
        Button(onClick={picker.launch(uri?.takeUnless{store.isManaged(it)})},enabled=!verifying&&!importing,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text(if(uri==null)"Collega cartella" else "Cambia cartella")}
        OutlinedButton(onClick={revision++},enabled=uri!=null&&!busy&&!verifying&&!importing,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text("Aggiorna libreria")}
       }
      }
      Text("Installazione offline",style=MaterialTheme.typography.titleLarge)
      if(connected && selected!=null && !store.isManaged(selected)){
       Text("Importa i dati già presenti senza riscaricarli. La mappa privata già verificata viene riutilizzata se possibile. Serve spazio temporaneo per i file mancanti.")
       Button(onClick={importLibrary(selected,false)},enabled=!importing&&!verifying,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text("Installa libreria esistente")}
      }
      OutlinedButton(onClick={zipPicker.launch(arrayOf("application/zip","application/x-zip-compressed","application/octet-stream"))},enabled=!importing&&!verifying,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text("Importa ZIP da Drive o file")}
      Text("Scegli il pacchetto Italia completo dal selettore Android. La libreria viene conservata nella memoria privata dell'app; non è inclusa nell'APK. Non eliminare la sorgente fino a verifica offline.",style=MaterialTheme.typography.bodySmall)
      if(importing){
       if(importProgress<0f)LinearProgressIndicator(Modifier.fillMaxWidth()) else LinearProgressIndicator(progress={importProgress.coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
       TextButton(onClick={importJob?.cancel()}){Text("Annulla importazione")}
      }
      importMessage?.let{Text(it)}
      if(store.isManaged(selected))Text("Libreria privata attiva. Non cancellare i dati dell'app; conserva un backup esterno o su Drive.",color=MaterialTheme.colorScheme.primary)
      if(connected && selected!=null){
       OutlinedButton(enabled=!verifying&&!importing,onClick={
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
       },modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text("Verifica integrità dati")}
       if(verifying){LinearProgressIndicator(progress={verifyProgress},modifier=Modifier.fillMaxWidth());TextButton(onClick={verifyJob?.cancel()}){Text("Annulla verifica")}}
       verifyText?.let{Text(it)}
      }
      if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
      error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
      status?.error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
      val labels=mapOf("maps" to "Mappe offline","routing" to "Segmenti RD5","cities" to "Catalogo città","search" to "Indirizzi e attività","voices" to "Voci (riservato)","metadata" to "Metadati")
      LibraryPolicy.folders.forEach{folder->
       val info=status?.folders?.firstOrNull{it.name==folder}
       ListItem(headlineContent={Text(labels[folder] ?: folder)},supportingContent={Text(when{info==null->"Da configurare";folder=="voices"->"Supporto futuro";!info.present->"Cartella non rilevata";else->"${info.files} file candidati"+if(info.limited)" · scansione limitata" else ""})})
      }
      Text("Conteggi per nome ed estensione. Il checksum confronta il manifest locale, non prova autenticità o copertura.",style=MaterialTheme.typography.bodySmall)
      HorizontalDivider()
      Text("Itinerari",style=MaterialTheme.typography.titleLarge)
      RoutePreferences(routePrefs){routePrefs=it;store.setRoutePrefs(it);clearRoute()}
      ListItem(headlineContent={Text("Avviso vocale limite velocità")},supportingContent={Text("Solo limiti cartografici non approssimati")},trailingContent={Switch(checked=speedWarningEnabled,onCheckedChange={speedWarningEnabled=it;store.setSpeedWarning(it)})})
      ListItem(headlineContent={Text("Guida vocale offline")},supportingContent={Text(if(voice.ready)"Voce italiana locale disponibile" else "Voce italiana offline non disponibile o in inizializzazione")},trailingContent={Switch(checked=voiceEnabled,onCheckedChange={voiceEnabled=it;store.setVoiceEnabled(it);if(!it)voice.stop()})})
      Text("Volume voce · "+(voiceVolume*100).toInt()+"%")
      Slider(value=voiceVolume,onValueChange={voiceVolume=it;store.setVoiceVolume(it);if(it==0f)voice.stop()})
      OutlinedButton(enabled=voice.ready&&voiceEnabled&&voiceVolume>0f,onClick={voice.speak("Guida vocale DriveNav.",voiceVolume,true)}){Text("Prova voce")}
      ListItem(headlineContent={Text("Avviso vocale e icone fari/cintura")},trailingContent={Switch(checked=reminder,onCheckedChange={reminder=it;store.setReminder(it)})})
      HorizontalDivider()
      Text("Posizione e guida",style=MaterialTheme.typography.titleLarge)
      ListItem(headlineContent={Text("Orientamento nel senso di marcia")},trailingContent={Switch(checked=headingUp,onCheckedChange={headingUp=it;store.setHeadingUp(it)})})
      ListItem(headlineContent={Text("Zoom automatico")},supportingContent={Text("Si adatta alla velocità di marcia")},trailingContent={Switch(checked=autoZoom,onCheckedChange={autoZoom=it;store.setAutoZoom(it)})})
      ListItem(headlineContent={Text("Pulsanti zoom")},supportingContent={Text("Facoltativi per accessibilità; puoi usare due dita sulla mappa.")},trailingContent={Switch(checked=zoomButtons,onCheckedChange={zoomButtons=it;store.setZoomButtons(it)})})
      ListItem(headlineContent={Text("Prospettiva 3D")},trailingContent={Switch(checked=perspective,onCheckedChange={perspective=it;store.setPerspective(it)})})
      ListItem(headlineContent={Text("GPS durante l’uso")},supportingContent={Text("Durante l’uso in primo piano, anche nelle impostazioni. Nessuna posizione salvata o trasmessa.")},trailingContent={Switch(checked=gpsEnabled,onCheckedChange={enabled->if(enabled){locate()}else{gpsEnabled=false;store.setGpsEnabled(false);following=false;pendingRoute=false}},modifier=Modifier.semantics{contentDescription="GPS durante l’uso"})})
      Text(gps.diagnostic,style=MaterialTheme.typography.bodyMedium)
      Text("Il tachimetro usa la velocità GPS quando è recente e sufficientemente precisa. I limiti stradali non sono ancora disponibili; segui il tachimetro del veicolo e la segnaletica.",style=MaterialTheme.typography.bodySmall)
      HorizontalDivider()
      Text("Aspetto",style=MaterialTheme.typography.titleLarge)
      Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
       listOf("light" to "Chiaro","dark" to "Scuro","auto" to "Auto").forEach{(key,label)->FilterChip(selected=theme==key,onClick={theme=key;store.setTheme(key)},label={Text(label)},modifier=Modifier.heightIn(min=48.dp))}
      }
      if(theme=="auto")Text(solar.description(),style=MaterialTheme.typography.bodySmall)
      HorizontalDivider()
      Text("Licenze cartografiche",style=MaterialTheme.typography.titleLarge)
      Text("© OpenStreetMap contributors · ODbL 1.0\nhttps://www.openstreetmap.org/copyright\nhttps://opendatacommons.org/licenses/odbl/1-0/\nGeoNames · CC BY 4.0\nMotore MapLibre Native · BSD 2-Clause",style=MaterialTheme.typography.bodyMedium)
      Text("DriveNav · Fiesta Night 0.3.10",style=MaterialTheme.typography.titleMedium)
      Text("Navigazione offline con svolte visive, ricerca avanzata Nord Italia e ricalcolo. Tariffari, limiti, corsie e guida vocale delle manovre ancora da integrare. Configura e cerca da fermo.",style=MaterialTheme.typography.bodySmall)
     }
    }
    else->Column(body){
     if(routeFollowing){
      DrivingHeader(progressState,dark,routeBusy,maneuver)
     }else Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
      Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.weight(1f).heightIn(min=56.dp).clickable(enabled=connected){screen="search"}){
       Column(Modifier.padding(horizontal=16.dp,vertical=9.dp)){
        Text("Dove vuoi andare?",style=MaterialTheme.typography.titleMedium)
        Text("Cerca indirizzo, città o luogo",style=MaterialTheme.typography.bodySmall)
       }
      }
      FilledTonalIconButton(onClick={screen="settings"},modifier=Modifier.size(56.dp)){Icon(painterResource(R.drawable.ic_nav_settings),contentDescription="Impostazioni",modifier=Modifier.size(26.dp))}
     }
     if(connected && selected!=null){
      key(selected,revision){
       Box(Modifier.weight(1f).fillMaxWidth()){
        OfflineMapPanel(store,selected,dark,target,Modifier.fillMaxSize(),camera,{camera=it},gps=gps,following=following,recenter=recenter,onLocate={locate()},onGesture={following=false;gestureActive=true;showControls()},onGestureEnd={gestureActive=false;showControls()},onMapTap={showControls()},routes=routes.map{it.route.preview},chosenRoute=chosen,routeFollowing=routeFollowing,headingUp=headingUp,autoZoom=autoZoom,perspective=perspective,onHeading={headingUp=!headingUp;store.setHeadingUp(headingUp)},onPerspective={perspective=!perspective;store.setPerspective(perspective)},progress=routeProgress.takeIf{session.trackedPreview===activePreview},showZoomButtons=zoomButtons,maneuver=maneuver,overview=overview,progressState=if(session.trackedPreview===activePreview)progressState else ProgressState.WAITING,roadLimit=roadLimit,onHighwayExit={exitInfo=it})
        arrivalNotice?.let{ArrivalBanner(it,dark,Modifier.align(Alignment.TopCenter).padding(12.dp))}
        if(routeFollowing && departurePulse>0)DepartureWarning(departurePulse,Modifier.align(Alignment.TopCenter).padding(top=8.dp))
        if(showCredit)Surface(Modifier.align(Alignment.BottomCenter).padding(start=12.dp,end=12.dp,bottom=110.dp),shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surface,tonalElevation=3.dp){
         Row(Modifier.padding(10.dp),verticalAlignment=Alignment.CenterVertically){Text("© OpenStreetMap contributors · ODbL",modifier=Modifier.weight(1f,false),style=MaterialTheme.typography.bodyMedium);TextButton(onClick={showCredit=false},modifier=Modifier.size(48.dp)){Text("×")}}
        }
       }
      }
      if(routes.isNotEmpty()&&!routeFollowing){
       RouteChoicePanel(routes,chosen,{chosen=it},{startRoute()},{draftPrefs=routePrefs;filterDialog=true},{clearRoute()},routePartial,routeBusy,Modifier.fillMaxWidth().weight(if(routes.size>=3)1f else 0.85f))
      }else if(routeFollowing){
       ActiveRoutePanel(target?.name.orEmpty(),routeProgress,progressState,dark,routeBusy,routeError,overview,showDrivingControls||overview||!following,{showControls()},{locate()},{showOverview()},{endDialog=true},{reroute()})
      }else target?.let{item->
       Surface(color=MaterialTheme.colorScheme.surface,tonalElevation=3.dp){
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
         Row(verticalAlignment=Alignment.CenterVertically){
          Column(Modifier.weight(1f)){Text(item.name,style=MaterialTheme.typography.titleLarge);Text(item.context,style=MaterialTheme.typography.bodyMedium)}
          TextButton(onClick={clearRoute();target=null},modifier=Modifier.heightIn(min=48.dp)){Text("Chiudi")}
         }
         if(routeBusy||pendingRoute){LinearProgressIndicator(Modifier.fillMaxWidth());Text(if(pendingRoute)"Acquisizione posizione GPS…" else "Calcolo itinerari offline…");TextButton(onClick={clearRoute()}){Text("Annulla")}}
         else Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
          OutlinedButton(onClick={draftPrefs=routePrefs;filterDialog=true},modifier=Modifier.weight(1f).heightIn(min=56.dp)){Text("Filtri")}
          Button(onClick={calculateRoute()},modifier=Modifier.weight(1f).heightIn(min=56.dp)){Text("Itinerari")}
         }
         routeError?.let{Text(it,color=MaterialTheme.colorScheme.error)}
        }
       }
      }
     }else{
      Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
       if(busy)CircularProgressIndicator() else {
        Text("La tua mappa offline",style=MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp));Text("Collega la libreria cartografica DriveNav per esplorare la mappa.")
        Spacer(Modifier.height(16.dp));Button(onClick={screen="settings"},modifier=Modifier.heightIn(min=56.dp)){Text("Configura libreria")}
       }
      }
     }
    }
   }
  }
 }
}

@OptIn(ExperimentalMaterial3Api::class,androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable private fun SearchScreen(store:LibraryStore,tree:android.net.Uri,modifier:Modifier,origin:RoutePoint?,onBack:()->Unit,onSelect:(CityResult)->Unit){
 val context=LocalContext.current
 val keyboard=LocalSoftwareKeyboardController.current
 val focus=LocalFocusManager.current
 val requester=remember{FocusRequester()}
 var query by rememberSaveable{mutableStateOf("")}
 var results by remember{mutableStateOf<List<CityResult>>(emptyList())}
 var busy by remember{mutableStateOf(false)}
 var error by remember{mutableStateOf<String?>(null)}
 var submitted by remember{mutableIntStateOf(0)}
 val index=remember(tree){NorthSearchIndex(context,store,tree)}
 var indexReady by remember(tree){mutableStateOf(index.ready())}
 var preparing by remember{mutableStateOf(false)}
 var prepProgress by remember{mutableFloatStateOf(0f)}
 var prepError by remember{mutableStateOf<String?>(null)}
 var prepJob by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
 val prepScope=rememberCoroutineScope()
 var filter by rememberSaveable{mutableStateOf(SearchFilter.ALL)}
 val queryOrigin=remember{origin}
 val q=query.trim()
 fun submit(){keyboard?.hide();focus.clearFocus();submitted++}
 LaunchedEffect(Unit){requester.requestFocus()}
 LaunchedEffect(tree,q,submitted,indexReady,filter){
  results=emptyList();error=null;busy=false
  if(q.length<2)return@LaunchedEffect
  busy=true
  try{
   delay(250)
   val found=withContext(Dispatchers.IO){
    val cities=if(filter==SearchFilter.ALL||filter==SearchFilter.CITIES)CityCatalog(context,store,tree).search(q) else emptyList()
    val details=if(indexReady&&filter!=SearchFilter.CITIES)index.search(q,queryOrigin,filter) else emptyList()
    SearchPolicy.merge(cities,details,q)
   }
   results=found
   if(found.isEmpty())error=if(indexReady)"Nessun risultato trovato" else "Nessuna località trovata. Attiva la ricerca avanzata per vie e attività."
  }catch(e:CancellationException){throw e}
   catch(_:Exception){error="Catalogo non disponibile. Controlla la libreria nelle impostazioni."}
  finally{busy=false}
 }
 Column(modifier.imePadding()){
  Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
   TextButton(onClick={keyboard?.hide();focus.clearFocus();onBack()},modifier=Modifier.heightIn(min=48.dp)){Text("Indietro")}
   OutlinedTextField(value=query,onValueChange={query=it;results=emptyList();error=null},singleLine=true,
    placeholder={Text("Via, civico, città o attività")},modifier=Modifier.weight(1f).focusRequester(requester),
    keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={submit()}),
    trailingIcon={if(query.isNotEmpty())TextButton(onClick={query="";requester.requestFocus()},modifier=Modifier.size(48.dp)){Text("×")}})
  }
  if(indexReady){
   Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
    SearchFilter.entries.forEach{item->FilterChip(selected=filter==item,onClick={filter=item},label={Text(item.label)},modifier=Modifier.weight(1f),)}
   }
   Text("Indirizzi e attività: Nord Italia · Offline",style=MaterialTheme.typography.labelMedium,modifier=Modifier.padding(horizontal=12.dp))
  }else{
   Column(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp)){
    Text("Città: tutta Italia. Vie, civici e attività: Nord Italia.",style=MaterialTheme.typography.bodySmall)
    if(preparing){
     LinearProgressIndicator(progress={prepProgress},modifier=Modifier.fillMaxWidth())
     TextButton(onClick={prepJob?.cancel()}){Text("Annulla preparazione")}
    }else OutlinedButton(onClick={
     keyboard?.hide();focus.clearFocus();preparing=true;prepError=null;prepProgress=0f
     prepJob=prepScope.launch{
      try{withContext(Dispatchers.IO){index.prepare{value->prepProgress=value}};indexReady=true}
      catch(e:CancellationException){throw e}
      catch(e:Exception){prepError=e.message?.takeIf{it.startsWith("Spazio")||it.startsWith("Indice")} ?: "Indice non compatibile o non leggibile. Verifica la libreria."}
      finally{preparing=false}
     }
    },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Attiva vie e attività · circa 980 MB")}
    prepError?.let{Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)}
   }
  }
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
  LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(horizontal=12.dp,vertical=4.dp)){
   if(q.length<2)item{Text("Digita almeno due caratteri. Ad esempio: Via Roma 12 Modena.",modifier=Modifier.padding(16.dp))}
   if(!busy && !preparing && prepError==null && error!=null)item{Text(error.orEmpty(),modifier=Modifier.padding(16.dp))}
   items(results,key={it.kind+":"+it.id}){item->
    ListItem(modifier=Modifier.fillMaxWidth().heightIn(min=64.dp).clickable{
      keyboard?.hide();focus.clearFocus();onSelect(item)
     },headlineContent={Text(item.name,style=MaterialTheme.typography.titleMedium)},
     supportingContent={Text((when(item.kind){"ADDRESS"->"Indirizzo · ";"STREET"->"Via · ";"POI"->"Attività · ";else->""})+if(results.count{it.name==item.name&&it.context==item.context}>1)CityDedup.label(item,results).removePrefix(item.name+" · ") else item.context)},
     trailingContent={Text("›",style=MaterialTheme.typography.headlineSmall)})
    HorizontalDivider()
   }
  }
 }
}
