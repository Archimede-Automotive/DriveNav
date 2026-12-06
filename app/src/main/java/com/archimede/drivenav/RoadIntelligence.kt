package com.archimede.drivenav

/** RD5 lookup 11 stores canonical tag values, sometimes collapsing several numeric aliases.
 * Never confuse routing speed or inferred road class with the statutory limit. */
internal data class RoadLimit(val kmh:Int,val approximate:Boolean)
internal object RoadIntelligence{
 fun limit(raw:String?):RoadLimit?{
  val tags=raw?.split(' ')?.mapNotNull{val i=it.indexOf('=');if(i>0)it.substring(0,i) to it.substring(i+1)else null}?.toMap()?:return null
  if(tags.keys.any{it.startsWith("maxspeed:conditional")||it.startsWith("maxspeed:variable")})return null
  val direction=if(tags["reversedirection"]=="yes")"maxspeed:backward" else "maxspeed:forward"
  val value=tags[direction]?:tags["maxspeed"]?:return null
  val n=value.toDoubleOrNull()?.takeIf{it.isFinite()&&it%1.0==0.0&&it in 5.0..150.0}?.toInt()?:return null
  return RoadLimit(n,n in setOf(10,20,30,40,50,60,70,80,90))
 }
}
internal class SpeedWarning{
 private var limit:RoadLimit?=null
 private var since=0L
 private var last=0L
 private var alerted=false
 fun observe(road:RoadLimit?,speed:Int?,nanos:Long):Boolean{
  if(road!=limit||speed==null||road==null||road.approximate||nanos<=0||nanos-last>3_000_000_000L){
   limit=road;since=0;alerted=false;last=0
  }
  if(road==null||road.approximate||speed==null||nanos<=last)return false
  last=nanos
  if(speed<=road.kmh){since=0;alerted=false;return false}
  if(speed<=road.kmh+3){since=0;return false}
  if(since==0L)since=nanos
  if(!alerted&&nanos-since>=3_000_000_000L){alerted=true;return true}
  return false
 }
}
internal data class HighwayExit(val ref:String?,val name:String?)
internal data class ExitCandidate(val point:RoutePoint,val ref:String?,val name:String?)
internal object HighwayExitPolicy{
 // A nearby label is not sufficient. Require one junction very close to the verified route
 // exit vertex and no other competing label nearby; otherwise use the engine instruction.
 fun resolve(vertex:RoutePoint,candidates:List<ExitCandidate>):HighwayExit?{
  val nearby=candidates.filter{RouteGeometry.distance(vertex,it.point)<=25}
  val close=nearby.filter{RouteGeometry.distance(vertex,it.point)<=8}
  if(close.isEmpty())return null
  val keys=nearby.map{it.ref to it.name}.distinct()
  if(keys.size!=1)return null
  val first=close.first()
  if(nearby.any{RouteGeometry.distance(first.point,it.point)>8})return null
  return HighwayExit(first.ref,first.name).takeIf{it.ref!=null||it.name!=null}
 }
}
