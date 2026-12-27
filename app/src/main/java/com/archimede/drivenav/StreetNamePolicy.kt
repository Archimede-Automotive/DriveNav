package com.archimede.drivenav

import kotlin.math.*

internal data class NamedLine(val name:String,val points:List<RoutePoint>)
/** Name of the road the route takes after a maneuver. Returns nothing when unsure. */
internal object StreetNamePolicy{
 const val MAX_METRES=10.0
 const val MAX_ANGLE=30.0
 fun pick(point:RoutePoint,bearing:Double,lines:List<NamedLine>):String?{
  val scale=111195.0*cos(Math.toRadians(point.lat))
  var best:String?=null;var distance=MAX_METRES
  for(line in lines){
   if(line.name.isBlank())continue
   for((a,b) in line.points.zipWithNext()){
    val ax=(a.lon-point.lon)*scale;val ay=(a.lat-point.lat)*111195.0
    val dx=(b.lon-a.lon)*scale;val dy=(b.lat-a.lat)*111195.0
    val n=dx*dx+dy*dy
    if(n<=0.01)continue
    // A road may be drawn in either direction.
    val turn=abs(((Math.toDegrees(atan2(dx,dy))-bearing)%180+180)%180)
    if(min(turn,180-turn)>MAX_ANGLE)continue
    val f=(-(ax*dx+ay*dy)/n).coerceIn(0.0,1.0)
    val error=hypot(ax+f*dx,ay+f*dy)
    if(error<=distance){distance=error;best=line.name}
   }
  }
  return best
 }
}
