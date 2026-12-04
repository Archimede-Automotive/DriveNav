package com.archimede.drivehome

/** Archive bounding rectangles, not political borders or guarantees of complete tile coverage. */
data class MapBounds(val west:Double,val south:Double,val east:Double,val north:Double) {
 fun contains(lat:Double,lon:Double):Boolean =
  lat.isFinite() && lon.isFinite() && lat in south..north &&
   (if(west<=east) lon in west..east else lon>=west || lon<=east)
 companion object {
  fun checked(west:Double,south:Double,east:Double,north:Double):MapBounds? {
   if(listOf(west,south,east,north).any{!it.isFinite()})return null
   if(west !in -180.0..180.0 || east !in -180.0..180.0 ||
      south !in -90.0..90.0 || north !in -90.0..90.0 ||
      south>=north || west==east)return null
   return MapBounds(west,south,east,north)
  }
  fun parse(raw:String?):MapBounds? {
   val parts=raw?.split(",")?.map{it.trim().toDoubleOrNull()} ?: return null
   if(parts.size!=4 || parts.any{it==null})return null
   return checked(parts[0]!!,parts[1]!!,parts[2]!!,parts[3]!!)
  }
 }
}
internal object OfflineCoverage {
 /** Unknown metadata must not be presented as a definite absence of coverage. */
 fun outsideKnownBounds(bounds:List<MapBounds?>,lat:Double,lon:Double):Boolean =
  bounds.isNotEmpty() && bounds.all{it!=null && !it.contains(lat,lon)}
}
data class LocalMapArchive(val id:String,val path:String,val info:MapInfo)
