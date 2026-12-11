package com.archimede.drivenav

import kotlin.math.*

/** Bounded, volatile fix window; owned by the journey controller on Main. */
internal class RoadFixWindow {
 private val fixes=ArrayList<GpsFix>(8)
 fun clear()=fixes.clear()
 fun offer(fix:GpsFix?,now:Long){
  if(GpsPolicy.fresh(fix,now)==null||fix==null||fix.accuracy>25f||now-fix.elapsedNanos>3_000_000_000L){clear();return}
  val last=fixes.lastOrNull()
  if(last!=null&&fix.elapsedNanos<=last.elapsedNanos)return
  if(last!=null&&(fix.elapsedNanos-last.elapsedNanos>3_500_000_000L||
   RouteGeometry.distance(RoutePoint(last.lat,last.lon),RoutePoint(fix.lat,fix.lon))>
    70.0*(fix.elapsedNanos-last.elapsedNanos)/1e9+last.accuracy+fix.accuracy))clear()
  fixes.add(fix)
  while(fixes.size>8||fix.elapsedNanos-fixes.first().elapsedNanos>10_000_000_000L)fixes.removeAt(0)
 }
 fun snapshot(latest:GpsFix,now:Long):List<GpsFix>{
  if(GpsPolicy.fresh(latest,now)==null||now-latest.elapsedNanos>3_000_000_000L||latest.accuracy>25f)return emptyList()
  val list=fixes.filter{it.elapsedNanos<latest.elapsedNanos&&latest.elapsedNanos-it.elapsedNanos<=10_000_000_000L}+latest
  return list.takeLast(6)
 }
}

/** HMM-style bounded candidate beam on an itinerary actually returned by the offline
 * router. Not a general graph matcher; no access/turn restrictions are inferred here.
 * Used only for recovery when ordinary matching fails. Distances are never widened. */
internal object AdaptiveRoadMatching {
 private data class Candidate(val progress:RouteProgress,val emission:Double)
 private data class State(val candidate:Candidate,val cost:Double,val firstAlong:Double,val motion:Double)
 fun recover(route:RoutePreview,fixes:List<GpsFix>,now:Long):RouteProgress?{
  if(route.points.size<2||fixes.size !in 3..6)return null
  val last=fixes.last()
  if(GpsPolicy.fresh(last,now)==null||now-last.elapsedNanos>3_000_000_000L)return null
  if(fixes.any{GpsPolicy.fresh(it,it.elapsedNanos)==null||it.accuracy>25f})return null
  if(fixes.zipWithNext().any{(a,b)->b.elapsedNanos-a.elapsedNanos !in 1L..3_500_000_000L})return null
  if(last.elapsedNanos-fixes.first().elapsedNanos>10_000_000_000L)return null
  val geometry=RouteGeometry(route.points)
  if(geometry.length<=0)return null
  val cumulative=geometry.cumulative
  val times=route.nodeTimes.takeIf{t->t.size==route.points.size&&t.all{it.isFinite()}&&t.last()>t.first()&&t.zipWithNext().all{(a,b)->b>=a}}
  fun candidates(fix:GpsFix):List<Candidate>?{
   val origin=RoutePoint(fix.lat,fix.lon)
   val lonScale=111195.0*cos(Math.toRadians(fix.lat))
   val tol=(fix.accuracy*1.25+5).coerceIn(10.0,28.0)
   val heading=MotionPolicy.measuredBearing(fix)
   fun local(p:RoutePoint)=MotionPolicy.interpolateAngle(0.0,p.lon-origin.lon,1.0)*lonScale to (p.lat-origin.lat)*111195.0
   fun delta(a:RoutePoint,b:RoutePoint)=heading?.let{abs(MotionPolicy.interpolateAngle(0.0,RouteGeometry.bearing(a,b)-it,1.0))}?:0.0
   val out=ArrayList<Candidate>()
   for(i in 0 until route.points.lastIndex){
    if(cumulative[i]>1500.0)break
    val a=route.points[i];val b=route.points[i+1]
    val length=cumulative[i+1]-cumulative[i]
    if(length<0.01)continue
    val (ax,ay)=local(a);val (bx,by)=local(b);val dx=bx-ax;val dy=by-ay
    val denom=dx*dx+dy*dy
    if(denom<=0.0001)continue
    val f=(-(ax*dx+ay*dy)/denom).coerceIn(0.0,1.0)
    val along=cumulative[i]+f*length
    if(along>1500.0)continue
    val error=hypot(ax+f*dx,ay+f*dy)
    if(error>tol)continue
    // At a genuine bend, the measured course may already align with the adjacent
    // route segment. Only allow this near the shared vertex, never on a straight.
    var angle=delta(a,b)
    if(heading!=null&&angle>100){
     val nearby=min(8.0,fix.accuracy.toDouble())
     if(f*length<=nearby&&i>0)angle=min(angle,delta(route.points[i-1],a)+20)
     if((1-f)*length<=nearby&&i+2<route.points.size)angle=min(angle,delta(b,route.points[i+2])+20)
    }
    if(angle>100)continue
    val point=RoutePoint(a.lat+(b.lat-a.lat)*f,MotionPolicy.interpolateAngle(a.lon,b.lon,f))
    val remain=(1-along/geometry.length).coerceIn(0.0,1.0)
    val time=times?.let{(1-(it[i]+(it[i+1]-it[i])*f-it.first())/(it.last()-it.first())).coerceIn(0.0,1.0)}?:remain
    val progress=RouteProgress(i,f,along,point,(route.metres*remain).roundToInt(),(route.seconds*time).roundToInt(),fix.elapsedNanos)
    out.add(Candidate(progress,(error/max(4.0,fix.accuracy.toDouble())).pow(2)+(angle/60).pow(2)))
    if(out.size>32)return null // fail closed; never drop competing hypotheses
   }
   return out
  }
  // Suffixes allow fixes before the freshly calculated itinerary starts.
  for(start in 0..fixes.size-3){
   val window=fixes.subList(start,fixes.size)
   val first=window.first()
   var beam=(candidates(first)?:return null).map{State(it,it.emission,it.progress.along,0.0)}
   for((a,b) in window.zipWithNext()){
    if(beam.isEmpty())break
    val step=RouteGeometry.distance(RoutePoint(a.lat,a.lon),RoutePoint(b.lat,b.lon))
    val dt=(b.elapsedNanos-a.elapsedNanos)/1e9
    if(step>70*dt+a.accuracy+b.accuracy)return null
    val tolerance=max(12.0,1.5*(a.accuracy+b.accuracy)+0.4*step)
    val next=candidates(b)?:return null
    beam=next.mapNotNull{c->
     beam.mapNotNull{s->
      val advance=c.progress.along-s.candidate.progress.along
      if(advance < -min(5.0,b.accuracy.toDouble())||abs(advance-step)>tolerance)null
      else State(c,s.cost+c.emission+((advance-step)/tolerance).pow(2),s.firstAlong,s.motion+step)
     }.minByOrNull{it.cost}
    }
   }
   val sorted=beam.sortedBy{it.cost}
   val best=sorted.firstOrNull()?:continue
   val progress=best.candidate.progress
   val movement=progress.along-best.firstAlong
   val minMotion=max(8.0,first.accuracy.toDouble()+last.accuracy)
   if(movement<minMotion||best.motion<minMotion)continue
   if(sorted.drop(1).any{abs(it.candidate.progress.along-progress.along)>max(15.0,last.accuracy*2.0)&&it.cost-best.cost<2.0})return null
   return progress
  }
  return null
 }
}
