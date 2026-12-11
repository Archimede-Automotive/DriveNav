package com.archimede.drivenav

import kotlin.math.*

internal data class RouteProgress(val segment:Int,val fraction:Double,val along:Double,val point:RoutePoint,val metres:Int,val seconds:Int,val elapsedNanos:Long)
internal enum class ProgressState { WAITING, VERIFYING, ON_ROUTE, OFF_ROUTE }

/** Conservative projection onto the chosen polyline, not a general road-network map matcher. */
internal class RouteProgressTracker(private val route:RoutePreview){
 private val points=route.points
 private val geometry=RouteGeometry(points)
 private val cumulative=geometry.cumulative
 private fun startSegment(distance:Double):Int{
  var lo=0;var hi=cumulative.lastIndex
  while(lo+1<hi){val mid=(lo+hi)/2;if(cumulative[mid]<distance)lo=mid else hi=mid}
  return lo
 }
 fun limit(progress:RouteProgress?):RoadLimit?=progress?.let{route.roadLimits.getOrNull(it.segment)}
 fun clearDeviation(fix:GpsFix,previous:RouteProgress?):Boolean{
  val separation=FastReroutePolicy.clearSeparation(GpsPolicy.kmh(fix),fix.accuracy,MotionPolicy.measuredBearing(fix)!=null)?:return false
  if(points.size<2)return false
  val low=(previous?.along?.minus(80)?:0.0).coerceAtLeast(0.0)
  val high=(previous?.along?.plus(1800)?:1800.0).coerceAtMost(geometry.length)
  val origin=RoutePoint(fix.lat,fix.lon)
  for(i in startSegment(low) until points.lastIndex){
   if(cumulative[i]>high)break
   val a=points[i];val z=points[i+1];val len=RouteGeometry.distance(a,z)
   if(RouteGeometry.distance(origin,a)<=len+separation&&distanceToSegment(origin,a,z)<=separation)return false
  }
  return true
 }
 private val times=route.nodeTimes.takeIf{t->t.size==points.size && t.size>=2 && t.all{it.isFinite()} && t.last()>t.first() && t.indices.drop(1).all{t[it]>=t[it-1]}}
 fun maneuver(progress:RouteProgress?):ManeuverAhead?=progress?.let{ManeuverPolicy.next(route.maneuvers,cumulative,it.along)}
 fun match(fix:GpsFix,previous:RouteProgress?):RouteProgress?{
  if(points.size<2 || cumulative.last()<=0 || GpsPolicy.fresh(fix,fix.elapsedNanos)==null || fix.accuracy>35f)return null
  if(previous!=null&&fix.elapsedNanos<=previous.elapsedNanos)return null
  val tolerance=(fix.accuracy*1.25+5).coerceIn(10.0,28.0)
  val age=previous?.let{((fix.elapsedNanos-it.elapsedNanos)/1e9).coerceIn(0.0,120.0)}?:0.0
  val speed=fix.speed?.takeIf{it.isFinite()&&it>=0}?.toDouble()?:20.0
  val low=previous?.let{(it.along-max(18.0,fix.accuracy*1.5)).coerceAtLeast(0.0)}?:0.0
  val high=previous?.let{(it.along+max(25.0,age*max(speed+8,12.0)+fix.accuracy*1.5+10)).coerceAtMost(cumulative.last())}?:min(cumulative.last(),1500.0)
  val origin=RoutePoint(fix.lat,fix.lon)
  val lonScale=111195.0*cos(Math.toRadians(fix.lat))
  val heading=MotionPolicy.measuredBearing(fix)
  fun local(p:RoutePoint):Pair<Double,Double> = MotionPolicy.interpolateAngle(0.0,p.lon-origin.lon,1.0)*lonScale to (p.lat-origin.lat)*111195.0
  var best:RouteProgress?=null
  var score=Double.POSITIVE_INFINITY
  for(i in startSegment(low) until points.lastIndex){
   if(cumulative[i+1]<low)continue
   if(cumulative[i]>high)break
   val length=cumulative[i+1]-cumulative[i]
   if(length<0.01)continue
   val (ax,ay)=local(points[i]);val (bx,by)=local(points[i+1])
   val dx=bx-ax;val dy=by-ay;val denom=dx*dx+dy*dy
   if(denom<=0.0001)continue
   val fraction=(-(ax*dx+ay*dy)/denom).coerceIn(0.0,1.0)
   val along=cumulative[i]+length*fraction
   if(along<low||along>high)continue
   val error=hypot(ax+fraction*dx,ay+fraction*dy)
   if(error>tolerance)continue
   val delta=heading?.let{abs(MotionPolicy.interpolateAngle(0.0,Math.toDegrees(atan2(dx,dy))-it,1.0))}?:0.0
   if(heading!=null&&delta>100)continue
   // Prefer proximity and direction, then continuity at crossings.
   val candidateScore=error+delta/8.0+(previous?.let{abs(along-(it.along+speed*age))*0.05}?:along*0.003)
   if(candidateScore>=score)continue
   val p=RoutePoint(points[i].lat+(points[i+1].lat-points[i].lat)*fraction,MotionPolicy.interpolateAngle(points[i].lon,points[i+1].lon,fraction))
   val remainingFraction=(1-along/cumulative.last()).coerceIn(0.0,1.0)
   val timeFraction=times?.let{t->(1-(t[i]+(t[i+1]-t[i])*fraction-t.first())/(t.last()-t.first())).coerceIn(0.0,1.0)}?:remainingFraction
   best=RouteProgress(i,fraction,along,p,(route.metres*remainingFraction).roundToInt(),(route.seconds*timeFraction).roundToInt(),fix.elapsedNanos)
   score=candidateScore
  }
  val match=best?:return null
  // Small backwards GPS noise must not repaint the already travelled road.
  if(previous!=null&&match.along<previous.along){
   if(previous.along-match.along>max(12.0,fix.accuracy*1.5))return null
   return previous.copy(elapsedNanos=fix.elapsedNanos)
  }
  return match
 }
}
internal fun RoutePreview.remainingPoints(progress:RouteProgress?):List<RoutePoint>{
 if(progress==null)return points
 if(progress.segment !in 0 until points.lastIndex)return points
 // Rounded distance may reach zero while a short real segment remains.
 if(progress.segment==points.lastIndex-1&&progress.fraction>=1.0)return emptyList()
 return listOf(progress.point)+points.subList(progress.segment+1,points.size)
}

private fun distanceToSegment(p:RoutePoint,a:RoutePoint,b:RoutePoint):Double{
 val scale=111195.0*cos(Math.toRadians(p.lat))
 fun x(q:RoutePoint)=MotionPolicy.interpolateAngle(0.0,q.lon-p.lon,1.0)*scale
 fun y(q:RoutePoint)=(q.lat-p.lat)*111195.0
 val ax=x(a);val ay=y(a);val dx=x(b)-ax;val dy=y(b)-ay;val n=dx*dx+dy*dy
 val q=if(n>0)(-(ax*dx+ay*dy)/n).coerceIn(0.0,1.0)else 0.0
 return hypot(ax+q*dx,ay+q*dy)
}
