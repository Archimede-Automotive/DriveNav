package com.archimede.drivenav

import kotlin.math.*

internal data class ArrivalNotice(val title:String,val destination:String,val untilMillis:Long)
internal object EndCountdown{
 const val DURATION=5000L
 fun remaining(deadline:Long,now:Long)=(deadline-now).coerceIn(0L,DURATION)
 fun seconds(remaining:Long)=((remaining.coerceIn(0L,DURATION)+999L)/1000L).toInt()
}
internal object ArrivalPolicy{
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
  if(fix.elapsedNanos<=last)return this
  if(count==0||fix.elapsedNanos-last>4_000_000_000L||d>nearest+12)return ArrivalEvidence(fix.elapsedNanos,fix.elapsedNanos,1,d)
  return copy(last=fix.elapsedNanos,count=count+1,nearest=min(nearest,d))
 }
}
