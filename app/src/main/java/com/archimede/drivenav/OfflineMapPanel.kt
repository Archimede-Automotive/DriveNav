package com.archimede.drivenav

import android.net.Uri
import android.location.Location
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.expressions.Expression
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.VectorSource
import org.maplibre.geojson.Point
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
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

@Composable internal fun OfflineMapPanel(store:LibraryStore,tree:Uri,dark:Boolean,target:CityResult?,modifier:Modifier=Modifier,initialCamera:CameraPosition?=null,onCamera:(CameraPosition)->Unit={},gps:GpsReading=GpsReading(null,null,"GPS disattivato"),following:Boolean=false,recenter:Int=0,onLocate:()->Unit={},onGesture:()->Unit={},onGestureEnd:()->Unit={},onMapTap:()->Unit={},routes:List<RoutePreview> = emptyList(),chosenRoute:Int=0,routeFollowing:Boolean=false,headingUp:Boolean=true,autoZoom:Boolean=true,perspective:Boolean=false,onHeading:()->Unit={},onPerspective:()->Unit={},progress:RouteProgress?=null,showZoomButtons:Boolean=false,maneuver:ManeuverAhead?=null,overview:Boolean=false,progressState:ProgressState=ProgressState.WAITING,roadLimit:RoadLimit?=null,onHighwayExit:(HighwayExit?)->Unit={},miniMode:Boolean=false,speedAdvisory:SpeedAdvisory=SpeedAdvisory.NONE,cameraPoints:List<CameraCandidate> = emptyList(),onViewport:(MapViewport?)->Unit={},onStreetName:(Pair<Int,String>?)->Unit={}) {
 val context=LocalContext.current
 var attempt by remember(tree){mutableIntStateOf(0)}
 var handle by remember(tree,attempt){mutableStateOf<MapHandle?>(null)}
 var error by remember(tree,attempt){mutableStateOf<MapAccessError?>(null)}
 var nativeFailed by remember(tree,attempt){mutableStateOf(false)}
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
 else key(h){MapSurface(h,dark,target,Modifier.weight(1f).fillMaxWidth(),initialCamera,onCamera,gps,following,recenter,onLocate,onGesture,onGestureEnd,onMapTap,routes,chosenRoute,routeFollowing,headingUp,autoZoom,perspective,onHeading,onPerspective,progress,showZoomButtons,maneuver,overview,progressState,roadLimit,onHighwayExit,miniMode,speedAdvisory,cameraPoints,onViewport,onStreetName){nativeFailed=true}}
 if(failure?.offerCopy==true || (nativeFailed && h?.fd!=null)){
  Text("Mappa non disponibile. Controlla l’integrità dei dati o scarica le mappe da Mappe e dati offline.",style=MaterialTheme.typography.bodySmall)
 }
 }
}
@Composable private fun MapSurface(handle:MapHandle,dark:Boolean,target:CityResult?,modifier:Modifier,initialCamera:CameraPosition?,onCamera:(CameraPosition)->Unit,gps:GpsReading,following:Boolean,recenter:Int,onLocate:()->Unit,onGesture:()->Unit,onGestureEnd:()->Unit,onMapTap:()->Unit,routes:List<RoutePreview>,chosenRoute:Int,routeFollowing:Boolean,headingUp:Boolean,autoZoom:Boolean,perspective:Boolean,onHeading:()->Unit,onPerspective:()->Unit,progress:RouteProgress?,showZoomButtons:Boolean,maneuver:ManeuverAhead?,overview:Boolean,progressState:ProgressState,roadLimit:RoadLimit?,onHighwayExit:(HighwayExit?)->Unit,miniMode:Boolean,speedAdvisory:SpeedAdvisory,cameraPoints:List<CameraCandidate>,onViewport:(MapViewport?)->Unit,onStreetName:(Pair<Int,String>?)->Unit,onFailure:()->Unit){
 val context=LocalContext.current
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 val miniActive by rememberUpdatedState(miniMode)
 var syncMapLifecycle by remember{mutableStateOf<(() -> Unit)?>(null)}
 fun mapVisible()=lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)||(miniActive&&lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
 val cameraCallback by rememberUpdatedState(onCamera)
  val viewportCallback by rememberUpdatedState(onViewport)
 val gestureCallback by rememberUpdatedState(onGesture)
 val gestureEndCallback by rememberUpdatedState(onGestureEnd)
 val tapCallback by rememberUpdatedState(onMapTap)
 var style by remember{mutableStateOf<Style?>(null)}
 var bearing by remember{mutableFloatStateOf(initialCamera?.bearing?.toFloat()?:0f)}
 var lastRecenter by remember{mutableIntStateOf(-1)}
 var lastFollow by remember{mutableStateOf(false)}
 var lastHeadingMode by remember{mutableStateOf(headingUp)}
 var lastPerspective by remember{mutableStateOf(perspective)}
 var viewportHeight by remember{mutableIntStateOf(0)}
 var viewportWidth by remember{mutableIntStateOf(0)}
 var overviewWasVisible by remember{mutableStateOf(false)}
 var returnZoom by remember{mutableStateOf<Double?>(null)}
 var rendered by remember{mutableStateOf<GpsFix?>(null)}
 var lastFix by remember{mutableStateOf<GpsFix?>(null)}
 val visualRoute=routes.getOrNull(chosenRoute).takeIf{routeFollowing}
 val geometry=remember(visualRoute){visualRoute?.let{RouteGeometry(it.points)}}
 var visualAlong by remember(visualRoute){mutableStateOf(progress?.along)}
 var wasMatched by remember(visualRoute){mutableStateOf(false)}
 var suffixSegment by remember(style,visualRoute){mutableIntStateOf(-2)}
 fun drawRemaining(s:Style,along:Double?){
  val route=visualRoute?:return
  val sample=along?.let{geometry?.sample(it)}
  val segment=sample?.segment?:-1
  if(suffixSegment!=segment){
   val suffix=if(sample==null)route.points else route.points.subList(segment+1,route.points.size)
   s.getSourceAs<GeoJsonSource>("route-selected")?.setGeoJson(routeLineGeoJson(suffix,0))
   suffixSegment=segment
  }
  val lead=if(sample!=null&&sample.along<(geometry?.length?:0.0))listOf(sample.point,route.points[segment+1])else emptyList()
  s.getSourceAs<GeoJsonSource>("route-lead")?.setGeoJson(routeLineGeoJson(lead,0))
 }
 var renderedBearing by remember{mutableStateOf<Double?>(null)}
 var manualZoom by remember{mutableStateOf(false)}
 var animating by remember{mutableStateOf(false)}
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
  fun sync(){
   if(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)){start();if(mapVisible())resume()else pause()}else stop()
  }
  val observer=LifecycleEventObserver{_,_->sync()}
  lifecycle.addObserver(observer);sync();syncMapLifecycle={sync()}
  view.addOnDidFailLoadingMapListener{if(!disposed){failed=true;onFailure()}}
  view.getMapAsync{m->if(!disposed){
   map=m
   m.uiSettings.isZoomGesturesEnabled=true
   m.uiSettings.isDoubleTapGesturesEnabled=true
   if(initialCamera!=null)m.moveCamera(CameraUpdateFactory.newCameraPosition(initialCamera))
   else if(target!=null)m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(target.lat,target.lon),12.0))
   else m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(handle.header.centerLat,handle.header.centerLon),handle.header.centerZoom.toDouble()))
   m.addOnMapClickListener{tapCallback();false}
   var userGesture=false
   m.addOnCameraIdleListener{if(userGesture){userGesture=false;gestureEndCallback()};if(!animating){bearing=m.cameraPosition.bearing.toFloat();cameraCallback(m.cameraPosition)}}
   m.addOnCameraMoveStartedListener{reason->if(reason==MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE){userGesture=true;gestureCallback()}}
  }}
  onDispose{disposed=true;syncMapLifecycle=null;lifecycle.removeObserver(observer);stop();view.onDestroy()}
 }
 LaunchedEffect(miniMode){syncMapLifecycle?.invoke()}
 DisposableEffect(map,dark){
  val m=map
  var obsolete=false
  if(m!=null){ready=false;style=null
   m.setStyle(Style.Builder().fromJson(offlineStyle(listOf(handle.archive),dark))){s->if(!obsolete){
    s.addImage("drivenav-arrow-icon",directionBitmap())
    s.addSource(GeoJsonSource("gps-direction","{\"type\":\"FeatureCollection\",\"features\":[]}"))
    s.addLayer(SymbolLayer("drivenav-arrow","gps-direction").withProperties(
     PropertyFactory.iconImage("drivenav-arrow-icon"),PropertyFactory.iconSize(0.75f),
     PropertyFactory.iconAllowOverlap(true),PropertyFactory.iconIgnorePlacement(true),
     PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
     PropertyFactory.iconRotate(Expression.get("bearing"))))
    s.addImage("drivenav-traffic-signal",trafficSignalBitmap())
    s.addImage("drivenav-destination-pin",destinationBitmap())
    s.addSource(GeoJsonSource("route-destination","{\"type\":\"FeatureCollection\",\"features\":[]}"))
    s.addLayer(SymbolLayer("route-destination-marker","route-destination").withProperties(
     PropertyFactory.iconImage("drivenav-destination-pin"),PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
     PropertyFactory.iconAllowOverlap(true),PropertyFactory.iconIgnorePlacement(true)))
    style=s;ready=true
   }}
  }
  onDispose{obsolete=true}
 }
 // Name of the road after the next turn, read from the already loaded offline tiles.
 val streetCallback by rememberUpdatedState(onStreetName)
 LaunchedEffect(style,geometry,maneuver?.hint?.index){
  streetCallback(null)
  val g=geometry?:return@LaunchedEffect
  val hint=maneuver?.hint?:return@LaunchedEffect
  if(hint.kind==ManeuverKind.STRAIGHT)return@LaunchedEffect
  val sample=g.cumulative.getOrNull(hint.endIndex)?.let{g.sample((it+25.0).coerceAtMost(g.length))}?:return@LaunchedEffect
  val points=visualRoute?.points?:return@LaunchedEffect
  val next=points.getOrNull(sample.segment+1)?:return@LaunchedEffect
  val bearing=RouteGeometry.bearing(points[sample.segment],next)
  repeat(30){
   val source=style?.getSource("local-"+handle.archive.id) as? org.maplibre.android.style.sources.VectorSource?:return@LaunchedEffect
   val lines=source.querySourceFeatures(arrayOf("street_labels"),null).flatMap{feature->
    val name=listOf("name:it","name","ref").firstNotNullOfOrNull{key->if(feature.hasNonNullValueForProperty(key))feature.getStringProperty(key).takeIf{it.isNotBlank()} else null}
    val shape=feature.geometry()
    val parts=when(shape){
     is org.maplibre.geojson.LineString->listOf(shape.coordinates())
     is org.maplibre.geojson.MultiLineString->shape.coordinates()
     else->emptyList()
    }
    if(name==null)emptyList() else parts.map{part->NamedLine(name,part.map{RoutePoint(it.latitude(),it.longitude())})}
   }
   StreetNamePolicy.pick(sample.point,bearing,lines)?.let{streetCallback(hint.index to it);return@LaunchedEffect}
   delay(2000)
  }
 }
 // Road points (signals, cameras) are queried for the visible area. Polling also covers
 // follow-mode animations, where camera idle events are not a reliable trigger.
 LaunchedEffect(map,ready,miniMode){
  val m=map?:return@LaunchedEffect
  while(ready&&!miniMode){
   viewportCallback(if(m.cameraPosition.zoom<13.0)null else m.projection.visibleRegion.latLngBounds.let{b->
    MapViewport(b.getLatSouth(),b.getLonWest(),b.getLatNorth(),b.getLonEast()).takeIf{it.valid()}})
   delay(500)
  }
 }
 LaunchedEffect(style,cameraPoints,miniMode){
  val features=JSONArray()
  if(!miniMode)cameraPoints.forEach{p->
   features.put(JSONObject().put("type","Feature")
    .put("properties",JSONObject().put("label",p.kind.label).put("signal",p.kind==CameraCandidateKind.SIGNAL))
    .put("geometry",JSONObject().put("type","Point").put("coordinates",JSONArray().put(p.lon).put(p.lat))))
  }
  style?.getSourceAs<GeoJsonSource>("camera-candidates")?.setGeoJson(JSONObject().put("type","FeatureCollection").put("features",features).toString())
 }
 LaunchedEffect(style,routes,chosenRoute,routeFollowing){
  fun geo(list:List<Pair<Int,RoutePreview>>):String=JSONObject().put("type","FeatureCollection").put("features",JSONArray().apply{
   list.forEach{(index,route)->put(JSONObject().put("type","Feature").put("properties",JSONObject().put("routeColor",routeColor(index))).put("geometry",JSONObject().put("type","LineString").put("coordinates",JSONArray().apply{route.points.forEach{p->put(JSONArray().put(p.lon).put(p.lat))}})))}
  }).toString()
  val chosen=routes.getOrNull(chosenRoute)
  style?.getSourceAs<GeoJsonSource>("route-alternatives")?.setGeoJson(geo(if(routeFollowing)emptyList() else routes.mapIndexed{i,r->i to r}.filter{it.first!=chosenRoute}))
  if(!routeFollowing){
   style?.getSourceAs<GeoJsonSource>("route-selected")?.setGeoJson(routeLineGeoJson(chosen?.points.orEmpty(),chosenRoute))
   style?.getSourceAs<GeoJsonSource>("route-lead")?.setGeoJson(routeLineGeoJson(emptyList(),0))
  }else style?.let{drawRemaining(it,visualAlong)}
  val end=chosen?.points?.lastOrNull()
  style?.getSourceAs<GeoJsonSource>("route-destination")?.setGeoJson(if(end!=null)pointGeoJson(end.lat,end.lon) else "{\"type\":\"FeatureCollection\",\"features\":[]}")
 }
 LaunchedEffect(map,ready,routes,routeFollowing,viewportHeight){
  val chosen=routes.getOrNull(chosenRoute)
  if(ready&&!routeFollowing&&chosen!=null && chosen.points.size>=2 && viewportHeight>0){
   val p=routes.flatMap{it.points}
   map?.let{m->m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(m.cameraPosition).padding(0.0,0.0,0.0,0.0).build()))}
   if(p.maxOf{it.lat}-p.minOf{it.lat}>0.00001 && p.maxOf{it.lon}-p.minOf{it.lon}>0.00001 && p.maxOf{it.lon}-p.minOf{it.lon}<180){
    val bounds=LatLngBounds.Builder().includes(p.map{LatLng(it.lat,it.lon)}).build()
    runCatching{map?.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds,(viewportHeight/8).coerceIn(16,70)))}
   }else map?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(p.first().lat,p.first().lon),13.0))
  }
 }
 // Overview uses a stable snapshot of the remaining route, not every GNSS update.
 LaunchedEffect(map,ready,overview,routes,chosenRoute,viewportHeight,viewportWidth){
  if(!routeFollowing){returnZoom=null;overviewWasVisible=false;return@LaunchedEffect}
  if(!overview){overviewWasVisible=false;return@LaunchedEffect}
  val m=map?:return@LaunchedEffect
  if(!ready||viewportHeight<=0||viewportWidth<=0)return@LaunchedEffect
  val route=routes.getOrNull(chosenRoute)?:return@LaunchedEffect
  if(!overviewWasVisible){returnZoom=m.cameraPosition.zoom;overviewWasVisible=true}
  val p=route.remainingPoints(progress)+listOfNotNull(route.points.lastOrNull(),gps.fix?.let{RoutePoint(it.lat,it.lon)})
  if(p.isEmpty())return@LaunchedEffect
  m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(m.cameraPosition).bearing(0.0).tilt(0.0).padding(0.0,0.0,0.0,0.0).build()))
  val south=p.minOf{it.lat};val north=p.maxOf{it.lat};val west=p.minOf{it.lon};val east=p.maxOf{it.lon}
  if(east-west<180){
   val latExtra=((0.0005-(north-south))/2).coerceAtLeast(0.0)
   val lonExtra=((0.0005-(east-west))/2).coerceAtLeast(0.0)
   val bounds=LatLngBounds.Builder().includes(listOf(LatLng((south-latExtra).coerceAtLeast(-85.0),(west-lonExtra).coerceAtLeast(-180.0)),LatLng((north+latExtra).coerceAtMost(85.0),(east+lonExtra).coerceAtMost(180.0)))).build()
   runCatching{m.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds,(minOf(viewportHeight,viewportWidth)/8).coerceIn(12,70)),400)}
  }
 }
 // Read only the existing visible vector tiles; no online lookup or guessed exits.
 val exitCallback by rememberUpdatedState(onHighwayExit)
 val latestManeuver by rememberUpdatedState(maneuver)
 LaunchedEffect(style,visualRoute,maneuver?.hint?.index,maneuver?.hint?.motorwayExit){
  val s=style?:return@LaunchedEffect
  val route=visualRoute?:return@LaunchedEffect
  val hint=maneuver?.hint?:return@LaunchedEffect
  if(!hint.motorwayExit || hint.kind==ManeuverKind.ROUNDABOUT || hint.kind==ManeuverKind.STRAIGHT)return@LaunchedEffect
  val vertex=route.points.getOrNull(hint.index)?:return@LaunchedEffect
  while(true){
   val ahead=latestManeuver
   if(ahead!=null&&ahead.metres<=1000&&ahead.hint.highway==null){
    val found=runCatching{
     val source=s.getSourceAs<VectorSource>("local-"+handle.archive.id)
     val candidates=source?.querySourceFeatures(arrayOf("street_labels_points"),Expression.eq(Expression.get("kind"),Expression.literal("motorway_junction"))).orEmpty().mapNotNull{feature->
      val point=feature.geometry() as? Point?:return@mapNotNull null
      fun label(key:String)=runCatching{feature.getStringProperty(key)?.trim()?.takeIf{it.isNotBlank()&&it.length<=100&&!it.contains('\n')}}.getOrNull()
      ExitCandidate(RoutePoint(point.latitude(),point.longitude()),label("ref"),label("name"))
     }
     HighwayExitPolicy.resolve(vertex,candidates)
    }.getOrNull()
    if(found!=null){exitCallback(found);break}
   }
   delay(1000)
  }
 }
 // Port of the archived DriveHome LocalMap motion implementation.
 // No extrapolation: interpolate only between actual received GNSS fixes.
 LaunchedEffect(style,map,ready,gps.fix,progress,progressState,visualRoute,following,recenter,headingUp,autoZoom,perspective,manualZoom,routeFollowing,viewportHeight,overview,miniMode){
  val s=style ?: return@LaunchedEffect
  val m=map ?: return@LaunchedEffect
  if(!ready)return@LaunchedEffect
  val fix=gps.fix
  val empty="{\"type\":\"FeatureCollection\",\"features\":[]}"
  fun render(point:GpsFix?,direction:Double?){
   val json=point?.let{pointGeoJson(it.lat,it.lon,direction)} ?: empty
   s.getSourceAs<GeoJsonSource>("gps")?.setGeoJson(if(direction==null)json else empty)
   s.getSourceAs<GeoJsonSource>("gps-direction")?.setGeoJson(if(direction!=null)json else empty)
   val location=point?.let{Location("gps").apply{latitude=it.lat;longitude=it.lon;accuracy=it.accuracy}}
   s.getSourceAs<GeoJsonSource>("gps-accuracy")?.setGeoJson(accuracyGeoJson(location))
  }
  if(fix==null){
   rendered=null;lastFix=null;renderedBearing=null;lastRecenter=-1;lastFollow=false
   wasMatched=false;drawRemaining(s,visualAlong);render(null,null);return@LaunchedEffect
  }
  if(!mapVisible())return@LaunchedEffect
  if(routeFollowing&&progressState==ProgressState.ON_ROUTE&&progress?.elapsedNanos!=fix.elapsedNanos)return@LaunchedEffect
  val accepted=progress?.takeIf{routeFollowing&&progressState==ProgressState.ON_ROUTE&&it.elapsedNanos==fix.elapsedNanos}
  val targetAlong=accepted?.along
  val fromAlong=visualAlong.takeIf{wasMatched}
  val old=rendered
  val previous=lastFix
  val returning=following&&!overview&&returnZoom!=null
  val recentering=following&&(!lastFollow||lastRecenter!=recenter||old==null||returning)
  val modeChanged=headingUp!=lastHeadingMode||perspective!=lastPerspective
  lastFollow=following;lastHeadingMode=headingUp;lastPerspective=perspective;lastRecenter=recenter;lastFix=fix
  var targetFix=accepted?.let{fix.copy(lat=it.point.lat,lon=it.point.lon)}?:fix
  if(accepted==null&&old!=null && fix.speed!=null){
   val metres=FloatArray(1)
   Location.distanceBetween(old.lat,old.lon,fix.lat,fix.lon,metres)
   if(MotionPolicy.stationaryJitter(fix.speed,metres[0],fix.accuracy))targetFix=fix.copy(lat=old.lat,lon=old.lon)
  }
  val from=old ?: targetFix
  val cameraStart=m.cameraPosition
  val baseZoom=MotionPolicy.navigationZoom(fix.speed,autoZoom).coerceIn(14.5,19.0)
  val desiredZoom=if(routeFollowing && autoZoom && !manualZoom)ManeuverPolicy.zoom(baseZoom,maneuver,fix.speed) else baseZoom
  val zoom=if(returning)returnZoom!!.coerceIn(14.5,19.0) else if(recentering)desiredZoom.coerceIn(14.5,19.0) else if(autoZoom && following && !manualZoom)desiredZoom.coerceIn(cameraStart.zoom-0.7,cameraStart.zoom+0.7).coerceIn(14.5,19.0) else cameraStart.zoom
  val tilt=if(perspective)35.0 else 0.0
  val oldDirection=renderedBearing
  val measured=MotionPolicy.measuredBearing(fix)
  val direction=targetAlong?.let{geometry?.bearingAt(it)} ?: measured ?: if(routeFollowing && fix.speed!=null && fix.speed<=0.8f)oldDirection else null
  val targetBearing=if(!headingUp)0.0 else direction ?: if(modeChanged)0.0 else cameraStart.bearing
  val interval=previous?.let{(fix.elapsedNanos-it.elapsedNanos)/1_000_000L} ?: 1000L
  val duration=if(returning)400L else if(old==null||recentering||modeChanged||(targetAlong!=null&&fromAlong==null))0L else MotionPolicy.duration(interval)
  fun frame(f:Double){
   val along=targetAlong?.let{to->(fromAlong?:to)+(to-(fromAlong?:to))*f}
   val sample=along?.let{geometry?.sample(it)}
   val point=if(sample!=null)targetFix.copy(lat=sample.point.lat,lon=sample.point.lon)else targetFix.copy(lat=from.lat+(targetFix.lat-from.lat)*f,lon=MotionPolicy.interpolateAngle(from.lon,targetFix.lon,f))
   wasMatched=sample!=null
   if(sample!=null)visualAlong=sample.along
   rendered=point
   val angle=sample?.let{geometry?.bearingAt(it.along)} ?: direction?.let{if(oldDirection==null)it else MotionPolicy.interpolateAngle(oldDirection,it,f)}
   drawRemaining(s,visualAlong)
   renderedBearing=angle
   render(point,angle)
   if(following&&!overview){
    val cameraBearing=if(sample!=null&&headingUp&&angle!=null)(angle+360.0)%360.0 else (MotionPolicy.interpolateAngle(cameraStart.bearing,targetBearing,f)+360.0)%360.0
    val cameraTarget=if(returning){val start=cameraStart.target?:LatLng(point.lat,point.lon);LatLng(start.latitude+(point.lat-start.latitude)*f,MotionPolicy.interpolateAngle(start.longitude,point.lon,f))} else LatLng(point.lat,point.lon)
    m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder()
     .target(cameraTarget).zoom(cameraStart.zoom+(zoom-cameraStart.zoom)*f)
     .bearing(cameraBearing).tilt(cameraStart.tilt+(tilt-cameraStart.tilt)*f)
     .padding(0.0,if(routeFollowing && headingUp)viewportHeight*0.32 else 0.0,0.0,0.0).build()))
   }
  }
  animating=true
  try{
   if(duration==0L)frame(1.0) else {
    val begun=withFrameNanos{it};var lastFrame=begun
    while(true){
     val now=withFrameNanos{it}
     if(!mapVisible())break
     val fraction=((now-begun)/1_000_000.0/duration).coerceIn(0.0,1.0)
     if(fraction>=1.0||now-lastFrame>=33_000_000L){frame(fraction);lastFrame=now}
     if(fraction>=1.0)break
    }
   }
  }finally{animating=false}
  if(following&&!overview){if(returning)returnZoom=null;bearing=m.cameraPosition.bearing.toFloat();cameraCallback(m.cameraPosition)}
 }
 // Outside follow mode the compass and perspective controls change the view, not GPS tracking.
 LaunchedEffect(map,ready,headingUp,perspective,following,routeFollowing,overview){
  val m=map ?: return@LaunchedEffect
  if(ready&&!following&&!overview){
   val p=m.cameraPosition
   m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(p).bearing(if(!headingUp)0.0 else p.bearing).tilt(if(perspective)35.0 else 0.0).padding(0.0,0.0,0.0,0.0).build()))
  }
 }
 Column(modifier){
  Box(Modifier.fillMaxWidth().weight(1f)){
   AndroidView(factory={view},modifier=Modifier.fillMaxSize().onSizeChanged{viewportHeight=it.height;viewportWidth=it.width})
   if(!miniMode&&!overview)Column(Modifier.align(Alignment.TopStart).padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
    FilledTonalIconButton(onClick=onHeading,enabled=ready,modifier=Modifier.size(56.dp)){
     Icon(painterResource(R.drawable.ic_nav_compass),contentDescription=if(headingUp)"Orienta a nord" else "Orienta nel senso di marcia",modifier=Modifier.size(28.dp).rotate(-bearing))
    }
    FilledTonalButton(onClick=onPerspective,enabled=ready,modifier=Modifier.size(56.dp),contentPadding=PaddingValues(0.dp)){Text(if(perspective)"3D" else "2D")}
   }
   if(!miniMode&&!routeFollowing)FilledTonalIconButton(onClick={manualZoom=false;onLocate()},modifier=Modifier.align(Alignment.BottomEnd).padding(12.dp).size(56.dp),colors=IconButtonDefaults.filledTonalIconButtonColors(containerColor=if(following&&gps.fix!=null)Color(0xFF1968BE) else MaterialTheme.colorScheme.surfaceVariant,contentColor=if(following&&gps.fix!=null)Color.White else MaterialTheme.colorScheme.onSurfaceVariant)){
    Icon(painterResource(R.drawable.ic_nav_locate),contentDescription=if(routeFollowing)"Ricentra" else "Localizzami",modifier=Modifier.size(28.dp))
   }
   if(!miniMode)Column(Modifier.align(Alignment.BottomStart).padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
    if(gps.status!="GPS attivo" && gps.status!="GPS disattivato")Surface(shape=MaterialTheme.shapes.small,color=MaterialTheme.colorScheme.surface){Text(gps.status,modifier=Modifier.padding(6.dp),style=MaterialTheme.typography.labelMedium)}
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
     Surface(shape=CircleShape,color=if(speedAdvisory==SpeedAdvisory.NONE)MaterialTheme.colorScheme.surface else Color(0xFF761B27),border=if(speedAdvisory==SpeedAdvisory.NONE)null else BorderStroke(2.dp,Color(0xFFFF4959)),contentColor=if(speedAdvisory==SpeedAdvisory.NONE)MaterialTheme.colorScheme.onSurface else Color.White,tonalElevation=4.dp,modifier=Modifier.size(84.dp)){
      Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
       Text(gps.kmh?.toString()?:"—",style=MaterialTheme.typography.headlineMedium,color=if(speedAdvisory==SpeedAdvisory.NONE)MaterialTheme.colorScheme.onSurface else Color.White)
       Text("km/h",style=MaterialTheme.typography.labelMedium)
      }
     }
     roadLimit?.let{limit->
      Surface(shape=CircleShape,color=Color.White,border=BorderStroke(5.dp,Color(0xFFD52F39)),modifier=Modifier.size(68.dp).semantics{contentDescription=if(limit.approximate)"Limite cartografico approssimato "+limit.kmh else "Limite cartografico "+limit.kmh}){
       Box(contentAlignment=Alignment.Center){Text(limit.kmh.toString(),color=Color(0xFF151515),fontSize=22.sp,fontWeight=FontWeight.Bold)}
      }
     }
    }
   }
   if(!miniMode&&cameraPoints.isNotEmpty())Surface(Modifier.align(Alignment.TopCenter).padding(top=8.dp,start=72.dp,end=72.dp),shape=MaterialTheme.shapes.small,color=MaterialTheme.colorScheme.surface.copy(alpha=0.92f)){
    Text("Punti indicativi · © OpenStreetMap / SpeedCams.world · ODbL",modifier=Modifier.padding(6.dp),style=MaterialTheme.typography.labelSmall,maxLines=2)
   }
   if(!miniMode&&showZoomButtons)Column(Modifier.align(Alignment.TopEnd).padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
    Button(onClick={if(!overview)manualZoom=true;onGesture();onGestureEnd();map?.let{it.animateCamera(CameraUpdateFactory.zoomIn())}},enabled=ready,modifier=Modifier.size(56.dp).semantics{contentDescription="Ingrandisci mappa"},contentPadding=PaddingValues(0.dp)){Text("+",style=MaterialTheme.typography.headlineSmall)}
    Button(onClick={if(!overview)manualZoom=true;onGesture();onGestureEnd();map?.let{it.animateCamera(CameraUpdateFactory.zoomOut())}},enabled=ready,modifier=Modifier.size(56.dp).semantics{contentDescription="Riduci mappa"},contentPadding=PaddingValues(0.dp)){Text("−",style=MaterialTheme.typography.headlineSmall)}
   }
  }
  if(failed)Text("Errore di rendering: verifica compatibilità del file e del provider.",color=MaterialTheme.colorScheme.error)
  else if(!ready)Text("Caricamento mappa locale…")
 }
}

private fun routeLineGeoJson(points:List<RoutePoint>,index:Int):String=JSONObject().put("type","FeatureCollection").put("features",JSONArray().apply{
 if(points.size>=2)put(JSONObject().put("type","Feature").put("properties",JSONObject().put("routeColor",routeColor(index))).put("geometry",JSONObject().put("type","LineString").put("coordinates",JSONArray().apply{points.forEach{put(JSONArray().put(it.lon).put(it.lat))}})))
}).toString()

/** Static three-lens icon. Equal illumination does not indicate current signal state. */
private fun trafficSignalBitmap():android.graphics.Bitmap{
 val bmp=android.graphics.Bitmap.createBitmap(32,48,android.graphics.Bitmap.Config.ARGB_8888)
 val canvas=android.graphics.Canvas(bmp)
 val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
 paint.color=android.graphics.Color.WHITE
 canvas.drawRoundRect(3f,1f,29f,47f,8f,8f,paint)
 paint.color=android.graphics.Color.rgb(24,30,39)
 canvas.drawRoundRect(5f,3f,27f,45f,6f,6f,paint)
 listOf(11f to android.graphics.Color.rgb(235,90,90),24f to android.graphics.Color.rgb(250,193,70),37f to android.graphics.Color.rgb(88,189,129)).forEach{(y,color)->
  paint.color=color;canvas.drawCircle(16f,y,4.5f,paint)
 }
 return bmp
}
