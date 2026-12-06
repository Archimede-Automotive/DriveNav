package com.archimede.drivenav

import kotlin.math.floor
import java.text.Normalizer
import java.util.Locale

internal data class RoutePoint(val lat:Double,val lon:Double) {
 fun valid()=lat.isFinite()&&lon.isFinite()&&lat in -85.0..85.0&&lon in -180.0..<180.0
}
internal data class LocalPlace(val name:String,val country:String,val point:RoutePoint,val population:Long,val context:String=country,val kind:String="",val id:Long=0,val adminKey:String="",val distanceMetres:Int?=null,val searchRank:Int=0)
internal data class RoutePreview(val points:List<RoutePoint>,val metres:Int,val seconds:Int,val nodeTimes:List<Float> = emptyList(),val maneuvers:List<RouteManeuver> = emptyList(),val roadLimits:List<RoadLimit?> = emptyList())
internal enum class RouteFailure { INVALID_POINTS, MISSING_SEGMENT, INCOMPATIBLE_SEGMENT, CORRUPT_SEGMENT, NO_ROAD, NO_ROUTE, TIMEOUT, MEMORY, ENGINE }
internal data class RouteResult(val preview:RoutePreview?=null,val failure:RouteFailure?=null)
internal object RoutingModels {
 const val LOOKUP_VERSION=11
 // Only predefined categories are returned to UI; raw engine text can include locations and paths.
 fun classify(message:String?):RouteFailure {
  val m=message.orEmpty().lowercase(Locale.ROOT)
  return when {
   "lookup version mismatch" in m || "lookup version" in m -> RouteFailure.INCOMPATIBLE_SEGMENT
   "checksum" in m || "too short" in m || "eofexception" in m || "corrupt" in m -> RouteFailure.CORRUPT_SEGMENT
   "timeout" in m || "watchdog" in m -> RouteFailure.TIMEOUT
   "memory limit" in m || "outofmemory" in m -> RouteFailure.MEMORY
   "not mapped" in m || "island detected" in m -> RouteFailure.NO_ROAD
   "no track found" in m || "no route" in m -> RouteFailure.NO_ROUTE
   "datafile" in m || "file not found" in m || "filenotfound" in m -> RouteFailure.MISSING_SEGMENT
   else -> RouteFailure.ENGINE
  }
 }

 fun segment(p:RoutePoint):String {
  require(p.valid())
  val x=(floor(p.lon/5)*5).toInt();val y=(floor(p.lat/5)*5).toInt()
  return (if(x<0)"W" else "E")+kotlin.math.abs(x)+"_"+(if(y<0)"S" else "N")+kotlin.math.abs(y)+".rd5"
 }
 fun segmentName(name:String):Boolean {
  val match=Regex("([EW])([0-9]{1,3})_([NS])([0-9]{1,2})\\.rd5").matchEntire(name) ?: return false
  val x=match.groupValues[2].toInt();val y=match.groupValues[4].toInt()
  return x%5==0&&y%5==0&&x<=180&&y<=90&&name==segment(RoutePoint((if(match.groupValues[3]=="S")-y else y).toDouble().coerceIn(-85.0,85.0),(if(match.groupValues[1]=="W")-x else x).toDouble().coerceIn(-180.0,179.0)))
 }
 fun normalized(s:String)=Normalizer.normalize(s,Normalizer.Form.NFD).replace(Regex("\\p{M}+"),"").lowercase(Locale.ROOT).trim()
 fun parsePlace(line:String,country:String):LocalPlace? {
  val f=line.split('\t')
  if(f.size<19||f[6]!="P"||f[8]!=country)return null
  val name=f[1].trim().take(120)
  val lat=f[4].toDoubleOrNull()?:return null;val lon=f[5].toDoubleOrNull()?:return null
  val point=RoutePoint(lat,lon)
  if(name.isBlank()||!point.valid())return null
  return LocalPlace(name,country,point,f[14].toLongOrNull()?.coerceAtLeast(0)?:0)
 }
}
