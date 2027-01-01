package com.archimede.drivenav

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.location.Location
import android.view.Gravity
import android.view.Surface
import android.widget.FrameLayout
import android.widget.TextView
import kotlinx.coroutines.*
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.VectorSource

private const val CREDIT_MS=5000L
private const val EMPTY="{\"type\":\"FeatureCollection\",\"features\":[]}"

/** Draws DriveNav's offline map into a Surface owned by DriveHome, through a private
 * virtual display. Map files, style and engine never leave this process. Main thread only. */
internal class HomeMapRenderer(
 private val context:Context,private val scope:CoroutineScope,private val surface:Surface,
 private val spec:SurfaceSpec,private var dark:Boolean
){
 /** LOADING, READY, NO_MAP or ERROR. */
 var status="LOADING";private set
 private var display:VirtualDisplay?=null
 private var presentation:Presentation?=null
 private var view:MapView?=null
 private var map:MapLibreMap?=null
 private var style:Style?=null
 private var handle:MapHandle?=null
 private var job:Job?=null
 private var running=false
 private var wanted=true
 private var marker:MarkerKey?=null
 private var camera:CameraKey?=null
 private var lead:RoutePoint?=null
 /** Changes when the style is rebuilt, so cached road names are dropped. */
 var generation=0;private set
 private var closed=false
 private var preview:RoutePreview?=null
 private var suffixSegment=Int.MIN_VALUE
 private var geometry:RouteGeometry?=null
 private var bearing=0.0
 private var gestureUntil=0L
 private var zoomOffset=0.0

 fun start(){
  job=scope.launch{
   try{
    val store=LibraryStore(context)
    val tree=store.selected()?:run{status="NO_MAP";return@launch}
    var opened:MapHandle?=null
    try{withContext(Dispatchers.IO){opened=MapHandle.open(context,store,tree)}}
    catch(e:CancellationException){opened?.close();throw e}
    handle=opened
    if(closed){handle?.close();handle=null;return@launch}
    show()
   }catch(e:CancellationException){throw e}
   catch(e:MapAccessError){status="NO_MAP"}
   catch(_:Exception){status="ERROR"}
  }
 }
 private fun show(){
  if(!surface.isValid){status="ERROR";return}
  val manager=context.getSystemService(DisplayManager::class.java)
  val virtual=manager.createVirtualDisplay("DriveNavHomeMap",spec.width,spec.height,spec.dpi,surface,
   DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)?:run{status="ERROR";return}
  display=virtual
  val window=Presentation(context,virtual.display)
  presentation=window
  val inner=window.context
  MapLibre.getInstance(context.applicationContext)
  MapLibre.setConnected(false)
  val mapView=MapView(inner,MapLibreMapOptions.createFromAttributes(inner).textureMode(true).logoEnabled(false).attributionEnabled(false).compassEnabled(false))
  view=mapView
  mapView.onCreate(null)
  val root=FrameLayout(inner)
  root.addView(mapView,FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,FrameLayout.LayoutParams.MATCH_PARENT))
  val credit=TextView(inner).apply{text="© OpenStreetMap contributors";textSize=10f;setTextColor(Color.WHITE);setBackgroundColor(0x99000000.toInt());setPadding(6,2,6,2)}
  root.addView(credit,FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,FrameLayout.LayoutParams.WRAP_CONTENT,Gravity.BOTTOM or Gravity.END))
  // OSMF attribution guidelines allow fading after five seconds; full credits stay in DriveNav > Informazioni.
  credit.postDelayed({credit.visibility=android.view.View.GONE},CREDIT_MS)
  window.setContentView(root)
  window.show()
  // The client may have been hidden while the map files were opening.
  if(wanted)begin()
  mapView.getMapAsync{ready->if(!closed){mapView.setMaximumFps(HomeRenderPolicy.MAX_FPS);map=ready;applyStyle()}}
 }
 private fun applyStyle(){
  val m=map?:return
  val archive=handle?.archive?:return
  style=null;status="LOADING"
  m.setStyle(Style.Builder().fromJson(offlineStyle(listOf(archive),dark))){s->
   if(closed)return@setStyle
   s.addImage("drivenav-arrow-icon",directionBitmap())
   s.addSource(GeoJsonSource("gps-direction",EMPTY))
   s.addLayer(SymbolLayer("drivenav-arrow","gps-direction").withProperties(
    PropertyFactory.iconImage("drivenav-arrow-icon"),PropertyFactory.iconSize(0.75f),
    PropertyFactory.iconAllowOverlap(true),PropertyFactory.iconIgnorePlacement(true),
    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
    PropertyFactory.iconRotate(Expression.get("bearing"))))
   s.addImage("drivenav-destination-pin",destinationBitmap())
   s.addSource(GeoJsonSource("route-destination",EMPTY))
   s.addLayer(SymbolLayer("route-destination-marker","route-destination").withProperties(
    PropertyFactory.iconImage("drivenav-destination-pin"),PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
    PropertyFactory.iconAllowOverlap(true),PropertyFactory.iconIgnorePlacement(true)))
   style=s;preview=null;suffixSegment=Int.MIN_VALUE;marker=null;camera=null;lead=null;generation++;status="READY"
  }
 }
 fun setDark(value:Boolean){if(value!=dark){dark=value;applyStyle()}}
 fun resume(){wanted=true;begin()}
 private fun begin(){val v=view?:return;if(!running&&!closed){v.onStart();v.onResume();running=true}}
 fun pause(){wanted=false;val v=view?:return;if(running){v.onPause();v.onStop();running=false}}
 /** Pan in surface pixels and pinch factor forwarded by the client; follow resumes after 10 s. */
 fun gesture(dx:Float,dy:Float,scale:Float,recenter:Boolean,now:Long){
  // After any gesture the follow camera must be applied again, even if nothing moved.
  camera=null
  if(recenter){gestureUntil=0L;zoomOffset=0.0;return}
  val m=map?:return
  if(dx.isFinite()&&dy.isFinite()&&(dx!=0f||dy!=0f)){m.scrollBy(-dx,-dy);gestureUntil=now+10_000L}
  if(scale.isFinite()&&scale>0f&&scale!=1f){
   val step=(kotlin.math.ln(scale.toDouble())/kotlin.math.ln(2.0)).coerceIn(-2.0,2.0)
   zoomOffset=(zoomOffset+step).coerceIn(-6.0,3.0)
   m.moveCamera(CameraUpdateFactory.zoomBy(step))
  }
 }
 fun update(fix:GpsFix?,route:RoutePreview?,progress:RouteProgress?,maneuver:ManeuverAhead?,now:Long){
  val s=style?:return
  val m=map?:return
  if(!running)return
  drawRoute(s,route,progress)
  val direction=progress?.let{geometry?.bearingAt(it.along)}?:fix?.let{MotionPolicy.measuredBearing(it)}
  if(direction!=null)bearing=direction
  val point=if(fix==null)null else progress?.point?:RoutePoint(fix.lat,fix.lon)
  val nextMarker=MarkerKey(point,if(point==null)null else direction,HomeRenderPolicy.accuracyStep(fix?.accuracy))
  if(HomeRenderPolicy.markerChanged(marker,nextMarker,fix?.speed)){
   marker=nextMarker
   val json=point?.let{pointGeoJson(it.lat,it.lon,direction)}?:EMPTY
   s.getSourceAs<GeoJsonSource>("gps")?.setGeoJson(if(direction==null)json else EMPTY)
   s.getSourceAs<GeoJsonSource>("gps-direction")?.setGeoJson(if(direction!=null)json else EMPTY)
   s.getSourceAs<GeoJsonSource>("gps-accuracy")?.setGeoJson(accuracyGeoJson(if(fix==null||point==null)null else Location("gps").apply{latitude=point.lat;longitude=point.lon;accuracy=fix.accuracy}))
  }
  if(point==null||now<gestureUntil)return
  val base=MotionPolicy.navigationZoom(fix?.speed,true).coerceIn(14.5,19.0)
  val zoom=((if(route!=null)ManeuverPolicy.zoom(base,maneuver,fix?.speed) else base)+zoomOffset).coerceIn(8.0,19.0)
  val next=CameraKey(point,zoom,bearing,if(route!=null)spec.height*0.32 else 0.0)
  if(!HomeRenderPolicy.cameraChanged(camera,next,fix?.speed))return
  camera=next
  // One frame per real change: no continuous animation in a preview window.
  m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder()
   .target(LatLng(point.lat,point.lon)).zoom(zoom).bearing(next.bearing).tilt(0.0)
   .padding(0.0,next.bottomPadding,0.0,0.0).build()))
 }
 private fun drawRoute(s:Style,route:RoutePreview?,progress:RouteProgress?){
  if(route!==preview){
   preview=route;geometry=route?.let{RouteGeometry(it.points)};suffixSegment=Int.MIN_VALUE;lead=null
   val end=route?.points?.lastOrNull()
   s.getSourceAs<GeoJsonSource>("route-destination")?.setGeoJson(if(end!=null)pointGeoJson(end.lat,end.lon) else EMPTY)
  }
  if(route==null){
   if(suffixSegment!=-2){
    s.getSourceAs<GeoJsonSource>("route-selected")?.setGeoJson(EMPTY)
    s.getSourceAs<GeoJsonSource>("route-lead")?.setGeoJson(EMPTY)
    suffixSegment=-2
   }
   return
  }
  val sample=progress?.let{geometry?.sample(it.along)}
  val segment=sample?.segment?:-1
  val changed=segment!=suffixSegment
  if(changed){
   val rest=if(sample==null)route.points else route.points.drop(segment+1)
   s.getSourceAs<GeoJsonSource>("route-selected")?.setGeoJson(homeLineGeoJson(rest))
   suffixSegment=segment
  }
  val next=if(sample==null)null else route.points.getOrNull(segment+1)
  val start=sample?.point
  val previous=lead
  // Without a position on the route the empty lead is already drawn.
  if(!changed&&start==null)return
  if(!changed&&start!=null&&previous!=null&&HomeRenderPolicy.metres(previous,start)<2.0)return
  lead=start
  s.getSourceAs<GeoJsonSource>("route-lead")?.setGeoJson(if(sample!=null&&next!=null)homeLineGeoJson(listOf(sample.point,next)) else EMPTY)
 }
 /** Road names from the tiles already loaded: (current road, road after the next turn). Null when unsure. */
 fun streets(point:RoutePoint?,heading:Double?,route:RoutePreview?,maneuver:ManeuverAhead?):Pair<String?,String?>{
  val archive=handle?.archive?:return null to null
  val source=style?.getSource("local-"+archive.id) as? VectorSource?:return null to null
  if(point==null)return null to null
  val lines=runCatching{source.querySourceFeatures(arrayOf("street_labels"),null).flatMap{feature->
   val name=listOf("name:it","name","ref").firstNotNullOfOrNull{key->if(feature.hasNonNullValueForProperty(key))feature.getStringProperty(key).takeIf{it.isNotBlank()} else null}
   val parts=when(val shape=feature.geometry()){
    is org.maplibre.geojson.LineString->listOf(shape.coordinates())
    is org.maplibre.geojson.MultiLineString->shape.coordinates()
    else->emptyList()
   }
   if(name==null)emptyList() else parts.map{part->NamedLine(name,part.map{RoutePoint(it.latitude(),it.longitude())})}
  }}.getOrDefault(emptyList())
  val current=heading?.let{StreetNamePolicy.pick(point,it,lines)}
  val after=run{
   val g=geometry?:return@run null
   val points=route?.points?:return@run null
   val hint=maneuver?.hint?:return@run null
   val sample=g.cumulative.getOrNull(hint.endIndex)?.let{g.sample((it+25.0).coerceAtMost(g.length))}?:return@run null
   val next=points.getOrNull(sample.segment+1)?:return@run null
   StreetNamePolicy.pick(sample.point,RouteGeometry.bearing(points[sample.segment],next),lines)
  }
  return current to after
 }
 fun close(){
  if(closed)return
  closed=true;job?.cancel()
  runCatching{pause()}
  runCatching{view?.onDestroy()}
  runCatching{presentation?.dismiss()}
  runCatching{display?.release()}
  runCatching{surface.release()}
  runCatching{handle?.close()}
  view=null;map=null;style=null;presentation=null;display=null;handle=null
 }
}
private fun homeLineGeoJson(points:List<RoutePoint>):String=if(points.size<2)EMPTY else
 org.json.JSONObject().put("type","FeatureCollection").put("features",org.json.JSONArray().put(
  org.json.JSONObject().put("type","Feature").put("properties",org.json.JSONObject().put("routeColor",routeColor(0)))
   .put("geometry",org.json.JSONObject().put("type","LineString").put("coordinates",org.json.JSONArray().apply{points.forEach{put(org.json.JSONArray().put(it.lon).put(it.lat))}})))).toString()
