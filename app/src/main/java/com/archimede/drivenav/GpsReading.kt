package com.archimede.drivenav

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

internal fun preciseGpsAllowed(context:Context)=context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED
internal data class GpsReading(val fix:GpsFix?,val kmh:Int?,val status:String,val diagnostic:String="GPS non attivo")

/** One lease for the one GNSS listener. A journey may take over an Activity lease,
 * but an Activity cannot interrupt a journey's lease. Main looper only. */
internal class GpsLease {
 private var owner:Any?=null
 private var journey=false
 fun claim(token:Any,priority:Boolean):Boolean{
  if(owner!==token&&journey&&!priority)return false
  owner=token;journey=priority;return true
 }
 fun release(token:Any):Boolean{
  if(owner!==token)return false
  owner=null;journey=false;return true
 }
 fun idle()=owner==null
}

@SuppressLint("MissingPermission")
internal class GpsMonitor(context:Context){
 private val app=context.applicationContext
 private val manager=app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
 private val handler=Handler(Looper.getMainLooper())
 private val lease=GpsLease()
 private var listening=false
 private var gnssRegistered=false
 private var raw:GpsFix?=null
 private var satellites:Pair<Int,Int>?=null
 private var status="GPS disattivato"
 private val fixFlow=kotlinx.coroutines.flow.MutableStateFlow<GpsFix?>(null)
 val fixes:kotlinx.coroutines.flow.StateFlow<GpsFix?> get()=fixFlow
 var reading by mutableStateOf(GpsReading(null,null,status))
  private set
 private val tick=object:Runnable{
  override fun run(){
   if(lease.idle())return
   if(!preciseGpsAllowed(app)){stopHardware();status="Consenti la posizione precisa";publish();return}
   publish();handler.postDelayed(this,1000)
  }
 }
 private val gnss=object:GnssStatus.Callback(){
  override fun onSatelliteStatusChanged(s:GnssStatus){if(listening){satellites=(0 until s.satelliteCount).count{s.usedInFix(it)} to s.satelliteCount;publish()}}
 }
 private val listener=object:LocationListener{
  override fun onLocationChanged(location:Location){
   if(!listening||lease.idle()||!preciseGpsAllowed(app)||location.isFromMockProvider)return
   val candidate=GpsFix(location.latitude,location.longitude,if(location.hasAccuracy())location.accuracy else Float.NaN,
    location.speed.takeIf{location.hasSpeed()},location.speedAccuracyMetersPerSecond.takeIf{location.hasSpeedAccuracy()},location.elapsedRealtimeNanos,
    location.bearing.takeIf{location.hasBearing()},location.bearingAccuracyDegrees.takeIf{location.hasBearingAccuracy()})
   if(GpsPolicy.accept(raw,candidate,SystemClock.elapsedRealtimeNanos())){raw=candidate;status="GPS attivo";publish()}
  }
  override fun onProviderEnabled(provider:String){if(listening){status="Ricerca GPS…";publish()}}
  override fun onProviderDisabled(provider:String){raw=null;status="GPS del dispositivo disattivato";publish()}
  @Deprecated("Legacy listener callback") override fun onStatusChanged(provider:String?,status:Int,extras:Bundle?){}
 }
 private fun publish(){
  val now=SystemClock.elapsedRealtimeNanos()
  val fix=if(preciseGpsAllowed(app)&&!lease.idle())GpsPolicy.fresh(raw,now) else null
  val label=if(fix!=null)"GPS attivo" else if(status=="GPS attivo")"Ricerca GPS…" else status
  val diagnostic=(fix?.let{"Precisione stimata: ±"+kotlin.math.round(it.accuracy).toInt()+" m · età: "+((now-it.elapsedNanos)/1_000_000_000L)+" s"}?:label)+(satellites?.let{" · Satelliti usati: "+it.first+"/"+it.second}?:"")
  reading=GpsReading(fix,GpsPolicy.kmh(fix),label,diagnostic);fixFlow.value=fix
 }
 fun claim(token:Any,priority:Boolean=false){
  if(!lease.claim(token,priority))return
  if(!preciseGpsAllowed(app)){stopHardware();status="Consenti la posizione precisa";publish();return}
  if(listening){publish();return}
  if(!manager.allProviders.contains(LocationManager.GPS_PROVIDER)){status="Ricevitore GPS non disponibile";publish();return}
  try{
   status=if(manager.isProviderEnabled(LocationManager.GPS_PROVIDER))"Ricerca GPS…" else "GPS del dispositivo disattivato"
   manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,500L,0f,listener,Looper.getMainLooper())
   listening=true
   gnssRegistered=runCatching{manager.registerGnssStatusCallback(gnss,handler)}.getOrDefault(false)
   manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let{listener.onLocationChanged(it)}
   handler.removeCallbacks(tick);handler.post(tick)
  }catch(_:Exception){stopHardware();status="GPS non disponibile"}
  publish()
 }
 private fun stopHardware(){
  handler.removeCallbacks(tick)
  if(listening)runCatching{manager.removeUpdates(listener)}
  if(gnssRegistered)runCatching{manager.unregisterGnssStatusCallback(gnss)}
  listening=false;gnssRegistered=false;raw=null;satellites=null
 }
 /** Starts the listener only when nobody holds it; never takes it from a journey or a screen. */
 fun claimIfIdle(token:Any){if(lease.idle())claim(token)}
 fun release(token:Any){if(lease.release(token)){stopHardware();status="GPS disattivato";publish()}}
 fun unavailable(enabled:Boolean,permission:Boolean){if(lease.idle()){status=if(enabled&&!permission)"Consenti la posizione precisa" else "GPS disattivato";publish()}}
}
internal object NavigationGps {
 private var instance:GpsMonitor?=null
 fun monitor(context:Context):GpsMonitor=instance?:GpsMonitor(context).also{instance=it}
}
@Composable internal fun rememberGps(enabled:Boolean,permission:Boolean):GpsReading {
 val context=LocalContext.current
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 val monitor=remember{NavigationGps.monitor(context)}
 val owner=remember{Any()}
 DisposableEffect(enabled,permission,lifecycle){
  fun start(){if(enabled&&permission)monitor.claim(owner)else monitor.unavailable(enabled,permission)}
  fun stop(){monitor.release(owner)}
  val observer=LifecycleEventObserver{_,event->when(event){
   Lifecycle.Event.ON_RESUME->start()
   Lifecycle.Event.ON_PAUSE,Lifecycle.Event.ON_STOP->stop()
   else->Unit
  }}
  lifecycle.addObserver(observer)
  if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))start()
  onDispose{lifecycle.removeObserver(observer);stop()}
 }
 return monitor.reading
}
