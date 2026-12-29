package com.archimede.drivenav

import kotlin.math.*

/** Places usable as a stop: close to the remaining route, in driving order. */
internal object AlongRoute{
 const val MAX_OFFSET=400.0
 private const val STEP=4_000.0
 private const val MAX_SAMPLES=10
 fun samples(route:List<RoutePoint>):List<RoutePoint>{
  if(route.isEmpty())return emptyList()
  val out=mutableListOf(route.first());var walked=0.0
  for(i in 1 until route.size){
   walked+=ArrivalPolicy.distance(route[i-1],route[i])
   if(walked>=STEP){out.add(route[i]);walked=0.0;if(out.size>=MAX_SAMPLES)break}
  }
  return out
 }
 /** (metres along the route, metres away from it) of the nearest route segment. */
 fun locate(route:List<RoutePoint>,p:RoutePoint):Pair<Double,Double>?{
  var start=0.0;var best:Pair<Double,Double>?=null
  for(i in 0 until route.size-1){
   val a=route[i];val b=route[i+1]
   val kx=111195.0*cos(Math.toRadians(a.lat));val ky=111195.0
   val bx=(b.lon-a.lon)*kx;val by=(b.lat-a.lat)*ky;val px=(p.lon-a.lon)*kx;val py=(p.lat-a.lat)*ky
   val length=hypot(bx,by)
   val t=if(length>0)((px*bx+py*by)/(length*length)).coerceIn(0.0,1.0) else 0.0
   val off=hypot(px-t*bx,py-t*by)
   if(best==null||off<best.second)best=(start+t*length) to off
   start+=length
  }
  return best
 }
 fun order(route:List<RoutePoint>,places:List<CityResult>):List<CityResult> =
  places.distinctBy{it.lat to it.lon}.mapNotNull{place->locate(route,RoutePoint(place.lat,place.lon))?.takeIf{it.second<=MAX_OFFSET}?.let{it.first to place}}
   .sortedBy{it.first}.map{it.second}.take(40)
}
