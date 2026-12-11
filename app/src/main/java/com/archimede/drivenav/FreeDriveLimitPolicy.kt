package com.archimede.drivenav
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.cos
internal data class FreeDriveLimitSample(val fix:GpsFix,val limit:RoadLimit)
internal object FreeDriveLimitPolicy{
 fun eligible(fix:GpsFix?,now:Long):GpsFix?{
  val f=GpsPolicy.fresh(fix,now)?:return null
  return f.takeIf{now-it.elapsedNanos<=1_500_000_000L&&it.accuracy<=12f&&
   it.bearing?.let{b->b.isFinite()&&b>=0f&&b<360f}==true&&
   it.bearingAccuracy?.let{a->a.isFinite()&&a in 0f..25f}==true&&
   it.speed?.let{s->s.isFinite()&&s>=3f}==true}
 }
 fun fromOrigin(kmh:Int,origin:String?):RoadLimit?{
  if(kmh !in 5..150)return null
  return when(origin){
   "EXPLICIT_OSM"->RoadLimit(kmh,false)
   "ENCODED_IMPLICIT","LEGACY_NUMERIC"->RoadLimit(kmh,true)
   else->null
  }
 }
 fun current(sample:FreeDriveLimitSample?,latest:GpsFix?,now:Long):FreeDriveLimitSample?{
  val old=sample?.fix?:return null
  val f=eligible(latest,now)?:return null
  if(eligible(old,now)==null||f.elapsedNanos-old.elapsedNanos !in 0L..1_000_000_000L)return null
  val dx=(f.lon-old.lon)*111195.0*cos(Math.toRadians(f.lat))
  val dy=(f.lat-old.lat)*111195.0
  val a=f.bearing?.toDouble()?:return null
  val b=old.bearing?.toDouble()?:return null
  if(hypot(dx,dy)>20.0||abs(((a-b+540)%360)-180)>15.0)return null
  return sample
 }
}
