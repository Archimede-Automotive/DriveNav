package com.archimede.drivenav

import kotlin.math.*

internal data class ArrivalNotice(val title:String,val destination:String,val untilMillis:Long)
internal object EndCountdown{
 const val DURATION=5000L
 fun remaining(deadline:Long,now:Long)=(deadline-now).coerceIn(0L,DURATION)
 fun seconds(remaining:Long)=((remaining.coerceIn(0L,DURATION)+999L)/1000L).toInt()
}
internal object ArrivalPolicy{
 /** Permit a recent anchor on a short final approach, even when the final
  * segment consists of several tiny edges. Use along-route distance, not
  * straight-line proximity (a loop may pass near the destination earlier). */
 fun terminalAnchor(progress:RouteProgress?,geometry:RouteGeometry):Boolean{
  if(progress==null||progress.segment !in 0 until geometry.cumulative.lastIndex||!progress.along.isFinite())return false
  val remaining=geometry.length-progress.along
  return remaining in 0.0..25.0&&progress.metres in 0..25
 }
 fun distance(a:RoutePoint,b:RoutePoint):Double{
  val y=(b.lat-a.lat)*111195.0
  val x=MotionPolicy.interpolateAngle(0.0,b.lon-a.lon,1.0)*111195.0*cos(Math.toRadians((a.lat+b.lat)/2))
  return hypot(x,y)
 }
}
/** Confirm only with distinct fresh, accurate raw fixes and progress at the end of the actual route. */
internal data class ArrivalEvidence(val first:Long=0,val last:Long=0,val count:Int=0,val nearest:Double=Double.POSITIVE_INFINITY){
 val confirmed:Boolean get()=count>=3 && last-first>=3_000_000_000L
 fun observe(fix:GpsFix,progress:RouteProgress,end:RoutePoint,now:Long):ArrivalEvidence{
  val raw=RoutePoint(fix.lat,fix.lon)
  val d=ArrivalPolicy.distance(raw,end)
  val cross=ArrivalPolicy.distance(raw,progress.point)
  if(GpsPolicy.fresh(fix,now)==null || now-fix.elapsedNanos>3_000_000_000L || fix.accuracy>20f ||
   progress.elapsedNanos!=fix.elapsedNanos || progress.metres !in 0..25 || !d.isFinite() || d>30 || !cross.isFinite() || cross>12)return ArrivalEvidence()
  return record(fix.elapsedNanos,d)
 }
 /** A narrowly scoped terminal recovery, NOT a new route match. A real recent
  * match on the final segment is mandatory, then three fresh low-speed fixes
  * near both the snapped endpoint and the requested destination. A pass nearby
  * earlier in the route, stale progress or a distant entrance cannot qualify. */
 fun observeTerminal(fix:GpsFix,anchor:RouteProgress?,lastSegment:Int,end:RoutePoint,target:RoutePoint,now:Long):ArrivalEvidence{
  return observeTerminalApproach(fix,anchor,anchor?.segment==lastSegment,end,target,now)
 }
 fun observeTerminalApproach(fix:GpsFix,anchor:RouteProgress?,terminal:Boolean,end:RoutePoint,target:RoutePoint,now:Long):ArrivalEvidence{
  val raw=RoutePoint(fix.lat,fix.lon)
  val d=ArrivalPolicy.distance(raw,end)
  val targetDistance=ArrivalPolicy.distance(raw,target)
  val speed=fix.speed
  if(anchor==null||!terminal||anchor.metres !in 0..25||
   fix.elapsedNanos-anchor.elapsedNanos !in 1L..10_000_000_000L||
   GpsPolicy.fresh(fix,now)==null||now-fix.elapsedNanos>3_000_000_000L||
   fix.accuracy>15f||speed==null||!speed.isFinite()||speed !in 0f..2.5f||
   !d.isFinite()||d>25||!targetDistance.isFinite()||targetDistance>30)return ArrivalEvidence()
  return record(fix.elapsedNanos,d)
 }
 private fun record(elapsed:Long,d:Double):ArrivalEvidence{
  if(elapsed<=last)return this
  if(count==0||elapsed-last>4_000_000_000L||d>nearest+12)return ArrivalEvidence(elapsed,elapsed,1,d)
  return copy(last=elapsed,count=count+1,nearest=min(nearest,d))
 }
}
