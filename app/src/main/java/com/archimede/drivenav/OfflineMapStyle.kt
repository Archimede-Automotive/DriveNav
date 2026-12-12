package com.archimede.drivenav

import org.json.JSONArray
import org.json.JSONObject

/** All resources are device-local. Separate schema mapping, no downloaded style execution. */
internal fun offlineStyle(archives:List<LocalMapArchive>,dark:Boolean):String {
 val sources=JSONObject()
 val layers=JSONArray()
 val mapLayers=mutableListOf<JSONObject>()
 var prefix=""
 fun obj(vararg pairs:Pair<String,Any>):JSONObject=JSONObject().apply{pairs.forEach{(k,v)->put(k,v)}}
 fun arr(vararg values:Any)=JSONArray().apply{values.forEach{put(it)}}
 fun shade(day:String,night:String)=if(dark)night else day
 fun layer(id:String,type:String,paint:JSONObject,sourceLayer:String?=null,source:String?=null,minZoom:Double?=null,layout:JSONObject?=null,filter:JSONArray?=null) {
  val o=obj("id" to (prefix+id),"type" to type,"paint" to paint)
  if(source!=null)o.put("source",source)
  if(sourceLayer!=null)o.put("source-layer",sourceLayer)
  if(minZoom!=null)o.put("minzoom",minZoom)
  if(layout!=null)o.put("layout",layout)
  if(filter!=null)o.put("filter",filter)
  if(prefix.isEmpty())layers.put(o) else mapLayers.add(o)
 }
 val bg=shade("#F0EDE7","#142438")
 layer("base","background",obj("background-color" to bg))
 val hasVector=archives.any{it.info.format=="pbf"}
 for(archive in archives.sortedBy{if(it.info.format=="pbf")1 else 0}) {
  val info=archive.info
  val path=archive.path
  val sourceId="local-"+archive.id
  prefix=sourceId+"-"
  val vector=info.format=="pbf"
  val uri=if(info.archive=="pmtiles")"pmtiles://file://"+path else "mbtiles://"+path
  val attribution=info.attribution.ifBlank{if(vector)"© OpenStreetMap contributors" else "Imported map"}
  sources.put(sourceId,obj("type" to if(vector)"vector" else "raster","url" to uri,"minzoom" to info.minZoom,"maxzoom" to info.maxZoom,"attribution" to attribution).apply{
   if(!vector)put("tileSize",256)
   info.bounds?.takeIf{it.west<it.east && it.south>=-85.051129 && it.north<=85.051129}?.let{put("bounds",arr(it.west,it.south,it.east,it.north))}
  })
  if(!vector){
   layer("raster","raster",obj("raster-opacity" to 1.0),source=sourceId)
   if(hasVector)mapLayers.last().put("maxzoom",(info.maxZoom+1).coerceAtMost(19))
  }
  else {
   val proto=info.schema=="protomaps"
   val shortbread=info.schema=="shortbread"
   fun exists(name:String)=name in info.layers
   fun fill(id:String,name:String,color:String,min:Double=0.0){
    if(exists(name))layer(id,"fill",obj("fill-color" to color),name,sourceId,min)
   }
   fill("earth","earth",bg)
   fill("landcover","landcover",shade("#DCE7D1","#20373F"))
   fill("landuse","landuse",shade("#E4E4D9","#22364A"))
   fill("natural","natural",shade("#CEDFC5","#20373F"))
   fill("water","water",shade("#A9D0E7","#091C34"))
   if(shortbread){
    fill("ocean","ocean",shade("#A9D0E7","#091C34"))
    fill("shortbread-land","land",shade("#DCE7D1","#20373F"))
    fill("shortbread-water","water_polygons",shade("#A9D0E7","#091C34"))
    fill("shortbread-sites","sites",shade("#E4E4D9","#22364A"),12.0)
   }
   val building=if(proto||shortbread)"buildings" else "building"
   fill("building-footprints",building,shade("#D5CFC5","#29435D"),14.0)
   if(exists(building)&&!shortbread){
    val height=if(proto)"height" else "render_height"
    val base=if(proto)"min_height" else "render_min_height"
    layer("buildings-3d","fill-extrusion",obj(
      "fill-extrusion-color" to shade("#D2CCC2","#344D66"),
      "fill-extrusion-height" to arr("max",0,arr("coalesce",arr("get",height),0)),
      "fill-extrusion-base" to arr("max",0,arr("min",arr("coalesce",arr("get",height),0),arr("coalesce",arr("get",base),0))),
      "fill-extrusion-opacity" to 0.83),building,sourceId,15.0,filter=arr("all",arr("has",height),arr("==",arr("geometry-type"),"Polygon")))
   }
   val roads=when{shortbread->"streets";proto->"roads";else->"transportation"}
   val kind=if(proto||shortbread)"kind" else "class"
   val major=if(proto)arr("highway","major_road") else arr("motorway","trunk","primary","secondary")
   val minor=if(proto)arr("minor_road","medium_road","other") else arr("tertiary","minor","service","residential","unclassified","living_street","motorway_link","trunk_link","primary_link","secondary_link","tertiary_link","track","pedestrian")
   fun match(kinds:JSONArray)=arr("in",arr("get",kind),arr("literal",kinds))
   fun width(low:Double,mid:Double,high:Double)=arr("interpolate",arr("linear"),arr("zoom"),6,low,12,mid,18,high)
   fun road(id:String,classes:JSONArray,color:String,edge:String,min:Double,w:JSONArray,outline:JSONArray){
    if(!exists(roads))return
    val layout=obj("line-join" to "round","line-cap" to "round")
    layer(id+"-edge","line",obj("line-color" to edge,"line-width" to outline),roads,sourceId,min,layout,match(classes))
    layer(id,"line",obj("line-color" to color,"line-width" to w),roads,sourceId,min,layout,match(classes))
   }
   road("local-roads",minor,shade("#FFFFFF","#71849B"),shade("#C0B9AF","#293D52"),11.0,width(0.3,1.3,9.0),width(0.5,2.1,11.0))
   road("main-roads",major,shade("#F2C680","#A0B1C2"),shade("#D4A15F","#425970"),5.0,width(0.6,3.0,15.0),width(1.0,4.4,18.0))
   if(shortbread && exists("boundaries"))layer("boundaries","line",obj("line-color" to shade("#9A938A","#8190A1"),"line-width" to 1.0,"line-opacity" to 0.65,"line-dasharray" to arr(3,2)),"boundaries",sourceId,3.0,filter=arr("<=",arr("get","admin_level"),4))
   fun label(id:String,name:String,min:Double,size:Double,line:Boolean=false,filter:JSONArray?=null){
    if(!exists(name))return
    val fields=if(archive.id=="morocco")listOf("name:it","name_en","name:en","name:fr","name","ref") else listOf("name:it","name","name_en","name:en","ref")
    // Empty strings do not block fallback. Prefer available Latin alternative names in Morocco.
    val textField=JSONArray().put("case")
    for(field in fields){
     val value=arr("coalesce",arr("get",field),"")
     textField.put(arr("!=",value,"")).put(value)
    }
    textField.put("")
    val layout=obj("text-field" to textField,
      "text-font" to arr("Noto Sans Regular"),"text-size" to size,"text-max-width" to 8.0,
      "text-padding" to 2)
    if(id=="place-labels" && shortbread)layout.put("symbol-sort-key",arr("-",arr("to-number",arr("get","population"),0)))
    if(line)layout.put("symbol-placement","line")
    layer(id,"symbol",obj("text-color" to shade("#343D48","#DCE4EF"),"text-halo-color" to shade("#F4F2ED","#142438"),"text-halo-width" to 1.3),name,sourceId,min,layout,filter)
   }
   if(shortbread)label("country-labels","boundary_labels",2.0,16.0,filter=arr("==",arr("get","admin_level"),2))
   label("place-labels",when{shortbread->"place_labels";proto->"places";else->"place"},if(shortbread)4.0 else 5.0,14.0)
   if(shortbread)label("major-road-labels","street_labels",8.0,12.0,true,arr("in",arr("get","kind"),arr("literal",major)))
   label("road-labels",when{shortbread->"street_labels";proto->"roads";else->"transportation_name"},12.0,12.0,true,if(proto)arr("any",match(major),match(minor)) else if(shortbread)arr("!",arr("in",arr("get","kind"),arr("literal",major))) else null)
  }
 }
 prefix=""
 // Group visual layers across archives so another source cannot cover roads with its background fills.
 val order=mapOf("raster" to 0,"fill" to 1,"fill-extrusion" to 2,"line" to 3,"symbol" to 4)
 mapLayers.sortedBy{order[it.optString("type")] ?: 5}.forEach{layers.put(it)}
 val empty=obj("type" to "FeatureCollection","features" to JSONArray())
 sources.put("route-alternatives",obj("type" to "geojson","data" to empty))
 layer("route-alternatives","line",obj("line-color" to JSONArray().put("get").put("routeColor"),"line-width" to 4.5,"line-opacity" to 0.7),source="route-alternatives",layout=obj("line-join" to "round","line-cap" to "round"))
 sources.put("route-selected",obj("type" to "geojson","data" to empty))
 sources.put("route-lead",obj("type" to "geojson","data" to empty))
 layer("route-outline","line",obj("line-color" to "#15345C","line-width" to 10.0),source="route-selected",layout=obj("line-join" to "round","line-cap" to "round"))
 layer("route-lead-outline","line",obj("line-color" to "#15345C","line-width" to 10.0),source="route-lead",layout=obj("line-join" to "round","line-cap" to "round"))
 layer("route-selected","line",obj("line-color" to JSONArray().put("get").put("routeColor"),"line-width" to 6.5),source="route-selected",layout=obj("line-join" to "round","line-cap" to "round"))
 layer("route-lead","line",obj("line-color" to JSONArray().put("get").put("routeColor"),"line-width" to 6.5),source="route-lead",layout=obj("line-join" to "round","line-cap" to "round"))
 sources.put("camera-candidates",obj("type" to "geojson","data" to empty))
 layer("camera-candidate-dot","circle",obj("circle-radius" to 10,"circle-color" to "#8C5E18","circle-opacity" to 0.9,"circle-stroke-color" to "#FFF1C7","circle-stroke-width" to 2),source="camera-candidates",minZoom=13.0,filter=arr("==",arr("get","signal"),false))
 layer("camera-candidate-label","symbol",obj("text-color" to "#FFFFFF","text-halo-color" to "#58390B","text-halo-width" to 1.0),source="camera-candidates",minZoom=13.0,layout=obj("text-field" to arr("get","label"),"text-font" to arr("Noto Sans Regular"),"text-size" to 10,"text-allow-overlap" to false),filter=arr("==",arr("get","signal"),false))
 layer("traffic-signals","symbol",obj(),source="camera-candidates",minZoom=14.0,layout=obj("icon-image" to "drivenav-traffic-signal","icon-size" to 0.65,"icon-allow-overlap" to false),filter=arr("==",arr("get","signal"),true))
 sources.put("gps-accuracy",obj("type" to "geojson","data" to empty))
 layer("gps-accuracy","fill",obj("fill-color" to "#3b91ef","fill-opacity" to 0.18),source="gps-accuracy")
 sources.put("gps",obj("type" to "geojson","data" to empty))
 layer("position","circle",obj("circle-radius" to 8,"circle-color" to "#3b91ef","circle-stroke-color" to "#ffffff","circle-stroke-width" to 2),source="gps")
 return obj("version" to 8,"sources" to sources,"layers" to layers,"glyphs" to "asset://offline-glyphs/{fontstack}/{range}.pbf").toString()
}
