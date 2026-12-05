package com.archimede.drivenav

import kotlin.math.*

internal data class RouteProgress(val segment:Int,val fraction:Double,val along:Double,val point:RoutePoint,val metres:Int,val seconds:Int,val elapsedNanos:Long)
internal enum class ProgressState { WAITING, ON_ROUTE, OFF_ROUTE }

/** Conservative projection onto the chosen polyline, not a general road-network map matcher. */
internal class RouteProgressTracker(private val route:RoutePreview){
 private val points=route.points
 private val cumulative=DoubleArray(points.size)
 private val times=route.nodeTimes.takeIf{t->t.size==points.size && t.size>=2 && t.all{it.isFinite()} && t.last()>t.first() && t.indices.drop(1).all{t[it]>=t[it-1]}}
 init {
  for(i in 1 until points.size)cumulative[i]=cumulative[i-1]+metres(points[i-1],points[i])
 }
 private fun metres(a:RoutePoint,b:RoutePoint):Double{
  val y=(b.lat-a.lat)*111195.0
  val x=MotionPolicy.interpolateAngle(a.lon,b.lon,1.0).let{MotionPolicy.interpolateAngle(0.0,it-a.lon,1.0)}*111195.0*cos(Math.toRadians((a.lat+b.lat)/2))
  return hypot(x,y)
 }
 fun maneuver(progress:RouteProgress?):ManeuverAhead?=progress?.let{ManeuverPolicy.next(route.maneuvers,cumulative,it.along)}
 fun match(fix:GpsFix,previous:RouteProgress?):RouteProgress?{
  if(points.size<2 || cumulative.last()<=0 || !fix.accuracy.isFinite() || fix.accuracy !in 0.1f..35f)return null
  if(previous!=null&&fix.elapsedNanos<=previous.elapsedNanos)return previous
  val tolerance=(fix.accuracy*1.6+7).coerceIn(15.0,45.0)
  val age=previous?.let{((fix.elapsedNanos-it.elapsedNanos)/1e9).coerceIn(0.0,120.0)}?:0.0
  val speed=fix.speed?.takeIf{it.isFinite()&&it>=0}?.toDouble()?:20.0
  val low=previous?.let{(it.along-35).coerceAtLeast(0.0)}?:0.0
  val high=previous?.let{(it.along+max(120.0,age*max(speed+12,25.0)+70)).coerceAtMost(cumulative.last())}?:min(cumulative.last(),1500.0)
  val origin=RoutePoint(fix.lat,fix.lon)
  val lonScale=111195.0*cos(Math.toRadians(fix.lat))
  val heading=MotionPolicy.measuredBearing(fix)
  fun local(p:RoutePoint):Pair<Double,Double> = MotionPolicy.interpolateAngle(0.0,p.lon-origin.lon,1.0)*lonScale to (p.lat-origin.lat)*111195.0
  var best:RouteProgress?=null
  var score=Double.POSITIVE_INFINITY
  for(i in 0 until points.lastIndex){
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
   if(heading!=null&&length>5&&delta>100)continue
   // Prefer proximity and direction, then continuity at crossings.
   val candidateScore=error+delta/12.0+(previous?.let{abs(along-it.along)*0.025}?:along*0.003)
   if(candidateScore>=score)continue
   val p=RoutePoint(points[i].lat+(points[i+1].lat-points[i].lat)*fraction,MotionPolicy.interpolateAngle(points[i].lon,points[i+1].lon,fraction))
   val remainingFraction=(1-along/cumulative.last()).coerceIn(0.0,1.0)
   val timeFraction=times?.let{t->(1-(t[i]+(t[i+1]-t[i])*fraction-t.first())/(t.last()-t.first())).coerceIn(0.0,1.0)}?:remainingFraction
   best=RouteProgress(i,fraction,along,p,(route.metres*remainingFraction).roundToInt(),(route.seconds*timeFraction).roundToInt(),fix.elapsedNanos)
   score=candidateScore
  }
  val match=best?:return null
  // Small backwards GPS noise must not repaint the already travelled road.
  if(previous!=null&&match.along<previous.along)return previous.copy(elapsedNanos=fix.elapsedNanos)
  return match
 }
}
internal fun RoutePreview.remainingPoints(progress:RouteProgress?):List<RoutePoint>{
 if(progress==null)return points
 if(progress.segment !in 0 until points.lastIndex)return points
 if(progress.metres==0)return emptyList()
 return listOf(progress.point)+points.subList(progress.segment+1,points.size)
}
