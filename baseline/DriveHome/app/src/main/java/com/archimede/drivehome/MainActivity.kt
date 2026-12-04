package com.archimede.drivehome

import android.os.Bundle
import android.content.Intent
import android.content.ComponentName
import android.content.ActivityNotFoundException
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import java.time.ZonedDateTime
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.core.view.WindowCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

data class LaunchApp(val label: String, val component: ComponentName) {
 val id get() = component.flattenToString()
 val pkg get() = component.packageName
}

class MainActivity : ComponentActivity() {
 private val prefs by lazy { getSharedPreferences("drivehome", MODE_PRIVATE) }
 private var apps by mutableStateOf(emptyList<LaunchApp>())
 private var page by mutableStateOf(0)
 private val radioSession by lazy { DriveWaveSession(this) }
 override fun onStart() { super.onStart(); radioSession.start() }
 override fun onStop() { radioSession.close(); super.onStop() }
 override fun onResume() {
  super.onResume()
  apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
   .map { LaunchApp(it.loadLabel(packageManager).toString(),ComponentName(it.activityInfo.packageName,it.activityInfo.name)) }
   .filter { it.pkg != packageName }.distinctBy { it.id }.sortedBy { it.label.lowercase(Locale.getDefault()) }
 }
 override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); page=0 }
 private fun open(intent: Intent, error: Int = R.string.not_installed) {
  try { startActivity(intent) } catch (_: ActivityNotFoundException) { Toast.makeText(this,error,Toast.LENGTH_SHORT).show() }
  catch (_: SecurityException) { Toast.makeText(this,error,Toast.LENGTH_SHORT).show() }
 }
 private fun launch(app: LaunchApp) = open(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.component))
 override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); enableEdgeToEdge(); setContent { Dashboard() } }

 @Composable private fun Dashboard() {
  var mode by remember { mutableStateOf(runCatching{ThemeMode.valueOf(prefs.getString("theme","AUTOMATIC")!!)}.getOrDefault(ThemeMode.AUTOMATIC)) }
  var favorites by remember { mutableStateOf(prefs.getStringSet("favorites",emptySet())?.toSet() ?: emptySet()) }
  var hidden by remember { mutableStateOf(prefs.getStringSet("hidden",emptySet())?.toSet() ?: emptySet()) }
  val stores=remember { (listOf("custom")+CountryMap.entries.map{it.id}).associateWith{OfflineMapStore(this,it)} }
  val downloadCancel=remember{java.util.concurrent.atomic.AtomicBoolean(false)}
  var downloadRegion by remember { mutableStateOf<CountryMap?>(null) }
  var downloadPrompt by remember { mutableStateOf<CountryMap?>(null) }
  var downloadProgress by remember { mutableStateOf(0L to -1L) }
  var mapCancelled by remember { mutableStateOf(false) }
  var importSlot by rememberSaveable { mutableStateOf("custom") }
  var mapRevision by remember { mutableIntStateOf(0) }
  var mapBusy by remember { mutableStateOf(false) }
  var gpsEnabled by remember { mutableStateOf(prefs.getBoolean("gps_enabled",false)) }
  // New map-provider preference: default local/offline, never silently migrate online consent.
  var homeMap by remember { mutableStateOf(prefs.getString("home_map_provider","offline").orEmpty().takeIf{it in setOf("offline","online") || (it=="google" && BuildConfig.GOOGLE_MAPS_CONFIGURED)} ?: "offline") }
  val onlineMap=homeMap=="online"
  val googleMap=homeMap=="google" && BuildConfig.GOOGLE_MAPS_CONFIGURED
  var assistedGps by remember { mutableStateOf(prefs.getBoolean("assisted_gps",false)) }
  var googleGps by remember { mutableStateOf(prefs.getBoolean("google_gps",false)) }
  var headingUp by remember { mutableStateOf(prefs.getBoolean("heading_up",false)) }
  var autoZoom by remember { mutableStateOf(prefs.getBoolean("auto_zoom",false)) }
  var showSpeed by remember { mutableStateOf(prefs.getBoolean("home_speed",true)) }
  var showRpm by remember { mutableStateOf(prefs.getBoolean("home_rpm",true)) }
  var perspective by remember { mutableStateOf(prefs.getBoolean("map_perspective",true)) }
  var quickNavigator by remember { mutableStateOf(prefs.getString("quick_navigator","drivehome").orEmpty()) }
  var vehicleInfo by remember { mutableStateOf(false) }
  var expanded by rememberSaveable { mutableStateOf(false) }
  var consent by remember { mutableIntStateOf(0) }
  var solarDay by remember { mutableStateOf<SolarDay?>(null) }
  var solarMinute by remember { mutableLongStateOf(Long.MIN_VALUE) }
  val setGpsEnabled:(Boolean)->Unit={gpsEnabled=it;if(!it){solarDay=null;solarMinute=Long.MIN_VALUE};prefs.edit().putBoolean("gps_enabled",it).apply()}
  val setHomeMap:(String)->Unit={id->homeMap=id;prefs.edit().putString("home_map_provider",id).apply()}
  val selectHomeMap:(String)->Unit={id->
   when {
    id==homeMap -> Unit
    id=="offline" -> setHomeMap(id)
    id=="online" -> consent=1
    id=="google" && BuildConfig.GOOGLE_MAPS_CONFIGURED -> consent=4
    id=="google" -> Toast.makeText(this,R.string.google_map_unconfigured,Toast.LENGTH_LONG).show()
   }
  }
  val setProvider:(Int)->Unit={ provider ->
   assistedGps=provider==1;googleGps=provider==2
   prefs.edit().putBoolean("assisted_gps",assistedGps).putBoolean("google_gps",googleGps).apply()
  }
  val navApps=apps.filter{isNavigator(it.pkg)}.distinctBy{it.pkg}
  val quickNavigate:()->Unit={
   if(quickNavigator=="drivehome"){expanded=true}
   else navApps.firstOrNull{it.pkg==quickNavigator}?.let{launch(it)} ?: Toast.makeText(this,R.string.quick_nav_missing,Toast.LENGTH_SHORT).show()
  }
  val quickMusic:()->Unit={apps.firstOrNull{it.pkg=="com.archimede.drivewave"}?.let{launch(it)} ?: Toast.makeText(this,R.string.not_installed,Toast.LENGTH_SHORT).show()}
  val quickPhone:()->Unit={open(Intent(Intent.ACTION_DIAL))}
  val quickVehicle:()->Unit={vehicleInfo=true}

  var favoriteOnly by rememberSaveable { mutableStateOf(false) }
  var mapError by remember { mutableStateOf(false) }
  val scope=rememberCoroutineScope()
  val routingStore=remember { OfflineRoutingStore(this) }
  val routingPreview=remember { RoutingPreviewState() }
  var routingRevision by remember { mutableIntStateOf(0) }
  var routingBusy by remember { mutableStateOf(false) }
  var routingError by remember { mutableStateOf(false) }
  var routingCount by remember { mutableIntStateOf(0) }
  var compatibleCount by remember { mutableIntStateOf(0) }
  var italianIndexReady by remember { mutableStateOf(false) }
  var placeCountries by remember { mutableStateOf<List<String>>(emptyList()) }
  LaunchedEffect(routingRevision){ val info=withContext(Dispatchers.IO){Triple(routingStore.segmentCount(),routingStore.compatibleCount(),routingStore.ensureItalianIndex() to routingStore.placeCountries())};routingCount=info.first;compatibleCount=info.second;italianIndexReady=info.third.first;placeCountries=info.third.second }
  var showRoutingAdvanced by remember { mutableStateOf(false) }
  var searchCountries by remember { mutableStateOf<List<String>>(emptyList()) }
  val importPrefs=remember{getSharedPreferences(CountryImportService.PREFS,MODE_PRIVATE)}
  var importStatus by remember{mutableStateOf("idle")}
  var searchRows by remember{mutableIntStateOf(0)}
  var searchTotal by remember{mutableIntStateOf(0)}
  var searchBytes by remember{mutableStateOf(false)}
  var searchImportBusy by remember{mutableStateOf(false)}
  var searchImportError by remember{mutableStateOf(false)}
  var searchPending by remember{mutableStateOf(false)}
  fun refreshSearchImport(){
   val running=CountryImportService.active.get()
   val pending=importPrefs.contains("uri")
   val stored=importPrefs.getString("status","idle").orEmpty()
   val status=if(pending&&!running&&stored=="running")"paused" else stored
   if(importStatus!=status&&status=="done")routingRevision++
   importStatus=status;searchPending=pending
   searchImportBusy=running
   searchImportError=status=="error"
   searchRows=importPrefs.getInt("rows",0);searchTotal=importPrefs.getInt("total",0);searchBytes=importPrefs.getBoolean("bytes",false)
  }
  LaunchedEffect(Unit){while(true){refreshSearchImport();delay(500)}}
  LaunchedEffect(routingRevision){searchCountries=withContext(Dispatchers.IO){routingStore.countrySearch.installed()}}
  val searchFile=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
   if(uri!=null&&!CountryImportService.active.get()&&!importPrefs.contains("uri")&&!routingBusy&&!routingPreview.busy){
    try{
     contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
     check(importPrefs.edit().putString("uri",uri.toString()).putString("status","paused").putInt("rows",0).putInt("total",0).putBoolean("bytes",false).commit())
     searchPending=true
     CountryImportService.start(this)
    }catch(_:Exception){importPrefs.edit().putString("status","error").apply();searchImportError=true}
   }
  }
  val routeFiles=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris->
   if(uris.isNotEmpty()&&!routingBusy&&!routingPreview.busy){routingBusy=true;routingError=false;scope.launch{try{routingError=withContext(Dispatchers.IO){uris.map{routingStore.importSegment(it)}.any{!it}};routingRevision++}finally{routingBusy=false}}}
  }
  val placeFile=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
   if(uri!=null&&!routingBusy&&!routingPreview.busy){routingBusy=true;routingError=false;scope.launch{try{routingError=!withContext(Dispatchers.IO){routingStore.importPlaces(uri)};routingRevision++}finally{routingBusy=false}}}
  }
  var installedMaps by remember { mutableStateOf<Map<String,MapInfo?>>(emptyMap()) }
  LaunchedEffect(mapRevision) {
   installedMaps=withContext(Dispatchers.IO){stores.mapValues{it.value.info()}}
  }
  val archives=remember(installedMaps){installedMaps.mapNotNull{(id,info)->info?.let{LocalMapArchive(id,stores.getValue(id).file.absolutePath,it)}}}
  val mapPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
   if(uri!=null && !mapBusy) {
    val target=importSlot
    mapBusy=true;mapError=false;mapCancelled=false
    scope.launch {
     try {
      val ok=withContext(Dispatchers.IO){stores.getValue(target).importFile(uri)}
      mapError=!ok
      if(ok)mapRevision++
     } finally {mapBusy=false}
    }
   }
  }
  val importInto:(String)->Unit={slot->if(!mapBusy){importSlot=slot;mapPicker.launch(arrayOf("*/*"))}}
  val pickMap:()->Unit={importInto("custom")}
  val startDownload:(CountryMap)->Unit={region->
   if(!mapBusy){
    mapBusy=true;mapError=false;mapCancelled=false;downloadCancel.set(false);downloadRegion=region
    downloadProgress=0L to -1L
    scope.launch {
     try {
      val ok=withContext(Dispatchers.IO) {
       stores.getValue(region.id).download(region,{downloadCancel.get()}){n,total->downloadProgress=n to total}
      }
      mapCancelled=downloadCancel.get()&&!ok
      mapError=!ok&&!mapCancelled
      if(ok)mapRevision++
     } finally {downloadRegion=null;mapBusy=false}
    }
   }
  }
  val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
  DisposableEffect(lifecycle) {
   val observer=androidx.lifecycle.LifecycleEventObserver{_,event->
    if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP)downloadCancel.set(true)
   }
   lifecycle.addObserver(observer)
   onDispose {downloadCancel.set(true);lifecycle.removeObserver(observer)}
  }
  var zonedNow by remember { mutableStateOf(ZonedDateTime.now()) }
  LaunchedEffect(Unit) { while(true) { zonedNow=ZonedDateTime.now(); delay(1000) } }
  val now=zonedNow.toLocalDateTime()
  val validSolar=solarDay?.takeIf{gpsEnabled && it.matches(zonedNow)}
  val updateSolar:(android.location.Location)->Unit={fix->
   val instant=ZonedDateTime.now()
   val minute=instant.toEpochSecond()/60L
   if(gpsEnabled && (solarMinute!=minute || solarDay?.matches(instant)!=true)){
    solarMinute=minute
    solarDay=SolarTheme.calculate(instant,fix.latitude,fix.longitude)
   }
  }
  val dark=SolarTheme.dark(mode,zonedNow,validSolar)
  val accent by animateColorAsState(if(dark) Color(0xFFF06470) else Color(0xFFB91C30),animationSpec=tween(220),label="accent")
  val ink=if(dark) Color(0xFFF1F1F4) else Color(0xFF202126)
  val muted=if(dark) Color(0xFFB7B9BE) else Color(0xFF555961)
  val panel=if(dark) Color(0xFF1B1C20) else Color.White
  val bg=if(dark) Color(0xFF0E0E10) else Color(0xFFECEEF0)
  val tint by animateColorAsState(if(dark) Color(0xFF49232A) else Color(0xFFF8DDE1),animationSpec=tween(220),label="tint")
  val colors=if(dark) darkColorScheme(primary=accent,onPrimary=Color(0xFF161014),secondary=muted,secondaryContainer=tint,onSecondaryContainer=accent,background=bg,onBackground=ink,surface=panel,onSurface=ink,onSurfaceVariant=muted,outline=Color(0xFF777981)) else lightColorScheme(primary=accent,onPrimary=Color.White,secondary=muted,secondaryContainer=tint,onSecondaryContainer=accent,background=bg,onBackground=ink,surface=panel,onSurface=ink,onSurfaceVariant=muted,outline=Color(0xFF777981))
  SideEffect {
   WindowCompat.getInsetsController(window,window.decorView).apply {
    isAppearanceLightStatusBars=!dark
    isAppearanceLightNavigationBars=!dark
   }
  }
  val toggleFavorite: (LaunchApp)->Unit = { app ->
   favorites=if(app.id in favorites) favorites-app.id else favorites+app.id
   prefs.edit().putStringSet("favorites",favorites).apply()
  }
  val toggleHidden: (LaunchApp)->Unit = { app ->
   hidden=if(app.id in hidden) hidden-app.id else hidden+app.id
   prefs.edit().putStringSet("hidden",hidden).apply()
  }
  BackHandler(page!=0 || expanded) { routingPreview.searchOpen=false;expanded=false;page=0 }
  MaterialTheme(colorScheme=colors) {
   downloadPrompt?.let { region -> AlertDialog(onDismissRequest={downloadPrompt=null},title={Text(stringResource(region.title))},text={Text(stringResource(R.string.country_download_disclosure,region.approximateSize))},confirmButton={TextButton(onClick={downloadPrompt=null;startDownload(region)}){Text(stringResource(R.string.country_download))}},dismissButton={TextButton(onClick={downloadPrompt=null}){Text(stringResource(android.R.string.cancel))}}) }
   if(vehicleInfo) AlertDialog(
    onDismissRequest={vehicleInfo=false},
    title={Text(stringResource(R.string.quick_vehicle))},
    text={Text(stringResource(R.string.vehicle_unconnected))},
    confirmButton={TextButton(onClick={vehicleInfo=false;expanded=false;page=2}){Text(stringResource(R.string.settings))}},
    dismissButton={TextButton(onClick={vehicleInfo=false}){Text(stringResource(android.R.string.cancel))}})
   if(consent!=0) AlertDialog(
    onDismissRequest={consent=0},
    title={Text(stringResource(when(consent){1->R.string.map_online_mode;2->R.string.gps_assisted;4->R.string.google_integrated;else->R.string.gps_google}))},
    text={Text(stringResource(when(consent){1->R.string.online_disclosure;2->R.string.assisted_disclosure;4->R.string.google_map_disclosure;else->R.string.google_disclosure}))},
    confirmButton={TextButton(onClick={when(consent){1->setHomeMap("online");2->setProvider(1);3->setProvider(2);4->setHomeMap("google")};consent=0}){Text(stringResource(R.string.consent_enable))}},
    dismissButton={TextButton(onClick={consent=0}){Text(stringResource(android.R.string.cancel))}})
   Surface(Modifier.fillMaxSize(),color=bg) {
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal=14.dp)) {
     if(!expanded || page!=0) Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
      Image(painterResource(R.drawable.ic_drivehome),contentDescription=null,modifier=Modifier.size(34.dp))
      Text("DriveHome",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Medium,modifier=Modifier.weight(1f))
      Column(horizontalAlignment=Alignment.End) {
       Text(now.format(DateTimeFormatter.ofPattern("HH:mm")),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
       if(page==0) Text(now.format(DateTimeFormatter.ofPattern("EEE, d MMM")),style=MaterialTheme.typography.labelSmall,color=muted,maxLines=1)
      }
     }
     BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
      val wide=maxWidth>maxHeight
      val hasInstrumentSpace=maxHeight>=300.dp
      val minMapHeight=if(showSpeed || showRpm) 300.dp else 220.dp
      val portraitMapHeight=(maxHeight-188.dp).coerceAtLeast(minMapHeight)
      key(page) { when(page) {
       0 -> {
        if(expanded) {
         OfflineNavigationPanel(Modifier.fillMaxSize(),archives,mapRevision,routingStore,routingPreview,mapBusy,mapError,dark,gpsEnabled,setGpsEnabled,updateSolar,onlineMap,googleMap,assistedGps,googleGps,headingUp,autoZoom,perspective,showSpeed,false,true,{expanded=false},pickMap)
        } else if(wide) Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
         OfflineNavigationPanel(Modifier.weight(1.25f).fillMaxHeight().padding(bottom=8.dp),archives,mapRevision,routingStore,routingPreview,mapBusy,mapError,dark,gpsEnabled,setGpsEnabled,updateSolar,onlineMap,googleMap,assistedGps,googleGps,headingUp,autoZoom,perspective,showSpeed && hasInstrumentSpace,showRpm && hasInstrumentSpace,false,{expanded=true},pickMap)
         LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(10.dp)) {
          item { RadioPanel() }; item { QuickActions(quickNavigate,quickMusic,quickPhone,quickVehicle) }
         }
        } else LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=4.dp)) {
         item { OfflineNavigationPanel(Modifier.fillMaxWidth().height(portraitMapHeight),archives,mapRevision,routingStore,routingPreview,mapBusy,mapError,dark,gpsEnabled,setGpsEnabled,updateSolar,onlineMap,googleMap,assistedGps,googleGps,headingUp,autoZoom,perspective,showSpeed,showRpm,false,{expanded=true},pickMap) }
         item { RadioPanel() }
         item { QuickActions(quickNavigate,quickMusic,quickPhone,quickVehicle) }
        }
       }
       1 -> {
        var query by rememberSaveable { mutableStateOf("") }
        
        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
         OutlinedTextField(query,{query=it},label={Text(stringResource(R.string.search))},singleLine=true,shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth())
         Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
          FilterChip(selected=!favoriteOnly,onClick={favoriteOnly=false},label={Text(stringResource(R.string.apps))})
          FilterChip(selected=favoriteOnly,onClick={favoriteOnly=true},label={Text(stringResource(R.string.favorites))})
         }
         val visible=apps.filter{it.label.contains(query,true) && it.id !in hidden && (!favoriteOnly || it.id in favorites)}
         LazyVerticalGrid(columns=GridCells.Adaptive(96.dp),modifier=Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=8.dp)) {
          items(visible,key={it.id}) { app ->
           AppTile(app,app.id in favorites,{launch(app)},{toggleFavorite(app)},{toggleHidden(app)})
          }
         }
        }
       }
       2 -> LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(top=8.dp,bottom=12.dp)) {
        item { SectionTitle(R.string.home_map_provider) }
        item { NavigatorChoice(stringResource(R.string.drivehome_offline),homeMap=="offline"){selectHomeMap("offline")} }
        item { NavigatorChoice(stringResource(R.string.drivehome_online),homeMap=="online"){selectHomeMap("online")} }
        item { NavigatorChoice(stringResource(R.string.google_integrated),homeMap=="google"){selectHomeMap("google")} }
        if(!BuildConfig.GOOGLE_MAPS_CONFIGURED) item { Text(stringResource(R.string.google_map_unconfigured),color=muted,style=MaterialTheme.typography.bodySmall) }
        item { Text(stringResource(R.string.external_nav_hint),color=muted,style=MaterialTheme.typography.bodySmall) }
        item { Text(stringResource(R.string.online_disclosure),color=muted,style=MaterialTheme.typography.bodySmall) }
        item { TextButton(onClick={open(Intent(Intent.ACTION_VIEW,Uri.parse("https://policies.google.com/privacy")))}){Text(stringResource(R.string.google_privacy_link))} }
        item { TextButton(onClick={open(Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com/intl/it_it/help/terms_maps/")))}){Text(stringResource(R.string.google_terms_link))} }
        item { SectionTitle(R.string.quick_nav_settings) }
        item { Text(stringResource(R.string.quick_nav_explanation),color=muted,style=MaterialTheme.typography.bodySmall) }
        item { NavigatorChoice("DriveHome",quickNavigator=="drivehome"){quickNavigator="drivehome";prefs.edit().putString("quick_navigator",quickNavigator).apply()} }
        items(navApps,key={"quick-"+it.pkg}) { app ->
         NavigatorChoice(app.label,quickNavigator==app.pkg){quickNavigator=app.pkg;prefs.edit().putString("quick_navigator",quickNavigator).apply()}
        }
        if(quickNavigator!="drivehome" && navApps.none{it.pkg==quickNavigator}) item { Text(stringResource(R.string.quick_nav_missing),color=accent) }
        item { SectionTitle(R.string.home_instruments) }
        item { Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(stringResource(R.string.show_speed),modifier=Modifier.weight(1f));Switch(checked=showSpeed,onCheckedChange={showSpeed=it;prefs.edit().putBoolean("home_speed",it).apply()})} }
        item { Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(stringResource(R.string.show_rpm),modifier=Modifier.weight(1f));Switch(checked=showRpm,onCheckedChange={showRpm=it;prefs.edit().putBoolean("home_rpm",it).apply()})} }
        item { Text(stringResource(R.string.instrument_disclosure),color=muted,style=MaterialTheme.typography.bodySmall) }
        item { Text(stringResource(R.string.theme),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(vertical=8.dp)) }
        items(ThemeMode.entries.toList()) { option ->
         Card(colors=CardDefaults.cardColors(containerColor=panel),shape=RoundedCornerShape(12.dp)) {
          Row(Modifier.fillMaxWidth().clickable { mode=option; prefs.edit().putString("theme",mode.name).apply() }.padding(4.dp),verticalAlignment=Alignment.CenterVertically) {
           RadioButton(selected=mode==option,onClick={mode=option;prefs.edit().putString("theme",mode.name).apply()})
           Text(stringResource(when(option){ThemeMode.AUTOMATIC->R.string.automatic;ThemeMode.LIGHT->R.string.light;ThemeMode.DARK->R.string.dark}))
          }
         }
        }
        if(mode==ThemeMode.AUTOMATIC) item {
         val solar=validSolar
         Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)) {
          Text(stringResource(if(solar!=null)R.string.solar_active else R.string.solar_fallback),color=muted,style=MaterialTheme.typography.bodySmall)
          if(solar!=null) {
           val fmt=DateTimeFormatter.ofPattern("HH:mm")
           val rise=solar.sunrise?.atZone(solar.zone)?.format(fmt) ?: "—"
           val set=solar.sunset?.atZone(solar.zone)?.format(fmt) ?: "—"
           Text(stringResource(R.string.solar_times,rise,set),color=ink,style=MaterialTheme.typography.bodyMedium)
           if(solar.transitions.isEmpty())Text(stringResource(if(solar.startsLight)R.string.solar_polar_day else R.string.solar_polar_night),color=muted,style=MaterialTheme.typography.bodySmall)
          }
         }
        }
        item { SectionTitle(R.string.hidden_apps) }
        val hiddenApps=apps.filter{it.id in hidden}
        if(hiddenApps.isEmpty()) item { Text(stringResource(R.string.no_hidden_apps),color=muted) }
        items(hiddenApps,key={"hidden-"+it.id}) { app ->
         Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
          AppIcon(app,Modifier.size(36.dp));Text(app.label,modifier=Modifier.weight(1f))
          TextButton(onClick={toggleHidden(app)}){Text(stringResource(R.string.unhide_app))}
         }
        }
        item { SectionTitle(R.string.map_orientation) }
        item { NavigatorChoice(stringResource(R.string.north_up),!headingUp){headingUp=false;prefs.edit().putBoolean("heading_up",false).apply()} }
        item { NavigatorChoice(stringResource(R.string.heading_up),headingUp){headingUp=true;prefs.edit().putBoolean("heading_up",true).apply()} }
        item { Text(stringResource(R.string.heading_explanation),color=muted,style=MaterialTheme.typography.bodySmall) }
        item { Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(stringResource(R.string.auto_zoom),modifier=Modifier.weight(1f));Switch(checked=autoZoom,onCheckedChange={autoZoom=it;prefs.edit().putBoolean("auto_zoom",it).apply()})} }
        item { Text(stringResource(R.string.auto_zoom_explanation),color=muted,style=MaterialTheme.typography.bodySmall) }
        item { Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(stringResource(R.string.map_perspective),modifier=Modifier.weight(1f));Switch(checked=perspective,onCheckedChange={perspective=it;prefs.edit().putBoolean("map_perspective",it).apply()})} }
        item { Text(stringResource(R.string.map_perspective_explanation),color=muted,style=MaterialTheme.typography.bodySmall) }
        item { SectionTitle(R.string.gps_provider) }
        item { NavigatorChoice(stringResource(R.string.gps_satellite_only),!assistedGps && !googleGps){setProvider(0)} }
        item { NavigatorChoice(stringResource(R.string.gps_assisted),assistedGps){if(!assistedGps)consent=2} }
        item { NavigatorChoice(stringResource(R.string.gps_google),googleGps){if(!googleGps)consent=3} }
        item { Text(stringResource(R.string.gps_privacy),color=muted,style=MaterialTheme.typography.bodySmall) }
        if(gpsEnabled) item { OutlinedButton(onClick={setGpsEnabled(false)},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.gps_disable))} }
        item { SectionTitle(R.string.offline_map) }
        item { Text(stringResource(R.string.country_map_intro),color=muted) }
        if(archives.isNotEmpty()) item { Text(stringResource(R.string.map_library_summary,archives.size,archives.sumOf{it.info.bytes}/1048576L),style=MaterialTheme.typography.bodyMedium,color=accent) }
        if(homeMap!="offline" && archives.isNotEmpty()) item { OutlinedButton(onClick={setHomeMap("offline")},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.drivehome_offline))} }
        if(mapError) item { Text(stringResource(R.string.map_invalid),color=accent) }
        if(mapCancelled) item { Text(stringResource(R.string.country_cancelled),color=muted) }
        CountryMap.entries.forEach { region ->
         item(key="country-"+region.id) {
          val installed=installedMaps[region.id]
          Card(shape=RoundedCornerShape(14.dp)) {
           Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
             Text(stringResource(region.title),style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
             if(installed!=null)Text("✓",color=accent,style=MaterialTheme.typography.titleLarge)
            }
            Text(if(installed==null)stringResource(R.string.country_not_installed,region.approximateSize) else stringResource(R.string.country_installed,installed.bytes/1048576L),style=MaterialTheme.typography.bodySmall,color=muted)
            val code=if(region==CountryMap.ITALY)"IT" else "MA"
            Text(stringResource(if(code in searchCountries)R.string.country_search_installed else if(code=="IT"&&TrustedNorthPack.SCOPE in searchCountries)R.string.country_search_north_installed else R.string.country_search_missing),style=MaterialTheme.typography.bodySmall,color=muted)
            Button(onClick={downloadPrompt=region},enabled=!mapBusy&&!searchImportBusy,modifier=Modifier.fillMaxWidth()){
             Text(stringResource(if(installed==null)R.string.country_download else R.string.country_update))
            }
            if(downloadRegion==region){
             val (received,total)=downloadProgress
             if(received>=0L&&total>0L)LinearProgressIndicator(progress={(received.toDouble()/total).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
             else LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
             Text(if(received<0L)stringResource(R.string.country_unpacking) else stringResource(R.string.country_downloaded,received/1048576L),style=MaterialTheme.typography.bodySmall)
             TextButton(onClick={downloadCancel.set(true)}){Text(stringResource(android.R.string.cancel))}
            }
            if(showRoutingAdvanced&&installed!=null)TextButton(onClick={
             mapBusy=true;scope.launch{
              try {
               withContext(Dispatchers.IO){stores.getValue(region.id).remove()}
               mapRevision++
              } finally {mapBusy=false}
             }
            },enabled=!mapBusy){Text(stringResource(R.string.remove_map))}
            if(showRoutingAdvanced){
             TextButton(onClick={open(Intent(Intent.ACTION_VIEW,Uri.parse(region.url)))},enabled=!mapBusy){Text(stringResource(R.string.country_external_download))}
             TextButton(onClick={importInto(region.id)},enabled=!mapBusy){Text(stringResource(R.string.import_map))}
            }
           }
          }
         }
        }
        item { SectionTitle(R.string.country_search_title) }
        item { Text(stringResource(R.string.country_search_explain),color=muted,style=MaterialTheme.typography.bodySmall) }
        item { Button(onClick={open(Intent(Intent.ACTION_VIEW,Uri.parse(TrustedNorthPack.DOWNLOAD)))},enabled=!searchImportBusy&&!searchPending,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.country_search_north_download))} }
        if(showRoutingAdvanced)item { TextButton(onClick={open(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/archimede-projects/DriveHome/releases")))},enabled=!searchImportBusy){Text(stringResource(R.string.country_search_download))} }
        item { OutlinedButton(onClick={searchFile.launch(arrayOf("*/*"))},enabled=!searchPending&&!searchImportBusy&&!routingBusy&&!routingPreview.busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.country_search_import))} }
        if(searchPending||searchImportBusy)item {
         Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
          Text(stringResource(if(searchImportBusy)R.string.country_import_background else R.string.country_import_paused),style=MaterialTheme.typography.bodyMedium)
          if(searchTotal>0){
           val fraction=(searchRows.toFloat()/searchTotal).coerceIn(0f,1f)
           LinearProgressIndicator(progress={fraction},modifier=Modifier.fillMaxWidth())
           Text(stringResource(R.string.country_import_percent,(fraction*100).toInt().coerceAtMost(99)))
          }else if(searchImportBusy)LinearProgressIndicator(Modifier.fillMaxWidth())
          Text(if(searchBytes)stringResource(R.string.country_import_bytes,searchRows/1000000,searchTotal/1000000)else stringResource(R.string.country_search_progress,searchRows))
          Row{
           TextButton(onClick={
            if(searchImportBusy)CountryImportService.command(this@MainActivity,CountryImportService.PAUSE)
            else runCatching{CountryImportService.start(this@MainActivity)}.onFailure{importPrefs.edit().putString("status","error").apply()}
           }){Text(stringResource(if(searchImportBusy)R.string.country_import_pause else R.string.country_import_resume))}
           TextButton(onClick={
            if(searchImportBusy)CountryImportService.command(this@MainActivity,CountryImportService.CANCEL)
            else scope.launch{withContext(Dispatchers.IO){CountryImportService.discard(applicationContext)};refreshSearchImport()}
           }){Text(stringResource(android.R.string.cancel))}
          }
         }
        }
        if(importStatus=="done")item { Text(stringResource(R.string.country_import_done),color=accent) }
        if(searchImportError)item { Text(stringResource(R.string.country_import_failed),color=accent) }
        if(showRoutingAdvanced){
        item { SectionTitle(R.string.country_custom) }
        installedMaps["custom"]?.let { info -> item { Text(stringResource(R.string.map_installed,info.name.ifBlank{info.archive.uppercase(java.util.Locale.ROOT)},info.schema,info.bytes/1048576L,info.maxZoom),color=muted) } }
        item { Text(stringResource(R.string.map_privacy),color=muted) }
        item { OutlinedButton(onClick={importInto("custom")},enabled=!mapBusy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.import_map))} }
        if(installedMaps["custom"]!=null) item { OutlinedButton(onClick={mapBusy=true;scope.launch { try{withContext(Dispatchers.IO){stores.getValue("custom").remove()};mapRevision++}finally{mapBusy=false} } },enabled=!mapBusy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.remove_map))} }
        }
        item { Text(stringResource(R.string.country_credit),style=MaterialTheme.typography.bodySmall,color=muted) }
        item { SectionTitle(R.string.route_data_title) }
        item { Text(stringResource(R.string.route_data_explanation),color=muted) }
        item { Text(stringResource(R.string.route_data_status,routingCount,placeCountries.joinToString(", ").ifBlank{"—"}),color=muted) }
        item { Text(stringResource(R.string.route_data_compatible,compatibleCount,routingCount),color=if(compatibleCount<routingCount)accent else muted) }
        item { Text(stringResource(if(italianIndexReady)R.string.route_italy_ready else R.string.route_italy_loading),color=muted) }
        item { TextButton(onClick={showRoutingAdvanced=!showRoutingAdvanced}){Text(stringResource(if(showRoutingAdvanced) R.string.route_hide_advanced else R.string.route_show_advanced))} }
        if(showRoutingAdvanced){
        item { TextButton(onClick={open(Intent(Intent.ACTION_VIEW,Uri.parse("https://brouter.de/brouter/segments4/")))}){Text(stringResource(R.string.route_data_download))} }
        item { OutlinedButton(onClick={routeFiles.launch(arrayOf("*/*"))},enabled=!routingBusy&&!routingPreview.busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.route_data_import))} }
        item { TextButton(onClick={open(Intent(Intent.ACTION_VIEW,Uri.parse("https://download.geonames.org/export/dump/")))}){Text(stringResource(R.string.route_places_download))} }
        item { OutlinedButton(onClick={placeFile.launch(arrayOf("*/*"))},enabled=!routingBusy&&!routingPreview.busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.route_places_import))} }
        }
        if(routingBusy)item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if(routingError)item { Text(stringResource(R.string.route_import_error),color=accent) }
        item { Text(stringResource(R.string.route_credits),style=MaterialTheme.typography.bodySmall,color=muted) }
        item { SectionTitle(R.string.system) }
        item { OutlinedButton(onClick={open(Intent(Settings.ACTION_HOME_SETTINGS))},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.default_home))} }
        item { OutlinedButton(onClick={open(Intent(Settings.ACTION_SETTINGS))},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.android_settings))} }
        item { Text("DriveHome "+BuildConfig.VERSION_NAME,color=muted,style=MaterialTheme.typography.labelLarge) }
       }
      }
     }
     }
     if(!expanded || page!=0) NavigationBar(containerColor=panel,tonalElevation=0.dp,windowInsets=WindowInsets(0,0,0,0)) {
      listOf(R.string.home,R.string.apps,R.string.settings).forEachIndexed { index,label ->
       NavigationBarItem(selected=page==index,onClick={page=index},icon={Icon(painterResource(listOf(R.drawable.ic_sport_home,R.drawable.ic_sport_apps,R.drawable.ic_map_settings)[index]),contentDescription=null,modifier=Modifier.size(24.dp))},label={Text(stringResource(label))},
        colors=NavigationBarItemDefaults.colors(selectedIconColor=accent,selectedTextColor=accent,indicatorColor=tint,unselectedIconColor=muted,unselectedTextColor=muted))
      }
     }
    }
   }
  }
 }
 @Composable private fun SectionTitle(id:Int) { Text(stringResource(id),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(top=6.dp)) }
 @Composable private fun NavigatorChoice(label:String,selected:Boolean,onClick:()->Unit) {
  Row(Modifier.fillMaxWidth().clickable(onClick=onClick),verticalAlignment=Alignment.CenterVertically) {
   RadioButton(selected=selected,onClick=onClick); Text(label)
  }
 }
 @Composable private fun DatePanel(now:LocalDateTime) {
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) { Text(now.format(DateTimeFormatter.ofPattern("HH:mm")),fontSize=32.sp,fontWeight=FontWeight.Light); Text(now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")),color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.weight(1f)) }
 }
 @Composable private fun AppIcon(app:LaunchApp,modifier:Modifier=Modifier) {
  val icon=remember(app.component) { runCatching {
   val d=packageManager.getActivityIcon(app.component)
   val bitmap=Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888)
   d.setBounds(0,0,96,96);d.draw(android.graphics.Canvas(bitmap));bitmap.asImageBitmap()
  }.getOrNull() }
  if(icon!=null) Image(icon,contentDescription=null,modifier=modifier)
  else Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){Text(app.label.take(1))}
 }
 @OptIn(ExperimentalFoundationApi::class)
 @Composable private fun AppTile(app:LaunchApp,favorite:Boolean,onLaunch:()->Unit,onFavorite:()->Unit,onHide:()->Unit) {
  val favoriteLabel=stringResource(if(favorite) R.string.remove_favorite else R.string.add_favorite)
  var menu by remember { mutableStateOf(false) }
  Box(Modifier.fillMaxWidth().padding(3.dp)) {
   Column(Modifier.fillMaxWidth().height(100.dp).combinedClickable(onClick=onLaunch,onLongClick={menu=true},onLongClickLabel=stringResource(R.string.app_actions)).padding(4.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
    Box {
     AppIcon(app,Modifier.size(48.dp))
     if(favorite) Text("★",color=MaterialTheme.colorScheme.primary,fontSize=15.sp,modifier=Modifier.align(Alignment.TopEnd))
    }
    Spacer(Modifier.height(6.dp))
    Text(app.label,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelMedium,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
   }
   DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
    DropdownMenuItem(text={Text(favoriteLabel)},onClick={menu=false;onFavorite()})
    DropdownMenuItem(text={Text(stringResource(R.string.hide_app))},onClick={menu=false;onHide()})
   }
  }
 }
 @Composable private fun QuickActions(navigate:()->Unit,music:()->Unit,phone:()->Unit,vehicle:()->Unit) {
  val actions=listOf(
   Triple(R.drawable.ic_quick_navigation,R.string.quick_navigation,navigate),
   Triple(R.drawable.ic_quick_music,R.string.quick_music,music),
   Triple(R.drawable.ic_quick_phone,R.string.quick_phone,phone),
   Triple(R.drawable.ic_quick_vehicle,R.string.quick_vehicle,vehicle)
  )
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
   actions.forEachIndexed { index, action ->
    Card(onClick=action.third,modifier=Modifier.weight(1f).heightIn(min=66.dp),
     shape=RoundedCornerShape(12.dp),
     colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),
     border=BorderStroke(1.dp,if(index==0)MaterialTheme.colorScheme.primary.copy(alpha=0.65f) else MaterialTheme.colorScheme.outline.copy(alpha=0.22f))) {
     Column(Modifier.fillMaxWidth().padding(vertical=8.dp,horizontal=2.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)) {
      Icon(painterResource(action.first),contentDescription=null,modifier=Modifier.size(25.dp),tint=if(index==0)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
      Text(stringResource(action.second),style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
     }
    }
   }
  }
 }
 @Composable private fun RadioPanel() {
  val radio=apps.firstOrNull{it.pkg=="com.archimede.drivewave"} ?: return
  val state=radioSession.state
  Card(modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),border=BorderStroke(1.dp,MaterialTheme.colorScheme.outline.copy(alpha=0.2f))) {
   Column(Modifier.padding(horizontal=10.dp,vertical=6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)) {
    Row(Modifier.fillMaxWidth().clickable{launch(radio)},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
     val artwork=state.artwork
     if(artwork!=null) Image(artwork.asImageBitmap(),contentDescription=null,modifier=Modifier.size(40.dp))
     else AppIcon(radio,Modifier.size(40.dp))
     Column(Modifier.weight(1f)) {
      Text("DriveWave",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
      Text(state.title ?: stringResource(if(state.connected) R.string.no_station else R.string.radio),style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
      state.subtitle?.let { Text(it,maxLines=1,overflow=TextOverflow.Ellipsis,color=MaterialTheme.colorScheme.onSurfaceVariant) }
     }
     Text("›",fontSize=26.sp,color=MaterialTheme.colorScheme.primary)
    }
    when {
     !state.verified -> Text(stringResource(R.string.unverified_radio),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
     !state.connected -> Text(stringResource(R.string.start_radio),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
     else -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically) {
      MediaButton("⏮",R.string.previous,state.canPrevious){radioSession.previous()}
      val playLabel=stringResource(if(state.playing) R.string.pause else R.string.play)
      FilledIconButton(onClick={radioSession.toggle()},enabled=if(state.playing)state.canPause else state.canPlay,modifier=Modifier.size(48.dp).semantics{contentDescription=playLabel}){Text(if(state.playing)"Ⅱ" else "▶",fontSize=24.sp)}
      MediaButton("⏭",R.string.next,state.canNext){radioSession.next()}
     }
    }
   }
  }
 }
 @Composable private fun MediaButton(symbol:String,label:Int,enabled:Boolean,onClick:()->Unit) {
  val description=stringResource(label)
  IconButton(onClick=onClick,enabled=enabled,modifier=Modifier.size(48.dp).semantics{contentDescription=description}) { Text(symbol,fontSize=24.sp) }
 }
}
