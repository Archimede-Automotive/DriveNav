package com.archimede.drivenav

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import org.maplibre.android.style.sources.GeoJsonSource
import org.json.JSONObject
import org.json.JSONArray
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import org.maplibre.android.camera.CameraPosition
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable internal fun OfflineMapPanel(store:LibraryStore,tree:Uri,dark:Boolean,target:CityResult?,modifier:Modifier=Modifier,initialCamera:CameraPosition?=null,onCamera:(CameraPosition)->Unit={},gps:GpsReading=GpsReading(null,null,"GPS disattivato"),following:Boolean=false,recenter:Int=0,onLocate:()->Unit={},onGesture:()->Unit={},routes:List<RoutePreview> = emptyList(),chosenRoute:Int=0,routeFollowing:Boolean=false) {
 val context=LocalContext.current
 val scope=rememberCoroutineScope()
 var attempt by remember(tree){mutableIntStateOf(0)}
 var handle by remember(tree,attempt){mutableStateOf<MapHandle?>(null)}
 var error by remember(tree,attempt){mutableStateOf<MapAccessError?>(null)}
 var nativeFailed by remember(tree,attempt){mutableStateOf(false)}
 var copying by remember(tree){mutableStateOf(false)}
 var progress by remember(tree){mutableFloatStateOf(0f)}
 var copyMessage by remember(tree){mutableStateOf<String?>(null)}
 var copyJob by remember(tree){mutableStateOf<kotlinx.coroutines.Job?>(null)}
 LaunchedEffect(tree,attempt){
  var owned:MapHandle?=null
  try {
   withContext(Dispatchers.IO){owned=MapHandle.open(context,store,tree)}
   handle=owned
   kotlinx.coroutines.awaitCancellation()
  } catch(e:CancellationException){throw e}
    catch(e:MapAccessError){error=e}
    catch(_:Exception){error=MapAccessError("M09 · Accesso locale non riuscito",true)}
  finally {owned?.close()}
 }
 val failure=error
 val h=handle
 Column(modifier){
 if(failure!=null)Text(failure.code,color=MaterialTheme.colorScheme.error,modifier=Modifier.padding(16.dp))
 else if(h==null)CircularProgressIndicator()
 else key(h,dark){MapSurface(h,dark,target,Modifier.weight(1f).fillMaxWidth(),initialCamera,onCamera,gps,following,recenter,onLocate,onGesture,routes,chosenRoute,routeFollowing){nativeFailed=true}}
 if(failure?.offerCopy==true || (nativeFailed && h?.fd!=null)){
  Text("La cartella originale resta intatta. Se Android blocca la lettura diretta, puoi creare una copia privata della sola mappa (circa 1–2 GB aggiuntivi). Nessun download, nessun permesso nuovo.",style=MaterialTheme.typography.bodySmall)
  Button(enabled=!copying,onClick={
   copying=true;progress=0f;copyMessage=null
   copyJob=scope.launch{
    try{
     withContext(Dispatchers.IO){MapHandle.prepareCopy(context,store,tree){progress=it}}
     copyMessage=null;attempt++
    }catch(e:CancellationException){copyMessage="Copia annullata";throw e}
     catch(_:Exception){copyMessage="Copia non riuscita: controlla spazio libero e integrità"}
    finally{copying=false}
   }
  },modifier=Modifier.fillMaxWidth()){Text("Prepara copia locale (facoltativo)")}
 }
 if(copying){LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth());TextButton(onClick={copyJob?.cancel()}){Text("Annulla copia")}}
 copyMessage?.let{Text(it)}
 }
}
@Composable private fun MapSurface(handle:MapHandle,dark:Boolean,target:CityResult?,modifier:Modifier,initialCamera:CameraPosition?,onCamera:(CameraPosition)->Unit,gps:GpsReading,following:Boolean,recenter:Int,onLocate:()->Unit,onGesture:()->Unit,routes:List<RoutePreview>,chosenRoute:Int,routeFollowing:Boolean,onFailure:()->Unit){
 val context=LocalContext.current
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 val cameraCallback by rememberUpdatedState(onCamera)
 val gestureCallback by rememberUpdatedState(onGesture)
 var style by remember{mutableStateOf<Style?>(null)}
 var bearing by remember{mutableFloatStateOf(initialCamera?.bearing?.toFloat()?:0f)}
 var lastRecenter by remember{mutableIntStateOf(-1)}
 var map by remember{mutableStateOf<MapLibreMap?>(null)}
 var ready by remember{mutableStateOf(false)}
 var failed by remember{mutableStateOf(false)}
 val view=remember{
  MapLibre.getInstance(context)
  MapLibre.setConnected(false)
  MapView(context,MapLibreMapOptions.createFromAttributes(context).textureMode(true).logoEnabled(false).attributionEnabled(false).compassEnabled(false)).apply{onCreate(null)}
 }
 DisposableEffect(view,lifecycle){
  var started=false;var resumed=false;var disposed=false
  fun start(){if(!started){view.onStart();started=true}}
  fun resume(){start();if(!resumed){MapLibre.setConnected(false);view.onResume();resumed=true}}
  fun pause(){if(resumed){view.onPause();resumed=false}}
  fun stop(){pause();if(started){view.onStop();started=false}}
  val observer=LifecycleEventObserver{_,event->when(event){
   Lifecycle.Event.ON_START->start();Lifecycle.Event.ON_RESUME->resume()
   Lifecycle.Event.ON_PAUSE->pause();Lifecycle.Event.ON_STOP->stop();else->Unit
  }}
  lifecycle.addObserver(observer)
  if(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))start()
  if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))resume()
  view.addOnDidFailLoadingMapListener{if(!disposed){failed=true;onFailure()}}
  view.getMapAsync{m->if(!disposed){
   map=m
   if(initialCamera!=null)m.moveCamera(CameraUpdateFactory.newCameraPosition(initialCamera))
   else if(target!=null)m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(target.lat,target.lon),12.0))
   else m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(handle.header.centerLat,handle.header.centerLon),handle.header.centerZoom.toDouble()))
   m.addOnCameraIdleListener{bearing=m.cameraPosition.bearing.toFloat();cameraCallback(m.cameraPosition)}
   m.addOnCameraMoveStartedListener{reason->if(reason==MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE)gestureCallback()}
   m.setStyle(Style.Builder().fromJson(offlineStyle(listOf(handle.archive),dark))){s->if(!disposed){style=s;ready=true}}
  }}
  onDispose{disposed=true;lifecycle.removeObserver(observer);stop();view.onDestroy()}
 }
 LaunchedEffect(style,routes,chosenRoute,routeFollowing){
  fun geo(list:List<RoutePreview>):String=JSONObject().put("type","FeatureCollection").put("features",JSONArray().apply{
   list.forEach{route->put(JSONObject().put("type","Feature").put("properties",JSONObject()).put("geometry",JSONObject().put("type","LineString").put("coordinates",JSONArray().apply{route.points.forEach{p->put(JSONArray().put(p.lon).put(p.lat))}})))}
  }).toString()
  val chosen=routes.getOrNull(chosenRoute)
  style?.getSourceAs<GeoJsonSource>("route-alternatives")?.setGeoJson(geo(if(routeFollowing)emptyList() else routes.filterIndexed{i,_->i!=chosenRoute}))
  style?.getSourceAs<GeoJsonSource>("route-selected")?.setGeoJson(geo(listOfNotNull(chosen)))
 }
 LaunchedEffect(map,ready,routes,chosenRoute,routeFollowing){
  val chosen=routes.getOrNull(chosenRoute)
  if(ready&&!routeFollowing&&chosen!=null && chosen.points.size>=2){
   val p=chosen.points
   if(p.maxOf{it.lat}-p.minOf{it.lat}>0.00001 && p.maxOf{it.lon}-p.minOf{it.lon}>0.00001 && p.maxOf{it.lon}-p.minOf{it.lon}<180){
    val bounds=LatLngBounds.Builder().includes(p.map{LatLng(it.lat,it.lon)}).build()
    map?.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds,70))
   }else map?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(p.first().lat,p.first().lon),13.0))
  }
 }
 LaunchedEffect(style,gps.fix){
  val fix=gps.fix
  val json=if(fix==null)"{\"type\":\"FeatureCollection\",\"features\":[]}" else JSONObject().put("type","Feature").put("properties",JSONObject()).put("geometry",JSONObject().put("type","Point").put("coordinates",JSONArray().put(fix.lon).put(fix.lat))).toString()
  style?.getSourceAs<GeoJsonSource>("gps")?.setGeoJson(json)
 }
 LaunchedEffect(map,ready,gps.fix,following,recenter){
  val fix=gps.fix
  val m=map
  if(ready && following && fix!=null && m!=null){
   val p=LatLng(fix.lat,fix.lon)
   if(lastRecenter!=recenter){
    m.moveCamera(CameraUpdateFactory.newLatLngZoom(p,15.0));lastRecenter=recenter
   }else m.moveCamera(CameraUpdateFactory.newLatLng(p))
  }
 }
 Column(modifier){
  Box(Modifier.fillMaxWidth().weight(1f)){
   AndroidView(factory={view},modifier=Modifier.fillMaxSize())
   FilledTonalIconButton(onClick={map?.let{m->m.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(m.cameraPosition).bearing(0.0).build()))}},enabled=ready,modifier=Modifier.align(Alignment.TopStart).padding(10.dp).size(56.dp)){
    Icon(painterResource(R.drawable.ic_nav_compass),contentDescription="Orienta a nord",modifier=Modifier.size(28.dp).rotate(-bearing))
   }
   FilledTonalIconButton(onClick=onLocate,modifier=Modifier.align(Alignment.BottomEnd).padding(12.dp).size(56.dp),colors=IconButtonDefaults.filledTonalIconButtonColors(containerColor=if(following&&gps.fix!=null)Color(0xFF1968BE) else MaterialTheme.colorScheme.surfaceVariant,contentColor=if(following&&gps.fix!=null)Color.White else MaterialTheme.colorScheme.onSurfaceVariant)){
    Icon(painterResource(R.drawable.ic_nav_locate),contentDescription="Localizzami",modifier=Modifier.size(28.dp))
   }
   Column(Modifier.align(Alignment.BottomStart).padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
    if(gps.status!="GPS attivo" && gps.status!="GPS disattivato")Surface(shape=MaterialTheme.shapes.small,color=MaterialTheme.colorScheme.surface){Text(gps.status,modifier=Modifier.padding(6.dp),style=MaterialTheme.typography.labelMedium)}
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
     Surface(shape=CircleShape,color=MaterialTheme.colorScheme.surface,tonalElevation=4.dp,modifier=Modifier.size(84.dp)){
      Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
       Text(gps.kmh?.toString()?:"—",style=MaterialTheme.typography.headlineMedium)
       Text("km/h",style=MaterialTheme.typography.labelMedium)
      }
     }
     Surface(shape=CircleShape,color=MaterialTheme.colorScheme.surface,border=BorderStroke(2.dp,MaterialTheme.colorScheme.outline),modifier=Modifier.size(68.dp).semantics{contentDescription="Limite di velocità non disponibile"}){
      Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){Text("—",style=MaterialTheme.typography.headlineSmall);Text("Limite",style=MaterialTheme.typography.labelSmall)}
     }
    }
   }
   Column(Modifier.align(Alignment.TopEnd).padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
    Button(onClick={map?.let{it.animateCamera(CameraUpdateFactory.zoomIn())}},enabled=ready,modifier=Modifier.size(56.dp).semantics{contentDescription="Ingrandisci mappa"},contentPadding=PaddingValues(0.dp)){Text("+",style=MaterialTheme.typography.headlineSmall)}
    Button(onClick={map?.let{it.animateCamera(CameraUpdateFactory.zoomOut())}},enabled=ready,modifier=Modifier.size(56.dp).semantics{contentDescription="Riduci mappa"},contentPadding=PaddingValues(0.dp)){Text("−",style=MaterialTheme.typography.headlineSmall)}
   }
  }
  if(failed)Text("Errore di rendering: verifica compatibilità del file e del provider.",color=MaterialTheme.colorScheme.error)
  else if(!ready)Text("Caricamento mappa locale…")
 }
}
