package com.archimede.drivenav

import kotlin.math.roundToInt

internal data class GpsFix(val lat:Double,val lon:Double,val accuracy:Float,val speed:Float?,val speedAccuracy:Float?,val elapsedNanos:Long,val bearing:Float?=null,val bearingAccuracy:Float?=null)
internal object GpsPolicy {
 fun fresh(fix:GpsFix?,nowNanos:Long):GpsFix?=fix?.takeIf{
  it.lat.isFinite() && it.lat in -90.0..90.0 && it.lon.isFinite() && it.lon in -180.0..180.0 &&
   it.accuracy.isFinite() && it.accuracy in 0.1f..100f &&
   it.elapsedNanos>0 && nowNanos>=it.elapsedNanos && nowNanos-it.elapsedNanos<=10_000_000_000L
 }
 fun accept(previous:GpsFix?,candidate:GpsFix,nowNanos:Long):Boolean{
  if(fresh(candidate,nowNanos)==null)return false
  if(previous!=null&&candidate.elapsedNanos<=previous.elapsedNanos)return false
  val current=fresh(previous,nowNanos)
  if(current!=null&&nowNanos-current.elapsedNanos<3_000_000_000L&&candidate.accuracy>maxOf(35f,current.accuracy*3))return false
  return true
 }
 fun kmh(fix:GpsFix?):Int?{
  val speed=fix?.speed ?: return null
  val accuracy=fix.speedAccuracy
  if(!speed.isFinite() || speed !in 0f..100f || accuracy==null || !accuracy.isFinite() || accuracy !in 0f..3f)return null
  return (speed*3.6f).roundToInt()
 }
}
