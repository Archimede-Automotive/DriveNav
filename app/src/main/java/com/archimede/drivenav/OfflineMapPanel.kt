package com.archimede.drivenav

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal class MapHandle(val fd:ParcelFileDescriptor,val header:PmtilesHeader,val archive:LocalMapArchive):java.io.Closeable {
 override fun close(){fd.close()}
 companion object {
  fun open(store:LibraryStore,tree:Uri):MapHandle {
   val fd=store.resolver.openFileDescriptor(store.document(tree,"maps","italy.pmtiles"),"r") ?: error("Map unavailable")
   try {
    require(fd.statSize>=127)
    val path="/proc/self/fd/"+fd.fd
    val h=PmtilesHeader.read(File(path))
    val layers=JSONObject(h.metadata).getJSONArray("vector_layers")
    require(layers.length() in 1..128)
    val names=(0 until layers.length()).map{layers.getJSONObject(it).getString("id")}.toSet()
    require("streets" in names && "place_labels" in names)
    val info=MapInfo(MapPosition(h.centerZoom,0,0),h.minZoom,h.maxZoom,"© OpenStreetMap contributors",layers=names,bytes=fd.statSize,bounds=h.bounds)
    return MapHandle(fd,h,LocalMapArchive("italy",path,info))
   } catch(e:Exception){fd.close();throw e}
  }
 }
}
@Composable internal fun OfflineMapPanel(store:LibraryStore,tree:Uri,dark:Boolean,target:CityResult?,modifier:Modifier=Modifier) {
 var handle by remember(tree){mutableStateOf<MapHandle?>(null)}
 var error by remember(tree){mutableStateOf(false)}
 LaunchedEffect(tree){
  var owned:MapHandle?=null
  try {
   withContext(Dispatchers.IO){owned=MapHandle.open(store,tree)}
   handle=owned
   kotlinx.coroutines.awaitCancellation()
  } catch(e:CancellationException){throw e}
    catch(_:Exception){error=true}
  finally {owned?.close()}
 }
 if(error){Text("Mappa non accessibile come file locale. Verifica cartella e provider Android.");return}
 val h=handle
 if(h==null){CircularProgressIndicator();return}
 key(h,dark){MapSurface(h,dark,target,modifier)}
}
@Composable private fun MapSurface(handle:MapHandle,dark:Boolean,target:CityResult?,modifier:Modifier){
 val context=LocalContext.current
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 var map by remember{mutableStateOf<MapLibreMap?>(null)}
 var ready by remember{mutableStateOf(false)}
 var failed by remember{mutableStateOf(false)}
 val view=remember{
  MapLibre.getInstance(context)
  MapLibre.setConnected(false)
  MapView(context,MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply{onCreate(null)}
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
  view.addOnDidFailLoadingMapListener{if(!disposed)failed=true}
  view.getMapAsync{m->if(!disposed){
   map=m
   m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(handle.header.centerLat,handle.header.centerLon),handle.header.centerZoom.toDouble()))
   m.setStyle(Style.Builder().fromJson(offlineStyle(listOf(handle.archive),dark))){if(!disposed)ready=true}
  }}
  onDispose{disposed=true;lifecycle.removeObserver(observer);stop();view.onDestroy()}
 }
 LaunchedEffect(map,ready,target){if(ready && target!=null)map?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(target.lat,target.lon),12.0))}
 Column(modifier){
  Box(Modifier.fillMaxWidth().height(440.dp)){
   AndroidView(factory={view},modifier=Modifier.fillMaxSize())
  }
  if(failed)Text("Errore di rendering: verifica compatibilità del file e del provider.",color=MaterialTheme.colorScheme.error)
  else if(!ready)Text("Caricamento mappa locale…")
  Text("© OpenStreetMap contributors · Mappa offline",style=MaterialTheme.typography.bodySmall)
 }
}
