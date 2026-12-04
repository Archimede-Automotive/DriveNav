package com.archimede.drivehome

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.expressions.Expression
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import org.maplibre.android.style.layers.PropertyFactory
import kotlin.math.*

private fun initialCenter(p:MapPosition):LatLng {
 val n=(1 shl p.zoom).toDouble()
 return LatLng(Math.toDegrees(atan(sinh(PI*(1-2*(p.y+.5)/n)))),(p.x+.5)/n*360-180)
}

@Composable internal fun OfflineNavigationPanel(modifier:Modifier,archives:List<LocalMapArchive>,revision:Int,routingStore:OfflineRoutingStore,routingPreview:RoutingPreviewState,busy:Boolean,error:Boolean,dark:Boolean,gpsEnabled:Boolean,setGps:(Boolean)->Unit,onSolarFix:(Location)->Unit,online:Boolean,googleMap:Boolean,assisted:Boolean,google:Boolean,headingUp:Boolean,autoZoom:Boolean,perspective:Boolean,showSpeed:Boolean,showRpm:Boolean,expanded:Boolean,onExpand:()->Unit,pick:()->Unit) {
 val context=LocalContext.current
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 val currentSolarFix by rememberUpdatedState(onSolarFix)
 var location by remember { mutableStateOf<Location?>(null) }
 var status by remember { mutableIntStateOf(R.string.gps_off) }
 var follow by remember { mutableStateOf(gpsEnabled) }
 var cachedFix by remember { mutableStateOf(false) }
 var googleFix by remember { mutableStateOf(false) }
 var recenter by remember { mutableIntStateOf(0) }
 var overviewRequest by remember { mutableIntStateOf(0) }
 val showRouteOverview:()->Unit={follow=false;overviewRequest++}
 var outsideCoverage by remember(archives,online,googleMap) { mutableStateOf(false) }
 var rememberedCamera by remember(archives,online,googleMap) { mutableStateOf<CameraPosition?>(null) }
 val permissions=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
  val granted=result[Manifest.permission.ACCESS_FINE_LOCATION]==true
  setGps(granted);follow=granted
  status=if(granted)R.string.gps_wait else R.string.gps_precise_required
 }
 val startGps:()->Unit={
  if(ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED) {setGps(true);follow=true}
  else permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))
 }
 DisposableEffect(gpsEnabled,assisted,google,lifecycle) {
  val manager=context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
  var listening=false
  var foreground=false
  var googleSession:GooglePositionSession?=null
  fun age(value:Location):Long=(SystemClock.elapsedRealtimeNanos()-value.elapsedRealtimeNanos)/1_000_000L
  fun accept(value:Location,cached:Boolean=false,fromGoogle:Boolean=false) {
   if(!foreground || !gpsEnabled || !value.hasAccuracy() || !value.accuracy.isFinite() || value.accuracy<=0f)return
   if(!LocationPolicy.usable(age(value),value.accuracy,cached))return
   val previous=location
   if(previous!=null && value.elapsedRealtimeNanos<=previous.elapsedRealtimeNanos)return
   if(previous!=null && google && !MotionPolicy.acceptSource(googleFix,fromGoogle,age(previous),previous.accuracy,value.accuracy))return
   if(previous!=null && age(previous)<10_000L && value.accuracy>previous.accuracy*2 && age(value)>age(previous)-2000L)return
   location=Location(value);cachedFix=cached;googleFix=fromGoogle;status=R.string.gps_active
   currentSolarFix(value)
  }
  val listener=object:LocationListener {
   override fun onLocationChanged(value:Location) { accept(value) }
   @Suppress("DEPRECATION")
   override fun onStatusChanged(provider:String?,status:Int,extras:android.os.Bundle?) {}
   override fun onProviderEnabled(provider:String) {if(location==null)status=R.string.gps_wait}
   override fun onProviderDisabled(provider:String) {if(location==null)status=R.string.gps_unavailable}
  }
  fun stop() {foreground=false;googleSession?.stop();googleSession=null;if(listening)runCatching{manager.removeUpdates(listener)};listening=false;location=null;cachedFix=false;googleFix=false}
  fun start() {
   if(!gpsEnabled || foreground)return
   if(ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) {status=R.string.gps_precise_required;return}
   foreground=true
   status=R.string.gps_wait
   val providers=buildList {
    if((assisted || google) && Build.VERSION.SDK_INT>=31 && manager.allProviders.contains(LocationManager.FUSED_PROVIDER))add(LocationManager.FUSED_PROVIDER)
    add(LocationManager.GPS_PROVIDER)
   }
   for(provider in providers) {
    try {
     if(!manager.isProviderEnabled(provider))continue
     manager.getLastKnownLocation(provider)?.let{accept(it,true)}
     manager.requestLocationUpdates(provider,1000L,0f,listener,Looper.getMainLooper())
     listening=true
    } catch(_:SecurityException){status=R.string.gps_precise_required} catch(_:IllegalArgumentException){ }
   }
   if(google) {
    val session=GooglePositionSession(context) { value,cached -> accept(value,cached,true) }
    if(session.start())googleSession=session
   }
   if(!listening && googleSession==null){foreground=false;if(location==null)status=R.string.gps_unavailable}
  }
  val observer=LifecycleEventObserver { _,event -> when(event) {Lifecycle.Event.ON_RESUME->start();Lifecycle.Event.ON_PAUSE,Lifecycle.Event.ON_STOP->stop();else->Unit} }
  lifecycle.addObserver(observer)
  if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))start()
  if(!gpsEnabled){location=null;status=R.string.gps_off}
  onDispose { lifecycle.removeObserver(observer);stop() }
 }
 LaunchedEffect(location,gpsEnabled) {
  val fix=location
  if(gpsEnabled && fix!=null) {
   kotlinx.coroutines.delay((30_000L-(SystemClock.elapsedRealtimeNanos()-fix.elapsedRealtimeNanos)/1_000_000L).coerceIn(0L,30_000L))
   if(location===fix){location=null;cachedFix=false;googleFix=false;status=R.string.gps_wait}
  }
 }

 Card(modifier,shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
  Column(Modifier.fillMaxSize().padding(6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
   if(!expanded && !routingPreview.searchOpen && (showSpeed || showRpm)) VehicleInstrumentStrip(location,gpsEnabled,showSpeed,showRpm,dark,Modifier.fillMaxWidth())
   val mapContent:@Composable (Modifier)->Unit={mapModifier->
   Box(mapModifier) {
    if(googleMap) {
     GoogleHomeMap(Modifier.fillMaxSize(),dark,location,follow,recenter,headingUp,autoZoom,perspective){follow=false}
    } else {
     key(revision,dark,archives,online) {
      LocalMap(Modifier.fillMaxSize(),archives,dark,online,location,follow,recenter,headingUp,autoZoom,perspective,rememberedCamera,if(online)null else routingPreview.route,expanded,overviewRequest,{rememberedCamera=it},{outsideCoverage=it},{follow=false})
     }
     if(archives.isEmpty() && !online) Column(Modifier.align(Alignment.Center).padding(6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
      if(busy) CircularProgressIndicator(Modifier.size(26.dp))
      else FilledTonalButton(onClick=pick){Text(stringResource(R.string.import_map))}
      if(error) Text(stringResource(R.string.map_invalid),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.labelSmall)
     }
    }
    if(expanded && showSpeed) CompactGpsSpeed(location,gpsEnabled,Modifier.align(Alignment.TopStart).padding(10.dp))
   }
   }
   if(!online&&!googleMap)Box(Modifier.weight(1f).fillMaxWidth()){
    RoutingPreviewControls(routingStore,routingPreview,location,rememberedCamera?.target?.let{RoutePoint(it.latitude,it.longitude)},gpsEnabled,showRouteOverview,{if(!expanded)onExpand()},mapContent)
   }else mapContent(Modifier.weight(1f).fillMaxWidth())
   if(!routingPreview.searchOpen||online||googleMap){
   Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(2.dp)) {
    Column(Modifier.weight(1f)) {
     val fix=location
     val description=if(fix!=null)stringResource(if(cachedFix) R.string.gps_cached_accuracy else R.string.gps_accuracy,fix.accuracy.roundToInt()) else stringResource(status)
     Text(description,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
     Text(stringResource(if(online || googleMap)R.string.map_online_mode else R.string.map_offline_mode)+" · "+stringResource(R.string.map_preview_short),style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
    val center:()->Unit={
     if(gpsEnabled && ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED){follow=true;recenter++}
     else startGps()
    }
    if(!gpsEnabled || !follow) FilledTonalButton(onClick=center,contentPadding=PaddingValues(horizontal=10.dp)) {
     Text(stringResource(if(gpsEnabled)R.string.recenter else R.string.gps_enable),maxLines=1)
    } else FilledTonalIconButton(onClick=center) {
     Icon(painterResource(R.drawable.ic_locate),contentDescription=stringResource(R.string.gps_center))
    }
    IconButton(onClick=onExpand){Icon(painterResource(if(expanded)R.drawable.ic_collapse_map else R.drawable.ic_expand_map),contentDescription=stringResource(if(expanded)R.string.collapse_map else R.string.expand_map))}
   }
   if(!online && !googleMap && outsideCoverage)Text(stringResource(R.string.map_outside_coverage),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
   if(!googleMap) Text(if(online)"© OpenStreetMap · OpenFreeMap · OpenMapTiles" else if(archives.isEmpty())stringResource(R.string.map_empty) else archives.map{it.info.attribution.ifBlank{if(it.info.format=="pbf")"© OpenStreetMap contributors" else stringResource(R.string.map_source)}}.distinct().joinToString(" · "),maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall)
   }
  }
 }
}

@Composable private fun LocalMap(modifier:Modifier,archives:List<LocalMapArchive>,dark:Boolean,online:Boolean,location:Location?,follow:Boolean,recenter:Int,headingUp:Boolean,autoZoom:Boolean,perspective:Boolean,initialCamera:CameraPosition?,route:RoutePreview?,expanded:Boolean,overviewRequest:Int,onCamera:(CameraPosition)->Unit,onCoverage:(Boolean)->Unit,onGesture:()->Unit) {
 val context=LocalContext.current
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 val currentGesture by rememberUpdatedState(onGesture)
 val currentCoverage by rememberUpdatedState(onCoverage)
 val currentCamera by rememberUpdatedState(onCamera)
 val followingNow by rememberUpdatedState(follow)
 val vectors=archives.filter{it.info.format=="pbf"}
 val detailMaps=if(vectors.isNotEmpty())vectors else archives
 val overview=detailMaps.firstOrNull()?.info
 var map by remember { mutableStateOf<MapLibreMap?>(null) }
 var style by remember { mutableStateOf<Style?>(null) }
 var failed by remember { mutableStateOf(false) }
 var rendered by remember { mutableStateOf<Location?>(null) }
 var lastTarget by remember { mutableStateOf<Location?>(null) }
 var lastFollow by remember { mutableStateOf(false) }
 var lastHeadingMode by remember { mutableStateOf(false) }
 var lastRecenter by remember { mutableIntStateOf(-1) }
 var renderedBearing by remember { mutableStateOf<Double?>(null) }
 val view=remember {
  MapLibre.getInstance(context)
  MapLibre.setConnected(false)
  MapView(context,MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply {onCreate(null)}
 }
 DisposableEffect(view,lifecycle) {
  var started=false;var resumed=false;var disposed=false
  fun start(){if(!started){view.onStart();started=true}}
  fun resume(){start();if(!resumed){MapLibre.setConnected(online);view.onResume();resumed=true}}
  fun pause(){MapLibre.setConnected(false);if(resumed){view.onPause();resumed=false}}
  fun stop(){pause();if(started){view.onStop();started=false}}
  val observer=LifecycleEventObserver { _,event -> when(event) {
   Lifecycle.Event.ON_START->start();Lifecycle.Event.ON_RESUME->resume();Lifecycle.Event.ON_PAUSE->pause();Lifecycle.Event.ON_STOP->stop();else->Unit
  }}
  lifecycle.addObserver(observer)
  if(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))start()
  if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))resume()
  view.addOnDidFailLoadingMapListener { failed=true }
  view.getMapAsync { m ->
   if(!disposed) {
    map=m
    m.addOnCameraMoveStartedListener { reason ->
     if(reason==MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE){currentGesture()}
    }
    val center=if(online)LatLng(42.5,12.5) else overview?.let{initialCenter(it.initial)} ?: LatLng(0.0,0.0)
    if(initialCamera!=null)m.moveCamera(CameraUpdateFactory.newCameraPosition(initialCamera))
    else m.moveCamera(CameraUpdateFactory.newLatLngZoom(center,if(online)5.0 else overview?.initial?.zoom?.toDouble() ?: 1.0))
    m.addOnCameraIdleListener {
     currentCamera(m.cameraPosition)
     val target=m.cameraPosition.target
     currentCoverage(!online && target!=null && OfflineCoverage.outsideKnownBounds(detailMaps.map{it.info.bounds},target.latitude,target.longitude))
    }
    val builder=if(online)Style.Builder().fromUri(if(dark)"https://tiles.openfreemap.org/styles/fiord" else "https://tiles.openfreemap.org/styles/liberty") else Style.Builder().fromJson(offlineStyle(archives,dark))
    m.setStyle(builder) { s->
     if(!disposed) {
      if(online) {
       s.addSource(GeoJsonSource("gps-accuracy","{\"type\":\"FeatureCollection\",\"features\":[]}"))
       s.addLayer(FillLayer("drivehome-accuracy","gps-accuracy").withProperties(PropertyFactory.fillColor(android.graphics.Color.rgb(59,145,239)),PropertyFactory.fillOpacity(0.18f)))
       s.addSource(GeoJsonSource("gps","{\"type\":\"FeatureCollection\",\"features\":[]}"))
       s.addLayer(CircleLayer("drivehome-position","gps").withProperties(PropertyFactory.circleRadius(8f),PropertyFactory.circleColor(android.graphics.Color.rgb(59,145,239)),PropertyFactory.circleStrokeColor(android.graphics.Color.WHITE),PropertyFactory.circleStrokeWidth(2f)))
      }
      if(!online){
       s.addSource(GeoJsonSource("drivehome-route","{\"type\":\"FeatureCollection\",\"features\":[]}"))
       s.addLayerBelow(LineLayer("drivehome-route-outline","drivehome-route").withProperties(PropertyFactory.lineColor("#0B203B"),PropertyFactory.lineWidth(9f),PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),PropertyFactory.lineCap(Property.LINE_CAP_ROUND)),"gps-accuracy")
       s.addLayerAbove(LineLayer("drivehome-route-line","drivehome-route").withProperties(PropertyFactory.lineColor("#2785F5"),PropertyFactory.lineWidth(6f),PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),PropertyFactory.lineCap(Property.LINE_CAP_ROUND)),"drivehome-route-outline")
       s.addSource(GeoJsonSource("drivehome-route-start","{\"type\":\"FeatureCollection\",\"features\":[]}"))
       s.addLayer(CircleLayer("drivehome-route-start-marker","drivehome-route-start").withProperties(PropertyFactory.circleRadius(6f),PropertyFactory.circleColor("#2785F5"),PropertyFactory.circleStrokeColor("#FFFFFF"),PropertyFactory.circleStrokeWidth(2f)))
       s.addSource(GeoJsonSource("drivehome-route-end","{\"type\":\"FeatureCollection\",\"features\":[]}"))
       s.addImage("drivehome-destination-pin",destinationBitmap())
       s.addLayer(SymbolLayer("drivehome-route-end-marker","drivehome-route-end").withProperties(PropertyFactory.iconImage("drivehome-destination-pin"),PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),PropertyFactory.iconAllowOverlap(true),PropertyFactory.iconIgnorePlacement(true)))
      }
      // Same marker layers for local and online styles. No remote marker assets.
      s.addImage("drivehome-arrow-icon",directionBitmap())
      s.addSource(GeoJsonSource("gps-direction","{\"type\":\"FeatureCollection\",\"features\":[]}"))
      s.addLayer(SymbolLayer("drivehome-arrow","gps-direction").withProperties(
       PropertyFactory.iconImage("drivehome-arrow-icon"),
       PropertyFactory.iconSize(0.75f),
       PropertyFactory.iconAllowOverlap(true),
       PropertyFactory.iconIgnorePlacement(true),
       PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
       PropertyFactory.iconRotate(Expression.get("bearing"))
      ))
      if(online && dark) improveNightRoads(s)
      failed=false;style=s
     }
    }
   }
  }
  onDispose {disposed=true;lifecycle.removeObserver(observer);stop();view.onDestroy()}
 }
 LaunchedEffect(style,route){
  val s=style?:return@LaunchedEffect
  val source=s.getSourceAs<GeoJsonSource>("drivehome-route")?:return@LaunchedEffect
  val geometry=route?.let{r->JSONObject().put("type","LineString").put("coordinates",JSONArray().apply{r.points.forEach{put(JSONArray().put(it.lon).put(it.lat))}})}
  s.getSourceAs<GeoJsonSource>("drivehome-route-start")?.setGeoJson(routePointGeoJson(route?.points?.firstOrNull()))
  s.getSourceAs<GeoJsonSource>("drivehome-route-end")?.setGeoJson(routePointGeoJson(route?.points?.lastOrNull()))
  source.setGeoJson(if(geometry==null)"{\"type\":\"FeatureCollection\",\"features\":[]}" else JSONObject().put("type","Feature").put("properties",JSONObject()).put("geometry",geometry).toString())
 }
 LaunchedEffect(style,map,route,expanded,overviewRequest) {
  val m=map?:return@LaunchedEffect
  val points=route?.points?:return@LaunchedEffect
  if(style==null||online||!expanded||followingNow)return@LaunchedEffect
  val bounds=RoutePresentation.bounds(points)?:return@LaunchedEffect
  // The result panel changes map height: wait for Compose/AndroidView layout.
  kotlinx.coroutines.delay(120)
  repeat(20){
   if(view.width<=0||view.height<=0)kotlinx.coroutines.delay(50)
  }
  if(followingNow||view.width<=0||view.height<=0||!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return@LaunchedEffect
  val density=context.resources.displayMetrics.density
  val horizontal=(28*density).roundToInt().coerceAtMost(view.width/5)
  val top=(110*density).roundToInt().coerceAtMost(view.height/3)
  val bottom=(30*density).roundToInt().coerceAtMost(view.height/5)
  val box=LatLngBounds.Builder().include(LatLng(bounds.south,bounds.west)).include(LatLng(bounds.north,bounds.east)).build()
  m.moveCamera(CameraUpdateFactory.newLatLngBounds(box,0.0,0.0,horizontal,top,horizontal,bottom))
 }
 LaunchedEffect(style,map,location,follow,recenter,headingUp,autoZoom,perspective) {
  val s=style ?: return@LaunchedEffect
  val m=map ?: return@LaunchedEffect
  val l=location
  fun render(point:Location?,direction:Double?) {
   val empty="{\"type\":\"FeatureCollection\",\"features\":[]}"
   val json=if(point==null) empty else JSONObject().put("type","Feature").put("geometry",JSONObject().put("type","Point").put("coordinates",JSONArray().put(point.longitude).put(point.latitude))).put("properties",JSONObject().apply{if(direction!=null)put("bearing",(direction+360.0)%360.0)}).toString()
   s.getSourceAs<GeoJsonSource>("gps")?.setGeoJson(if(direction==null)json else empty)
   s.getSourceAs<GeoJsonSource>("gps-direction")?.setGeoJson(if(direction!=null)json else empty)
   s.getSourceAs<GeoJsonSource>("gps-accuracy")?.setGeoJson(accuracyGeoJson(point))
  }
  if(l==null){
   rendered=null;lastTarget=null;lastRecenter=-1;lastFollow=false
   renderedBearing=null;render(null,null)
   return@LaunchedEffect
  }
  if(!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return@LaunchedEffect
  val old=rendered
  val previousTarget=lastTarget
  val recentering=follow && (!lastFollow || lastRecenter!=recenter || old==null)
  val modeChanged=headingUp!=lastHeadingMode
  lastFollow=follow;lastHeadingMode=headingUp;lastRecenter=recenter;lastTarget=Location(l)
  val target=Location(l)
  // Suppress only small stationary jitter. Accuracy and timestamps still come from the real fix.
  if(old!=null && l.hasSpeed() && MotionPolicy.stationaryJitter(l.speed,old.distanceTo(l),l.accuracy)) {
   target.latitude=old.latitude;target.longitude=old.longitude
  }
  val start=old ?: target
  val cameraStart=m.cameraPosition
  val desiredZoom=MotionPolicy.navigationZoom(if(l.hasSpeed())l.speed else null,autoZoom)
  val zoomLimit=if(online || vectors.isNotEmpty())19.0 else (archives.maxOfOrNull{it.info.maxZoom}?.toDouble() ?: 16.0)
  val finalZoom=if(recentering || (autoZoom && follow))desiredZoom.coerceAtMost(zoomLimit) else cameraStart.zoom
  val targetTilt=if(perspective && (online || vectors.isNotEmpty()))35.0 else 0.0
  val oldDirection=renderedBearing
  val measuredDirection=if(l.hasSpeed() && l.hasBearing() && l.hasBearingAccuracy() && MotionPolicy.reliableBearing(l.speed,l.bearingAccuracyDegrees) && l.bearing.isFinite())l.bearing.toDouble() else null
  val targetDirection=measuredDirection ?: if(l.hasSpeed() && l.speed<=0.8f)oldDirection else null
  val bearing=if(!headingUp)0.0 else targetDirection ?: if(modeChanged)0.0 else cameraStart.bearing
  val duration=if(old==null || recentering || modeChanged)0L else MotionPolicy.duration(previousTarget?.let{(l.elapsedRealtimeNanos-it.elapsedRealtimeNanos)/1_000_000L} ?: 1000L)
  fun frame(f:Double) {
   val point=Location(target).apply {
    latitude=start.latitude+(target.latitude-start.latitude)*f
    longitude=MotionPolicy.interpolateAngle(start.longitude,target.longitude,f)
   }
   rendered=point
   val direction=targetDirection?.let{ if(oldDirection==null)it else MotionPolicy.interpolateAngle(oldDirection,it,f) }
   renderedBearing=direction
   render(point,direction)
   if(follow) {
    val angle=MotionPolicy.interpolateAngle(cameraStart.bearing,bearing,f)
    m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(LatLng(point.latitude,point.longitude)).zoom(cameraStart.zoom+(finalZoom-cameraStart.zoom)*f).bearing((angle+360.0)%360.0).tilt(cameraStart.tilt+(targetTilt-cameraStart.tilt)*f).build()))
   }
  }
  if(duration==0L)frame(1.0)
  else {
   val begun=withFrameNanos{it}
   var lastFrame=begun
   while(true) {
    val now=withFrameNanos{it}
    if(!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))break
    val fraction=((now-begun)/1_000_000.0/duration).coerceIn(0.0,1.0)
    if(fraction>=1.0 || now-lastFrame>=33_000_000L){
     frame(fraction);lastFrame=now
    }
    if(fraction>=1.0)break
   }
  }
 }
 Box(modifier) {
  AndroidView(factory={view},modifier=Modifier.fillMaxSize())
  if(failed) Text(stringResource(R.string.map_render_failed),modifier=Modifier.align(Alignment.Center),color=MaterialTheme.colorScheme.error)
 }
}

private fun routePointGeoJson(point:RoutePoint?):String {
 if(point==null||!point.valid())return "{\"type\":\"FeatureCollection\",\"features\":[]}"
 return JSONObject().put("type","Feature").put("properties",JSONObject()).put("geometry",JSONObject().put("type","Point").put("coordinates",JSONArray().put(point.lon).put(point.lat))).toString()
}

private fun destinationBitmap():Bitmap {
 val bitmap=Bitmap.createBitmap(40,52,Bitmap.Config.ARGB_8888)
 bitmap.density=android.util.DisplayMetrics.DENSITY_DEFAULT
 val canvas=Canvas(bitmap)
 val path=Path().apply {moveTo(20f,50f);cubicTo(16f,39f,3f,29f,3f,19f);cubicTo(3f,-3f,37f,-3f,37f,19f);cubicTo(37f,29f,24f,39f,20f,50f);close()}
 val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {color=android.graphics.Color.rgb(211,46,62);style=Paint.Style.FILL}
 canvas.drawPath(path,paint)
 paint.color=android.graphics.Color.WHITE;paint.style=Paint.Style.STROKE;paint.strokeWidth=2f
 canvas.drawPath(path,paint)
 paint.style=Paint.Style.FILL
 canvas.drawCircle(20f,18f,6f,paint)
 return bitmap
}

private fun accuracyGeoJson(location:Location?):String {
 if(location==null || !location.hasAccuracy())return "{\"type\":\"FeatureCollection\",\"features\":[]}"
 val radius=location.accuracy.toDouble()/6371000.0
 val latitude=Math.toRadians(location.latitude)
 val longitude=Math.toRadians(location.longitude)
 val ring=JSONArray()
 for(i in 0..48) {
  val theta=2*PI*(i%48)/48
  val lat=asin((sin(latitude)*cos(radius)+cos(latitude)*sin(radius)*cos(theta)).coerceIn(-1.0,1.0))
  val lon=longitude+atan2(sin(theta)*sin(radius)*cos(latitude),cos(radius)-sin(latitude)*sin(lat))
  ring.put(JSONArray().put(Math.toDegrees(lon)).put(Math.toDegrees(lat)))
 }
 return JSONObject().put("type","Feature").put("properties",JSONObject()).put("geometry",JSONObject().put("type","Polygon").put("coordinates",JSONArray().put(ring))).toString()
}

internal fun directionBitmap():Bitmap {
 val bitmap=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888)
 bitmap.density=android.util.DisplayMetrics.DENSITY_DEFAULT
 val canvas=Canvas(bitmap)
 val path=Path().apply {moveTo(24f,4f);lineTo(42f,42f);lineTo(24f,33f);lineTo(6f,42f);close()}
 val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {color=android.graphics.Color.rgb(36,121,219);style=Paint.Style.FILL}
 canvas.drawPath(path,paint)
 paint.color=android.graphics.Color.WHITE;paint.style=Paint.Style.STROKE;paint.strokeWidth=3f;paint.strokeJoin=Paint.Join.ROUND
 canvas.drawPath(path,paint)
 return bitmap
}

private fun improveNightRoads(style:Style) {
 // Keep the upstream geometry, widths and filters. Only adjust selected road fills.
 style.layers.filterIsInstance<LineLayer>().forEach { layer ->
  val id=layer.id.lowercase(java.util.Locale.ROOT)
  if(layer.sourceLayer=="transportation" && listOf("road","highway","bridge","tunnel").any{id.contains(it)} &&
   listOf("case","casing","rail","ferry","path","track","pedestrian","dash","outline").none{id.contains(it)}) {
   val color=if(listOf("motorway","trunk","primary").any{id.contains(it)})"#9DA6B3" else "#718095"
   layer.setProperties(PropertyFactory.lineColor(color))
  }
 }
}
