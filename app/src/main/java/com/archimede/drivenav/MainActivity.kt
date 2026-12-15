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
 private var incomingShare by mutableStateOf<String?>(null)
 private var pipActive by mutableStateOf(false)
 private var pipAllowed=false
 private fun supportsPip()=packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)
 private fun configurePip(enabled:Boolean){
  pipAllowed=enabled&&supportsPip()
  if(!supportsPip())return
  runCatching{
   val builder=android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(3,4))
   if(android.os.Build.VERSION.SDK_INT>=31)builder.setAutoEnterEnabled(pipAllowed)
   setPictureInPictureParams(builder.build())
  }
 }
 override fun onUserLeaveHint(){
  super.onUserLeaveHint()
  if(android.os.Build.VERSION.SDK_INT<31&&pipAllowed&&JourneyRegistry.state.routeFollowing.value&&!isInPictureInPictureMode){
   runCatching{enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(3,4)).build())}
  }
 }
 override fun onPictureInPictureModeChanged(isInPictureInPictureMode:Boolean,newConfig:android.content.res.Configuration){
  super.onPictureInPictureModeChanged(isInPictureInPictureMode,newConfig);pipActive=isInPictureInPictureMode
 }
 private fun receiveShare(source:android.content.Intent){
  if(source.action==android.content.Intent.ACTION_SEND && source.type=="text/plain"){
   incomingShare=runCatching{
     val extra=source.getCharSequenceExtra(android.content.Intent.EXTRA_TEXT)?.toString()?.takeIf{it.isNotBlank()}
     val clip=source.clipData?.takeIf{it.itemCount==1}?.getItemAt(0)?.text?.toString()?.takeIf{it.isNotBlank()}
     (extra?:clip)?.takeIf{it.length in 1..4096}
    }.getOrNull()
   setIntent(android.content.Intent(this,MainActivity::class.java))
  }
 }
 override fun onNewIntent(intent:android.content.Intent){super.onNewIntent(intent);receiveShare(intent)}

 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  val store=LibraryStore(this)
  val session=ViewModelProvider(this)[RouteSession::class.java]
  pipActive=isInPictureInPictureMode
  if(savedInstanceState==null)receiveShare(intent)
  setContent { DriveNavScreen(store,session.state,session.viewModelScope,incomingShare,{incomingShare=null},pipActive,{configurePip(it)}){moveTaskToBack(true)} }
 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun DriveNavScreen(store:LibraryStore,session:RouteState,previewScope:kotlinx.coroutines.CoroutineScope,incomingShare:String?,consumeShare:()->Unit,inPip:Boolean,configurePip:(Boolean)->Unit,minimize:()->Unit){
 var uri by remember{mutableStateOf(store.selected())}
 var revision by remember{mutableIntStateOf(0)}
 var status by remember{mutableStateOf<LibraryStatus?>(null)}
 var busy by remember{mutableStateOf(false)}
 var error by remember{mutableStateOf<String?>(null)}
 var theme by remember{mutableStateOf(store.theme())}
 var screen by rememberSaveable{mutableStateOf("map")}
 var settingsPage by rememberSaveable{mutableStateOf("root")}
 LaunchedEffect(screen){if(screen!="settings")settingsPage="root"}
 var searchOpen by rememberSaveable{mutableStateOf(false)}
 var searchInitial by rememberSaveable{mutableStateOf("")}
 var searchSerial by rememberSaveable{mutableIntStateOf(0)}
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
 var headingUp by remember{mutableStateOf(store.headingUp())}
 var autoZoom by remember{mutableStateOf(store.autoZoom())}
 var zoomButtons by remember{mutableStateOf(store.zoomButtons())}
 var perspective by remember{mutableStateOf(store.perspective())}
 var camera by remember{mutableStateOf<CameraPosition?>(null)}
 val scope=rememberCoroutineScope()
 val context=LocalContext.current
 val voice=if(!routeFollowing)rememberOfflineVoice(context)else null
 var miniEnabled by remember{mutableStateOf(store.miniCockpit())}
 val pipSupported=remember{context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)}
 LaunchedEffect(routeFollowing,miniEnabled,pipSupported){configurePip(routeFollowing&&miniEnabled&&pipSupported)}
 var voiceEnabled by remember{mutableStateOf(store.voiceEnabled())}
 var voiceVolume by remember{mutableFloatStateOf(store.voiceVolume())}
 var speedAlertMode by remember{mutableStateOf(store.speedAlertMode())}
 var speedAlertVolume by remember{mutableFloatStateOf(store.speedAlertVolume())}
 var visualSpeedWarning by remember{mutableStateOf(store.visualSpeedWarning())}
 var roadDiagnostics by remember{mutableStateOf<List<String>>(emptyList())}
 var roadDiagnosticBusy by remember{mutableStateOf(false)}
 var sharedRoadTest by remember{mutableStateOf(store.sharedRoadTest())}
  var centralRoadLimits by remember{mutableStateOf(store.centralRoadLimits())}
 var freeDriveLimits by remember{mutableStateOf(store.freeDriveLimits())}
 var cameraMapPoints by remember{mutableStateOf(store.cameraMapPoints())}
 var signalMapPoints by remember{mutableStateOf(store.signalMapPoints())}
 var approximateSpeedWarning by remember{mutableStateOf(store.approximateSpeedWarning())}
 var gpsEnabled by rememberSaveable{mutableStateOf(store.gpsEnabled(preciseGpsAllowed(context)))}
 var pendingRoute by remember{mutableStateOf(false)}
 var gestureTick by remember{mutableIntStateOf(0)}
 var gpsPermission by remember{mutableStateOf(preciseGpsAllowed(context))}
 var following by rememberSaveable{mutableStateOf(gpsEnabled)}
 var recenter by remember{mutableIntStateOf(0)}
 LaunchedEffect(inPip){if(inPip){searchOpen=false;endDialog=false;filterDialog=false;screen="map";overview=false;following=true;recenter++}}
 val locationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){result->
  gpsPermission=result[Manifest.permission.ACCESS_FINE_LOCATION]==true || preciseGpsAllowed(context)
  if(gpsPermission){gpsEnabled=true;store.setGpsEnabled(true);if(!pendingRoute){following=true;recenter++}}
  else{gpsEnabled=false;store.setGpsEnabled(false);pendingRoute=false;routeError="Posizione precisa non autorizzata."}
 }
 val gps=rememberGps(gpsEnabled&&!routeFollowing,gpsPermission)
 var viewport by remember{mutableStateOf<MapViewport?>(null)}
 var localCameraRevision by remember{mutableIntStateOf(0)}
 var localCameraReady by remember{mutableStateOf(false)}
 var localSignalReady by remember{mutableStateOf<Set<String>>(emptySet())}
 var localCameraBusy by remember{mutableStateOf(false)}
 var localCameraProgress by remember{mutableFloatStateOf(0f)}
 var localCameraMessage by remember{mutableStateOf<String?>(null)}
 LaunchedEffect(localCameraRevision){
  RouteContinuityArchive.prepare(context)
  localCameraReady=withContext(Dispatchers.IO){runCatching{LocalCameraArchive.summary(LocalCameraDownload.directory(context))!=null}.getOrDefault(false)}
  localSignalReady=withContext(Dispatchers.IO){
   OfflineAreaCatalog.packs.filter{it.kind==OfflinePackKind.SIGNALS}.filter{pack->
    runCatching{LocalSignalArchive.count(LocalSignalDownload.directory(context,pack.area))>0}.getOrDefault(false)
   }.map{it.area.id}.toSet()
  }
 }
 fun downloadRoadPack(pack:OfflineCatalogPack){
  if(localCameraBusy||routeFollowing||routeBusy||pack !in OfflineAreaCatalog.packs||pack.kind==OfflinePackKind.MAP)return
  localCameraBusy=true;localCameraProgress=0f;localCameraMessage=null
  scope.launch{
   try{
    val count=when(pack.kind){
     OfflinePackKind.CAMERAS->LocalCameraDownload.install(context){localCameraProgress=it}.total
     OfflinePackKind.SIGNALS->LocalSignalDownload.install(context,pack){localCameraProgress=it}
     else->error("Unsupported pack")
    }
    localCameraRevision++
    localCameraMessage="Archivio verificato: "+count+" punti cartografici."
   }catch(e:CancellationException){throw e}
   catch(_:Exception){localCameraMessage="Download o verifica non riusciti. Archivio precedente conservato."}
   finally{localCameraBusy=false}
  }
 }
 fun downloadLocalLimits(spec:LocalRoadArchiveSpec){
  if(localCameraBusy||routeFollowing||routeBusy||spec !in LocalRoadArchiveCatalog.archives)return
  localCameraBusy=true;localCameraProgress=0f;localCameraMessage=null
  scope.launch{
   try{
    LocalRoadLimits.install(context,spec){localCameraProgress=it}
    localCameraRevision++
    localCameraMessage="Archivio limiti installato e verificato."
   }catch(e:CancellationException){throw e}
   catch(_:Exception){localCameraMessage="Download o verifica limiti non riusciti. Archivio precedente conservato."}
   finally{localCameraBusy=false}
  }
 }
 fun deleteRoadPack(pack:OfflineCatalogPack){
  if(localCameraBusy||routeFollowing||routeBusy||pack !in OfflineAreaCatalog.packs||pack.kind==OfflinePackKind.MAP)return
  localCameraBusy=true
  scope.launch{
   try{
    val removed=withContext(Dispatchers.IO){
     val file=when(pack.kind){
      OfflinePackKind.CAMERAS->LocalCameraArchive.file(LocalCameraDownload.directory(context))
      OfflinePackKind.SIGNALS->LocalSignalArchive.file(LocalSignalDownload.directory(context,pack.area))
      else->error("Unsupported pack")
     }
     !file.exists()||file.delete()
    }
    localCameraRevision++
    localCameraMessage=if(removed)"Archivio locale rimosso." else "Impossibile rimuovere l'archivio."
   }catch(e:CancellationException){throw e}
   catch(_:Exception){localCameraMessage="Impossibile rimuovere l'archivio."}
   finally{localCameraBusy=false}
  }
 }
 val showRoadPoints=screen=="map"&&!searchOpen&&!inPip
 val legacySignals=signalMapPoints&&localSignalReady.isEmpty()
 val legacyCameraPoints=rememberCameraCandidates(viewport,(cameraMapPoints&&!localCameraReady||legacySignals)&&showRoadPoints)
  .let{CameraCandidatePolicy.visible(it,cameraMapPoints&&!localCameraReady,legacySignals)}
 val localCameraPoints=rememberLocalCameraPoints(viewport,localCameraReady&&cameraMapPoints&&showRoadPoints,localCameraRevision)
 val localSignalPoints=rememberLocalSignalPoints(viewport,localSignalReady.isNotEmpty()&&signalMapPoints&&showRoadPoints,localCameraRevision)
 val cameraPoints=legacyCameraPoints+localCameraPoints+localSignalPoints
 val activePreview=if(routeFollowing)routes.getOrNull(chosen)?.route?.preview else null
 var routeProgress by session.routeProgress
 var progressState by session.progressState
 val tracker=remember(activePreview){activePreview?.let{RouteProgressTracker(it)}}
 val rawManeuver=if(progressState==ProgressState.ON_ROUTE && !routeBusy && gps.fix!=null&&session.trackedPreview===activePreview)tracker?.maneuver(routeProgress) else null
 var exitInfo by remember(activePreview,rawManeuver?.hint?.index){mutableStateOf<HighwayExit?>(null)}
 val maneuver=rawManeuver?.let{it.copy(hint=it.hint.copy(highway=exitInfo))}
 val localRoadReady=remember(localCameraRevision){LocalRoadLimits.hasArchive(context)}
 val freeDriveActive=freeDriveLimits&&gpsEnabled&&gpsPermission&&!routeFollowing&&screen=="map"&&!searchOpen&&!inPip
 val localFreeLimit=rememberLocalFreeDriveLimit(gps,freeDriveActive&&localRoadReady,localCameraRevision,voice,speedAlertMode,speedAlertVolume,approximateSpeedWarning)
 val legacyFreeLimit=rememberFreeDriveLimit(gps,freeDriveActive&&!localRoadReady,voice,speedAlertMode,speedAlertVolume,approximateSpeedWarning)
 val freeLimit=if(localRoadReady)localFreeLimit else legacyFreeLimit
 val roadLimit=if(!routeFollowing)freeLimit else if(centralRoadLimits)session.centralLimit.value else if(progressState==ProgressState.ON_ROUTE&&!routeBusy&&session.trackedPreview===activePreview&&SpeedAdvisoryPolicy.currentMatch(gps.fix,routeProgress?.elapsedNanos,android.os.SystemClock.elapsedRealtimeNanos()))tracker?.limit(routeProgress)else null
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
 fun clearRoute(){if(routeFollowing)JourneyRegistry.stop(context);voice?.stop();pendingRoute=false;endDialog=false;overview=false;gestureActive=false;showDrivingControls=false;arrivalNotice=null;departurePulse=0;routeGeneration++;routeJob?.cancel();routeBusy=false;routes=emptyList();chosen=0;routeFollowing=false;routeError=null;routePartial=false;routeProgress=null;progressState=ProgressState.WAITING;session.trackedPreview=null}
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
  routeJob=previewScope.launch{
   try{
    val result=DriveRouter(context.applicationContext,store).calculate(tree,RoutePoint(from.lat,from.lon),RoutePoint(destination.lat,destination.lon),prefs,onUpdate={batch->
     previewScope.launch{if(generation==routeGeneration && !routeFollowing){val selected=routes.getOrNull(chosen)?.route?.preview;routes=batch.choices;chosen=routes.indexOfFirst{it.route.preview==selected}.coerceAtLeast(0);routePartial=true}}
    })
    if(generation==routeGeneration){val selected=routes.getOrNull(chosen)?.route?.preview;routes=result.choices;chosen=routes.indexOfFirst{it.route.preview==selected}.coerceAtLeast(0);routeError=result.error;routePartial=result.partial}
   }finally{if(generation==routeGeneration)routeBusy=false}
  }
 }
 LaunchedEffect(pendingRoute,gps.fix,screen){if(pendingRoute&&screen=="map"&&gps.fix?.let{it.accuracy<=35f}==true)calculateRoute()}
 LaunchedEffect(pendingRoute){if(pendingRoute){delay(45000);pendingRoute=false;routeError="Posizione non ancora precisa. Riprova all’aperto con GPS attivo."}}
 fun startRoute(){
  val tree=uri?:return
  val destination=target?:return
  val choice=routes.getOrNull(chosen)?:return
  voice?.stop()
  if(JourneyRegistry.start(context,JourneyRequest(tree,destination,choice,routePrefs,reminder,voiceEnabled,voiceVolume,speedAlertMode!=SpeedAlertMode.OFF))){
   overview=false;showDrivingControls=false;following=true;recenter++;searchOpen=false
   if(reminder)departurePulse++
  }else if(routeError==null)routeError="Impossibile avviare la guida. Controlla il GPS e riprova."
 }
 fun reroute(){JourneyRegistry.controller?.reroute()}
 fun endRoute(){clearRoute();target=null;following=gpsEnabled;recenter++}
 LaunchedEffect(routeFollowing){if(!routeFollowing){endDialog=false;departurePulse=0;showDrivingControls=false;if(target==null){following=gpsEnabled;recenter++}}}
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
 LaunchedEffect(incomingShare,connected,routeFollowing,importing){
  if(incomingShare!=null&&connected&&!routeFollowing&&!importing){
   screen="map";searchInitial=incomingShare;searchSerial++;searchOpen=true;consumeShare()
  }
 }
 BackHandler(searchOpen||screen!="map"||routeFollowing||routeBusy){if(!importing){if(searchOpen){searchOpen=false;searchInitial=""}else if(screen=="settings"&&settingsPage!="root")settingsPage="root" else if(screen!="map")screen="map" else if(routeFollowing)endDialog=true else minimize()}}
 val colors=if(dark) darkColorScheme(primary=Color(0xFFF06470),onPrimary=Color(0xFF211015),background=Color(0xFF0E0E10),surface=Color(0xFF1B1C20),onSurface=Color(0xFFE5E5E8)) else lightColorScheme(primary=Color(0xFFB91C30),onPrimary=Color.White)
 MaterialTheme(colorScheme=colors){
  if(!inPip&&incomingShare!=null&&(routeFollowing||importing||(!connected&&!busy&&(uri==null||status?.error!=null))))AlertDialog(onDismissRequest=consumeShare,title={Text("Destinazione ricevuta")},text={Text(if(routeFollowing)"La navigazione attuale resta attiva. Termina il viaggio e condividi di nuovo il luogo." else "Attendi la libreria offline, poi condividi nuovamente il luogo.")},confirmButton={TextButton(onClick=consumeShare){Text("OK")}})
  if(filterDialog)AlertDialog(onDismissRequest={filterDialog=false},title={Text("Preferenze itinerario")},text={RoutePreferences(draftPrefs){draftPrefs=it}},confirmButton={Button(onClick={routePrefs=draftPrefs;store.setRoutePrefs(routePrefs);filterDialog=false;clearRoute();calculateRoute()}){Text("Calcola")}},dismissButton={TextButton(onClick={filterDialog=false}){Text("Chiudi")}})
  if(endDialog&&!inPip)EndRouteDialog(target?.name.orEmpty(),routeProgress,dark,{endDialog=false},{endRoute()})
  Scaffold(contentWindowInsets=WindowInsets.systemBars.union(WindowInsets.displayCutout)){padding->
   val body=Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
   when(screen){
    "settings"->Column(body){
     val pages=listOf(
      Triple("offline","Mappe e dati offline","Scarica e gestisci gli archivi"),
      Triple("navigation","Navigazione","Percorsi e preferenze"),
      Triple("display","Visualizzazione mappa","Orientamento, GPS e tema"),
      Triple("voice","Voce e suoni","Guida vocale e volume"),
      Triple("alerts","Avvisi stradali","Limiti, autovelox e semafori"),
      Triple("advanced","Avanzate","Recupero libreria e diagnostica"),
      Triple("info","Informazioni","Versione e licenze"))
     TopAppBar(title={Text(pages.firstOrNull{it.first==settingsPage}?.second?:"Impostazioni")},
      navigationIcon={TextButton(onClick={if(settingsPage=="root")screen="map" else settingsPage="root"},enabled=!importing,modifier=Modifier.heightIn(min=48.dp)){Text("Indietro")}})
     key(settingsPage){
      Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
       when(settingsPage){
        "root"->{
         pages.forEach{(id,title,description)->
          ListItem(headlineContent={Text(title)},supportingContent={Text(description)},
           trailingContent={Text("›",style=MaterialTheme.typography.headlineSmall)},
           modifier=Modifier.fillMaxWidth().heightIn(min=64.dp).clickable{settingsPage=id})
          HorizontalDivider()
         }
         if(localCameraBusy)Text("Download in corso · "+(localCameraProgress*100).toInt()+"%")
         Text("Internet solo per scaricare gli archivi. Configura da fermo.",style=MaterialTheme.typography.bodySmall)
        }
        "offline"->{
         Card(Modifier.fillMaxWidth()){
          Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
           Text("Mappe e navigazione",style=MaterialTheme.typography.titleMedium)
           Text(if(connected)"Libreria cartografica collegata" else "Libreria cartografica non disponibile")
           Text("Il download automatico delle mappe non è ancora disponibile. Conserva le mappe già installate.")
           if(!connected || (selected!=null&&!store.isManaged(selected)))
            TextButton(onClick={settingsPage="advanced"}){Text("Recupera libreria esistente")}
          }
         }
      OfflineCatalogPanel(localCameraReady,localSignalReady,localCameraBusy,!routeFollowing&&!routeBusy&&!importing&&!verifying,{downloadRoadPack(it)},{deleteRoadPack(it)},localRoadReady,{downloadLocalLimits(it)})
      if(localCameraBusy)LinearProgressIndicator(progress={localCameraProgress},modifier=Modifier.fillMaxWidth())
      localCameraMessage?.let{Text(it)}

        }
        "navigation"->{
      RoutePreferences(routePrefs){routePrefs=it;store.setRoutePrefs(it);clearRoute()}

        }
        "display"->{
      ListItem(headlineContent={Text("Orientamento nel senso di marcia")},trailingContent={Switch(checked=headingUp,onCheckedChange={headingUp=it;store.setHeadingUp(it)})})
      ListItem(headlineContent={Text("Zoom automatico")},supportingContent={Text("Si adatta alla velocità di marcia")},trailingContent={Switch(checked=autoZoom,onCheckedChange={autoZoom=it;store.setAutoZoom(it)})})
      ListItem(headlineContent={Text("Pulsanti zoom")},supportingContent={Text("Facoltativi per accessibilità; puoi usare due dita sulla mappa.")},trailingContent={Switch(checked=zoomButtons,onCheckedChange={zoomButtons=it;store.setZoomButtons(it)})})
      ListItem(headlineContent={Text("Prospettiva 3D")},trailingContent={Switch(checked=perspective,onCheckedChange={perspective=it;store.setPerspective(it)})})
      ListItem(headlineContent={Text("GPS durante l’uso")},supportingContent={Text("In primo piano e, soltanto durante un itinerario attivo, in background. Nessuna posizione salvata o trasmessa.")},trailingContent={Switch(checked=gpsEnabled,onCheckedChange={enabled->if(enabled){locate()}else{gpsEnabled=false;store.setGpsEnabled(false);following=false;pendingRoute=false}},modifier=Modifier.semantics{contentDescription="GPS durante l’uso"})})
      Text(gps.diagnostic,style=MaterialTheme.typography.bodyMedium)
      Text("Il tachimetro usa la velocità GPS quando è recente e sufficientemente precisa. I limiti cartografici, se disponibili, sono indicativi; segui il tachimetro del veicolo e la segnaletica.",style=MaterialTheme.typography.bodySmall)
      HorizontalDivider()
      Text("Aspetto",style=MaterialTheme.typography.titleLarge)
      Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
       listOf("light" to "Chiaro","dark" to "Scuro","auto" to "Auto").forEach{(key,label)->FilterChip(selected=theme==key,onClick={theme=key;store.setTheme(key)},label={Text(label)},modifier=Modifier.heightIn(min=48.dp))}
      }
      if(theme=="auto")Text(solar.description(),style=MaterialTheme.typography.bodySmall)

        }
        "voice"->{
      ListItem(headlineContent={Text("Guida vocale offline")},supportingContent={Text(if(voice?.ready==true)"Voce italiana locale disponibile" else "Voce italiana offline non disponibile o in inizializzazione")},trailingContent={Switch(checked=voiceEnabled,onCheckedChange={voiceEnabled=it;store.setVoiceEnabled(it);if(!it)voice?.stop()})})
      Text("Volume voce · "+(voiceVolume*100).toInt()+"%")
      Slider(value=voiceVolume,onValueChange={voiceVolume=it;store.setVoiceVolume(it);if(it==0f)voice?.stop()})
      OutlinedButton(enabled=voice?.ready==true&&voiceEnabled&&voiceVolume>0f,onClick={voice?.speak("Guida vocale DriveNav.",voiceVolume,true)}){Text("Prova voce")}
      ListItem(headlineContent={Text("Avviso vocale e icone fari/cintura")},trailingContent={Switch(checked=reminder,onCheckedChange={reminder=it;store.setReminder(it)})})

        }
        "alerts"->{
      ListItem(headlineContent={Text("Avviso visivo limite velocità")},trailingContent={Switch(checked=visualSpeedWarning,onCheckedChange={visualSpeedWarning=it;store.setVisualSpeedWarning(it)})})
       Text("Avvisi sonori di velocità",style=MaterialTheme.typography.titleMedium)
       SpeedAlertMode.entries.forEach{mode->
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{speedAlertMode=mode;store.setSpeedAlertMode(mode);voice?.stop()},verticalAlignment=Alignment.CenterVertically){
         RadioButton(selected=speedAlertMode==mode,onClick=null)
         Text(mode.label)
        }
       }
       Text("Volume avvisi · "+(speedAlertVolume*100).toInt()+"%")
       Slider(value=speedAlertVolume,onValueChange={speedAlertVolume=it;store.setSpeedAlertVolume(it);if(it==0f)voice?.stop()})
       OutlinedButton(enabled=voice?.canWarn(speedAlertMode,speedAlertVolume)==true,onClick={voice?.warn(speedAlertMode,false,speedAlertVolume)}){Text("Prova avviso")}
       Text("Indipendente dalla voce delle manovre. Il volume generale non viene modificato.",style=MaterialTheme.typography.bodySmall)
      ListItem(headlineContent={Text("Avvisi per limiti indicativi")},supportingContent={Text("Se disattivato, i limiti indicativi non generano avvisi visivi o sonori. La segnaletica prevale.")},trailingContent={Switch(checked=approximateSpeedWarning,onCheckedChange={approximateSpeedWarning=it;store.setApproximateSpeedWarning(it)})})
      Text("Limiti non indicativi: oltre il limite per almeno 1 s. Limiti indicativi: oltre +3 km/h per almeno 3 s, se abilitati. Non è una tolleranza legale.",style=MaterialTheme.typography.bodySmall)
       ListItem(headlineContent={Text("Limiti in guida libera")},supportingContent={Text(if(localRoadReady)"Fonte autonoma DriveNav. Nessun limite in caso di dati incerti." else "Archivio autonomo non installato. Compatibilità temporanea con DriveRoad; nessun limite in caso di dati incerti.")},trailingContent={Switch(freeDriveLimits,{freeDriveLimits=it;store.setFreeDriveLimits(it)})})
       ListItem(headlineContent={Text("Punti autovelox e telecamere sulla mappa")},supportingContent={Text("Con e senza itinerario. Usa l'archivio privato DriveNav se installato; altrimenti fonte legacy DriveRoad. Punti indicativi, data e direzione non verificate; nessun avviso sonoro né Tutor attivo.")},trailingContent={Switch(cameraMapPoints,{cameraMapPoints=it;store.setCameraMapPoints(it)})})
       Text("Scarica o elimina gli archivi in Mappe e dati offline.",style=MaterialTheme.typography.bodySmall)
       ListItem(headlineContent={Text("Mostra semafori")},supportingContent={Text("Punti OSM locali con e senza itinerario. Usa archivi DriveNav se installati; altrimenti fonte legacy DriveRoad. Non indica lo stato del segnale.")},trailingContent={Switch(signalMapPoints,{signalMapPoints=it;store.setSignalMapPoints(it)})})

         TextButton(onClick={settingsPage="offline"}){Text("Gestisci archivi offline")}
        }
        "advanced"->{
         Text("Funzioni di recupero e compatibilità temporanea. Non necessarie per gli archivi scaricabili.")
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
         Text("Compatibilità DriveRoad (legacy)",style=MaterialTheme.typography.titleLarge)
       ListItem(headlineContent={Text("Limiti centralizzati DriveRoad in navigazione")},supportingContent={Text("Stessa fonte del cruscotto. Richiede servizio limiti e archivio attivo in DriveRoad. Se disattivi l'opzione, usa i limiti RD5. Dati incerti: nessun limite e nessun avviso.")},trailingContent={Switch(centralRoadLimits,{centralRoadLimits=it;store.setCentralRoadLimits(it);session.centralLimit.value=null})})
       ListItem(headlineContent={Text("Test DriveRoad condiviso")},supportingContent={Text("Statistiche di confronto con RD5. Non cambia la fonte operativa selezionata.")},trailingContent={Switch(sharedRoadTest,{sharedRoadTest=it;store.setSharedRoadTest(it)})})
      if(sharedRoadTest){
       Text(session.sharedRoadStats.value.summary(),style=MaterialTheme.typography.bodySmall)
       session.sharedRoadStats.value.reasonSummary().takeIf{it.isNotEmpty()}?.let{Text("Motivi delle risposte senza limite e GPS scartati · "+it,style=MaterialTheme.typography.bodySmall)}
      }
      OutlinedButton(enabled=!roadDiagnosticBusy&&!routeBusy,onClick={scope.launch{
       roadDiagnosticBusy=true
       try{roadDiagnostics=com.archimede.roadshared.RoadConnectionDiagnostics.run(context)}finally{roadDiagnosticBusy=false}
      }},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text(if(roadDiagnosticBusy)"Verifica in corso…" else "Verifica comunicazione DriveRoad")}
      roadDiagnostics.forEach{Text(it,style=MaterialTheme.typography.bodyMedium)}
      Text("Test locale senza GPS. Archivi selezionati non equivalgono a integrità verificata.",style=MaterialTheme.typography.bodySmall)
      session.rerouteTiming.value?.let{Text("Ultimo ricalcolo · "+it.summary(),style=MaterialTheme.typography.bodySmall)}
      OutlinedButton(enabled=!routeFollowing&&!routeBusy,onClick={
       try{
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).setClassName("com.archimede.driveroad","com.archimede.driveroad.manager.ManagerActivity").addCategory(android.content.Intent.CATEGORY_LAUNCHER))
       }catch(_:Exception){android.widget.Toast.makeText(context,"DriveRoad non disponibile",android.widget.Toast.LENGTH_SHORT).show()}
      }){Text("Apri DriveRoad")}
      Text("Segnalazioni personali da fermo. Nessun dato del percorso inviato; disponibile fuori dalla navigazione attiva.",style=MaterialTheme.typography.bodySmall)

        }
        "info"->{
      Text("© OpenStreetMap contributors · ODbL 1.0\nhttps://www.openstreetmap.org/copyright\nhttps://opendatacommons.org/licenses/odbl/1-0/\nGeoNames · CC BY 4.0\nMotore MapLibre Native · BSD 2-Clause",style=MaterialTheme.typography.bodyMedium)
      Text("DriveNav · Fiesta Night "+remember(context){runCatching{context.packageManager.getPackageInfo(context.packageName,0).versionName}.getOrNull().orEmpty()},style=MaterialTheme.typography.titleMedium)
      Text("Navigazione offline con ricerca universale, guida vocale locale e ricalcolo. I link abbreviati non vengono aperti in rete; usa coordinate, indirizzi o link completi. Configura e cerca da fermo.",style=MaterialTheme.typography.bodySmall)

        }
       }
      }
     }
    }
    else->Column(if(searchOpen)body.imePadding() else body){
     if(inPip){MiniDrivingHeader(routeFollowing,progressState,routeBusy,maneuver,dark)}else if(routeFollowing){
      DrivingHeader(progressState,dark,routeBusy,maneuver)
     }else if(!searchOpen || !connected || selected==null) Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
      Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.weight(1f).heightIn(min=56.dp).clickable(enabled=connected){searchInitial="";searchSerial++;searchOpen=true}){
       Column(Modifier.padding(horizontal=16.dp,vertical=9.dp)){
        Text("Dove vuoi andare?",style=MaterialTheme.typography.titleMedium)
        Text("Cerca indirizzo, città o luogo",style=MaterialTheme.typography.bodySmall)
       }
      }
      FilledTonalIconButton(onClick={searchOpen=false;screen="settings"},modifier=Modifier.size(56.dp)){Icon(painterResource(R.drawable.ic_nav_settings),contentDescription="Impostazioni",modifier=Modifier.size(26.dp))}
     }
     if(connected && selected!=null){
      key(selected,revision){
       Box(Modifier.weight(1f).fillMaxWidth()){
        OfflineMapPanel(store,selected,dark,target,Modifier.fillMaxSize(),camera,{camera=it},gps=gps,following=following,recenter=recenter,onLocate={locate()},onGesture={following=false;gestureActive=true;showControls()},onGestureEnd={gestureActive=false;showControls()},onMapTap={showControls()},routes=routes.map{it.route.preview},chosenRoute=chosen,routeFollowing=routeFollowing,headingUp=headingUp,autoZoom=autoZoom,perspective=perspective,onHeading={headingUp=!headingUp;store.setHeadingUp(headingUp)},onPerspective={perspective=!perspective;store.setPerspective(perspective)},progress=routeProgress.takeIf{session.trackedPreview===activePreview},showZoomButtons=zoomButtons,maneuver=maneuver,overview=overview,progressState=if(session.trackedPreview===activePreview)progressState else ProgressState.WAITING,roadLimit=roadLimit,onHighwayExit={exitInfo=it;JourneyRegistry.controller?.highwayExit(activePreview,rawManeuver?.hint?.index,it)},miniMode=inPip,cameraPoints=cameraPoints,onViewport={viewport=it},speedAdvisory=if(visualSpeedWarning)SpeedAdvisoryPolicy.classify(roadLimit,SpeedAdvisoryPolicy.freshSpeed(gps.fix,android.os.SystemClock.elapsedRealtimeNanos()),approximateSpeedWarning)else SpeedAdvisory.NONE)
        if(!inPip)arrivalNotice?.let{ArrivalBanner(it,dark,Modifier.align(Alignment.TopCenter).padding(12.dp))}
        if(!inPip&&!routeFollowing&&target==null&&!searchOpen)routeError?.let{message->Surface(Modifier.align(Alignment.TopCenter).padding(12.dp),shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surface){Text(message,modifier=Modifier.padding(12.dp),color=MaterialTheme.colorScheme.error)}}
        if(!inPip&&routeFollowing && departurePulse>0)DepartureWarning(departurePulse,Modifier.align(Alignment.TopCenter).padding(top=8.dp))
        if(!inPip&&showCredit)Surface(Modifier.align(Alignment.BottomCenter).padding(start=12.dp,end=12.dp,bottom=110.dp),shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surface,tonalElevation=3.dp){
         Row(Modifier.padding(10.dp),verticalAlignment=Alignment.CenterVertically){Text("© OpenStreetMap contributors · ODbL",modifier=Modifier.weight(1f,false),style=MaterialTheme.typography.bodyMedium);TextButton(onClick={showCredit=false},modifier=Modifier.size(48.dp)){Text("×")}}
        }
        if(searchOpen&&!routeFollowing&&!inPip)key(searchSerial){
         PremiumSearchPanel(store,selected,Modifier.fillMaxSize(),gps.fix?.let{RoutePoint(it.lat,it.lon)},searchInitial,{searchOpen=false;searchInitial=""}){item->
          clearRoute();target=item;following=false;camera=null;searchOpen=false;searchInitial=""
         }
        }
       }
      }
      if(inPip){MiniRouteFooter(routeProgress.takeIf{progressState==ProgressState.ON_ROUTE&&routeFollowing},dark,session.initialJourneySeconds.intValue)}else if(!searchOpen&&routes.isNotEmpty()&&!routeFollowing){
       routeError?.let{Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.padding(horizontal=12.dp,vertical=4.dp))}
       RouteChoicePanel(routes,chosen,{chosen=it},{startRoute()},{draftPrefs=routePrefs;filterDialog=true},{clearRoute()},routePartial,routeBusy,Modifier.fillMaxWidth().weight(if(routes.size>=3)1f else 0.85f))
      }else if(routeFollowing){
       ActiveRoutePanel(target?.name.orEmpty(),routeProgress,progressState,dark,routeBusy,routeError,overview,showDrivingControls||overview||!following,{showControls()},{locate()},{showOverview()},{endDialog=true},{reroute()},session.initialJourneySeconds.intValue)
      }else if(!searchOpen)target?.let{item->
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
        Spacer(Modifier.height(8.dp));Text("Per esplorare la mappa serve una libreria cartografica offline.")
        Spacer(Modifier.height(16.dp));Button(onClick={screen="settings"},modifier=Modifier.heightIn(min=56.dp)){Text("Mappe e dati offline")}
       }
      }
     }
    }
   }
  }
 }
}

