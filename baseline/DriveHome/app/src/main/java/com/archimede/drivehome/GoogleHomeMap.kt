package com.archimede.drivehome

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.location.Location
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.*

/** Only composed when a configured key and the user's map choice are present.
 * Reuses existing foreground fixes, without enabling a second GPS subscription.
 */
@Composable internal fun GoogleHomeMap(modifier:Modifier,dark:Boolean,location:Location?,follow:Boolean,recenter:Int,headingUp:Boolean,autoZoom:Boolean,perspective:Boolean,onGesture:()->Unit) {
 val context=LocalContext.current
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 val currentGesture by rememberUpdatedState(onGesture)
 val supported=remember(context){runCatching{GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)==ConnectionResult.SUCCESS}.getOrDefault(false)}
 if(!supported) {
  Box(modifier,contentAlignment=Alignment.Center){Text(stringResource(R.string.google_map_no_services),modifier=Modifier.padding(10.dp))}
  return
 }
 val view=remember(context){MapView(context)}
 var map by remember(view){mutableStateOf<GoogleMap?>(null)}
 var loaded by remember(view){mutableStateOf(false)}
 var failed by remember(view){mutableStateOf(false)}
 var delayed by remember(view){mutableStateOf(false)}
 var rendered by remember(view){mutableStateOf<Location?>(null)}
 var direction by remember(view){mutableStateOf<Double?>(null)}
 var marker by remember(view){mutableStateOf<Marker?>(null)}
 var accuracy by remember(view){mutableStateOf<Circle?>(null)}
 var arrowShown by remember(view){mutableStateOf(false)}
 var lastFollow by remember(view){mutableStateOf(false)}
 var lastRecenter by remember(view){mutableIntStateOf(-1)}
 var previousFix by remember(view){mutableStateOf<Location?>(null)}
 DisposableEffect(view,lifecycle) {
  var disposed=false;var started=false;var resumed=false;var created=false
  fun start(){if(created&&!started){view.onStart();started=true}}
  fun resume(){start();if(started&&!resumed){view.onResume();resumed=true}}
  fun pause(){if(resumed){view.onPause();resumed=false}}
  fun stop(){pause();if(started){view.onStop();started=false}}
  val observer=LifecycleEventObserver { _,event -> when(event){
   Lifecycle.Event.ON_START->start()
   Lifecycle.Event.ON_RESUME->resume()
   Lifecycle.Event.ON_PAUSE->pause()
   Lifecycle.Event.ON_STOP->stop()
   else->Unit
  }}
  val callbacks=object:android.content.ComponentCallbacks{
   override fun onConfigurationChanged(newConfig:android.content.res.Configuration){}
   override fun onLowMemory(){if(created&&!disposed)view.onLowMemory()}
  }
  try {
   view.onCreate(null);created=true
   context.registerComponentCallbacks(callbacks)
   lifecycle.addObserver(observer)
   if(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))start()
   if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))resume()
   view.getMapAsync { m ->
    if(!disposed){
     m.uiSettings.isMapToolbarEnabled=false
     m.uiSettings.isMyLocationButtonEnabled=false
     m.uiSettings.isZoomControlsEnabled=false
     m.setOnCameraMoveStartedListener { reason->if(reason==GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE)currentGesture() }
     m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(42.5,12.5),5f))
     m.setOnMapLoadedCallback{if(!disposed)loaded=true}
     map=m
    }
   }
  } catch(_:Exception){failed=true}
  onDispose {
   disposed=true;lifecycle.removeObserver(observer)
   runCatching{context.unregisterComponentCallbacks(callbacks)}
   runCatching{stop();if(created)view.onDestroy()}
  }
 }
 LaunchedEffect(map,dark){map?.setMapStyle(if(dark)MapStyleOptions(NIGHT_STYLE) else null)}
 LaunchedEffect(view,loaded){if(!loaded){kotlinx.coroutines.delay(15_000L);delayed=true}}
 LaunchedEffect(map,location,follow,recenter,headingUp,autoZoom,perspective) {
  val m=map ?: return@LaunchedEffect
  val l=location
  if(l==null){
   marker?.remove();marker=null;accuracy?.remove();accuracy=null
   rendered=null;direction=null;previousFix=null;lastFollow=false;lastRecenter=-1
   return@LaunchedEffect
  }
  if(!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return@LaunchedEffect
  val old=rendered
  val prev=previousFix
  val recentering=follow&&(!lastFollow||lastRecenter!=recenter||old==null)
  lastFollow=follow;lastRecenter=recenter;previousFix=Location(l)
  val target=Location(l)
  if(old!=null&&l.hasSpeed()&&MotionPolicy.stationaryJitter(l.speed,old.distanceTo(l),l.accuracy)){
   target.latitude=old.latitude;target.longitude=old.longitude
  }
  val start=old?:target
  val cameraStart=m.cameraPosition
  val oldDirection=direction
  val measured=if(l.hasSpeed()&&l.hasBearing()&&l.hasBearingAccuracy()&&MotionPolicy.reliableBearing(l.speed,l.bearingAccuracyDegrees)&&l.bearing.isFinite())l.bearing.toDouble() else null
  val desiredDirection=measured?:if(l.hasSpeed()&&l.speed<=0.8f)oldDirection else null
  val targetBearing=if(!headingUp)0.0 else desiredDirection?:cameraStart.bearing.toDouble()
  val finalZoom=if(recentering||(autoZoom&&follow))MotionPolicy.navigationZoom(if(l.hasSpeed())l.speed else null,autoZoom).toFloat() else cameraStart.zoom
  val duration=if(old==null||recentering)0L else MotionPolicy.duration(prev?.let{(l.elapsedRealtimeNanos-it.elapsedRealtimeNanos)/1_000_000L}?:1000L)
  fun frame(f:Double){
   val point=Location(target).apply{
    latitude=start.latitude+(target.latitude-start.latitude)*f
    longitude=MotionPolicy.interpolateAngle(start.longitude,target.longitude,f)
   }
   rendered=point
   val d=desiredDirection?.let{if(oldDirection==null)it else MotionPolicy.interpolateAngle(oldDirection,it,f)}
   direction=d
   val pos=LatLng(point.latitude,point.longitude)
   val arrow=d!=null
   fun icon()=BitmapDescriptorFactory.fromBitmap(if(arrow)directionBitmap() else googleDotBitmap())
   if(marker==null){
    marker=m.addMarker(MarkerOptions().position(pos).anchor(0.5f,0.5f).flat(true).icon(icon()).zIndex(2f))
    arrowShown=arrow
   }
   marker?.let{mk->
    if(arrowShown!=arrow){mk.setIcon(icon());arrowShown=arrow}
    mk.position=pos;mk.rotation=((d?:0.0)+360.0).toFloat()%360f
   }
   if(accuracy==null)accuracy=m.addCircle(CircleOptions().center(pos).radius(point.accuracy.toDouble()).fillColor(0x303B91EF).strokeWidth(0f).zIndex(1f))
   accuracy?.let{it.center=pos;it.radius=point.accuracy.toDouble()}
   if(follow){
    val angle=MotionPolicy.interpolateAngle(cameraStart.bearing.toDouble(),targetBearing,f)
    m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(pos).zoom((cameraStart.zoom+(finalZoom-cameraStart.zoom)*f).toFloat()).bearing(((angle+360.0)%360.0).toFloat()).tilt((cameraStart.tilt+((if(perspective)35f else 0f)-cameraStart.tilt)*f).toFloat()).build()))
   }
  }
  if(duration==0L)frame(1.0) else {
   val begun=withFrameNanos{it};var last=begun
   while(true){
    val now=withFrameNanos{it}
    if(!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))break
    val f=((now-begun)/1_000_000.0/duration).coerceIn(0.0,1.0)
    if(f>=1.0||now-last>=33_000_000L){frame(f);last=now}
    if(f>=1.0)break
   }
  }
 }
 Box(modifier){
  AndroidView(factory={view},modifier=Modifier.fillMaxSize())
  if(failed||(!loaded&&delayed))Text(stringResource(R.string.google_map_load_failed),modifier=Modifier.align(Alignment.TopCenter).padding(8.dp),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.labelMedium)
 }
}
private fun googleDotBitmap():Bitmap{
 val bitmap=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888)
 bitmap.density=android.util.DisplayMetrics.DENSITY_DEFAULT
 val canvas=Canvas(bitmap)
 val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=android.graphics.Color.WHITE}
 canvas.drawCircle(16f,16f,13f,paint)
 paint.color=android.graphics.Color.rgb(59,145,239);canvas.drawCircle(16f,16f,10f,paint)
 return bitmap
}
private const val NIGHT_STYLE="""[{"elementType":"geometry","stylers":[{"color":"#293646"}]},{"elementType":"labels.text.fill","stylers":[{"color":"#D7DFE8"}]},{"elementType":"labels.text.stroke","stylers":[{"color":"#293646"}]},{"featureType":"road","elementType":"geometry","stylers":[{"color":"#687A90"}]},{"featureType":"road.highway","elementType":"geometry","stylers":[{"color":"#B4A17C"}]},{"featureType":"water","elementType":"geometry","stylers":[{"color":"#172A3C"}]}]"""
