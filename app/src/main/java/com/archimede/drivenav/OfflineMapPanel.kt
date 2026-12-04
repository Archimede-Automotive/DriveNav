package com.archimede.drivenav

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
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
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable internal fun OfflineMapPanel(store:LibraryStore,tree:Uri,dark:Boolean,target:CityResult?,modifier:Modifier=Modifier,initialCamera:CameraPosition?=null,onCamera:(CameraPosition)->Unit={}) {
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
 else key(h,dark){MapSurface(h,dark,target,Modifier.weight(1f).fillMaxWidth(),initialCamera,onCamera){nativeFailed=true}}
 if(failure?.offerCopy==true || (nativeFailed && h?.fd!=null)){
  Text("La cartella originale resta intatta. Se Android blocca la lettura diretta, puoi creare una copia privata della sola mappa (circa 1–2 GB aggiuntivi). Nessun download, nessun permesso nuovo.",style=MaterialTheme.typography.bodySmall)
  Button(enabled=!copying,onClick={
   copying=true;progress=0f;copyMessage=null
   copyJob=scope.launch{
    try{
     withContext(Dispatchers.IO){MapHandle.prepareCopy(context,store,tree){progress=it}}
     copyMessage="Copia locale verificata";attempt++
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
@Composable private fun MapSurface(handle:MapHandle,dark:Boolean,target:CityResult?,modifier:Modifier,initialCamera:CameraPosition?,onCamera:(CameraPosition)->Unit,onFailure:()->Unit){
 val context=LocalContext.current
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 val cameraCallback by rememberUpdatedState(onCamera)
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
  view.addOnDidFailLoadingMapListener{if(!disposed){failed=true;onFailure()}}
  view.getMapAsync{m->if(!disposed){
   map=m
   if(initialCamera!=null)m.moveCamera(CameraUpdateFactory.newCameraPosition(initialCamera))
   else if(target!=null)m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(target.lat,target.lon),12.0))
   else m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(handle.header.centerLat,handle.header.centerLon),handle.header.centerZoom.toDouble()))
   m.addOnCameraIdleListener{cameraCallback(m.cameraPosition)}
   m.setStyle(Style.Builder().fromJson(offlineStyle(listOf(handle.archive),dark))){if(!disposed)ready=true}
  }}
  onDispose{disposed=true;lifecycle.removeObserver(observer);stop();view.onDestroy()}
 }
 Column(modifier){
  Box(Modifier.fillMaxWidth().weight(1f)){
   AndroidView(factory={view},modifier=Modifier.fillMaxSize())
   Column(Modifier.align(Alignment.TopEnd).padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
    Button(onClick={map?.let{it.animateCamera(CameraUpdateFactory.zoomIn())}},enabled=ready,modifier=Modifier.size(56.dp).semantics{contentDescription="Ingrandisci mappa"},contentPadding=PaddingValues(0.dp)){Text("+",style=MaterialTheme.typography.headlineSmall)}
    Button(onClick={map?.let{it.animateCamera(CameraUpdateFactory.zoomOut())}},enabled=ready,modifier=Modifier.size(56.dp).semantics{contentDescription="Riduci mappa"},contentPadding=PaddingValues(0.dp)){Text("−",style=MaterialTheme.typography.headlineSmall)}
   }
  }
  if(failed)Text("Errore di rendering: verifica compatibilità del file e del provider.",color=MaterialTheme.colorScheme.error)
  else if(!ready)Text("Caricamento mappa locale…")
  Text(handle.mode+" · © OpenStreetMap contributors",style=MaterialTheme.typography.bodySmall)
 }
}
