package com.archimede.drivenav

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.os.Handler
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

internal fun preciseGpsAllowed(context:Context)=context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED
internal data class GpsReading(val fix:GpsFix?,val kmh:Int?,val status:String,val diagnostic:String="GPS non attivo")

@SuppressLint("MissingPermission") // Runtime precise-permission check immediately before registration; SecurityException handled.
@Composable internal fun rememberGps(enabled:Boolean,permission:Boolean):GpsReading {
 val context=LocalContext.current
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 var raw by remember{mutableStateOf<GpsFix?>(null)}
 var status by remember{mutableStateOf("GPS disattivato")}
 var satellites by remember{mutableStateOf<Pair<Int,Int>?>(null)}
 var now by remember{mutableLongStateOf(SystemClock.elapsedRealtimeNanos())}
 LaunchedEffect(enabled,permission){
  if(enabled && permission)while(true){now=SystemClock.elapsedRealtimeNanos();delay(1000)}
 }
 DisposableEffect(enabled,permission,lifecycle){
  val manager=context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
  var listening=false
  var resumed=false
  var gnssRegistered=false
  val gnss=object:GnssStatus.Callback(){override fun onSatelliteStatusChanged(s:GnssStatus){if(resumed)satellites=(0 until s.satelliteCount).count{s.usedInFix(it)} to s.satelliteCount}}
  val listener=object:LocationListener{
   override fun onLocationChanged(location:Location){
    if(!resumed || !preciseGpsAllowed(context))return
    now=SystemClock.elapsedRealtimeNanos()
    val candidate=GpsFix(location.latitude,location.longitude,if(location.hasAccuracy())location.accuracy else Float.NaN,
     location.speed.takeIf{location.hasSpeed()},location.speedAccuracyMetersPerSecond.takeIf{location.hasSpeedAccuracy()},location.elapsedRealtimeNanos,
     location.bearing.takeIf{location.hasBearing()},location.bearingAccuracyDegrees.takeIf{location.hasBearingAccuracy()})
    if(GpsPolicy.accept(raw,candidate,now)){raw=candidate;status="GPS attivo"}
   }
   override fun onProviderEnabled(provider:String){if(resumed)status="Ricerca GPS…"}
   override fun onProviderDisabled(provider:String){raw=null;status="GPS del dispositivo disattivato"}
   @Deprecated("Legacy listener callback")
   override fun onStatusChanged(provider:String?,status:Int,extras:Bundle?){}
  }
  fun stop(){
   resumed=false
   if(listening)runCatching{manager.removeUpdates(listener)}
   if(gnssRegistered)runCatching{manager.unregisterGnssStatusCallback(gnss)}
   gnssRegistered=false;satellites=null;listening=false;raw=null
  }
  fun start(){
   if(listening)return
   if(!enabled){status="GPS disattivato";return}
   if(!permission || !preciseGpsAllowed(context)){status="Consenti la posizione precisa";return}
   if(!manager.allProviders.contains(LocationManager.GPS_PROVIDER)){status="Ricevitore GPS non disponibile";return}
   resumed=true
   try{
    status=if(manager.isProviderEnabled(LocationManager.GPS_PROVIDER))"Ricerca GPS…" else "GPS del dispositivo disattivato"
    manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,500L,0f,listener,Looper.getMainLooper());listening=true
    gnssRegistered=runCatching{manager.registerGnssStatusCallback(gnss,Handler(Looper.getMainLooper()))}.getOrDefault(false)
    // Warm start only with a recent real GNSS fix. Never use a stored stale position.
    manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let{listener.onLocationChanged(it)}
   }catch(_:Exception){stop();status="GPS non disponibile"}
  }
  val observer=LifecycleEventObserver{_,event->when(event){
   Lifecycle.Event.ON_RESUME->start()
   Lifecycle.Event.ON_PAUSE,Lifecycle.Event.ON_STOP->stop()
   else->Unit
  }}
  lifecycle.addObserver(observer)
  if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))start()
  onDispose{lifecycle.removeObserver(observer);stop()}
 }
 val fix=if(enabled&&permission)GpsPolicy.fresh(raw,now) else null
 val diagnostic=(fix?.let{"Precisione stimata: ±"+kotlin.math.round(it.accuracy).toInt()+" m · età: "+((now-it.elapsedNanos)/1_000_000_000L)+" s"} ?: status)+(satellites?.let{" · Satelliti usati: "+it.first+"/"+it.second} ?: "")
 return GpsReading(fix,GpsPolicy.kmh(fix),if(fix!=null)"GPS attivo" else if(status=="GPS attivo")"Ricerca GPS…" else status,diagnostic)
}
