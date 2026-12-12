package com.archimede.drivenav
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.cos
internal data class FreeDriveLimitSample(val fix:GpsFix,val limit:RoadLimit)
internal object FreeDriveLimitPolicy{
 /** Same conservative gate, with coordinate-free diagnostics for pre-IPC rejection. */
 fun rejectionReason(fix:GpsFix?,now:Long):String?{
  val f=fix?:return "GPS_MISSING"
  if(GpsPolicy.fresh(f,now)==null)return "GPS_INVALID_OR_STALE"
  if(now-f.elapsedNanos>1_500_000_000L)return "GPS_STALE"
  if(f.accuracy>12f)return "GPS_ACCURACY"
  if(f.bearing?.let{it.isFinite()&&it>=0f&&it<360f}!=true)return "GPS_BEARING"
  if(f.bearingAccuracy?.let{it.isFinite()&&it in 0f..25f}!=true)return "GPS_BEARING_ACCURACY"
  if(f.speed?.let{it.isFinite()&&it>=3f}!=true)return "GPS_SPEED"
  return null
 }
 fun eligible(fix:GpsFix?,now:Long):GpsFix?=fix?.takeIf{rejectionReason(it,now)==null}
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
