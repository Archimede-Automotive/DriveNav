package com.archimede.drivehome

import kotlin.math.roundToInt

internal object InstrumentPolicy {
 const val SPEED_MAX_AGE_MS=5_000L
 // Only a fresh measured speed. No distance-derived or extrapolated speed.
 fun speedKmh(speedMps:Float?,ageMs:Long,speedAccuracyMps:Float?):Int? {
  if(ageMs !in 0L until SPEED_MAX_AGE_MS || speedMps==null ||
   !speedMps.isFinite() || speedMps<0f || speedMps>100f)return null
  if(speedAccuracyMps!=null && (!speedAccuracyMps.isFinite() || speedAccuracyMps<0f || speedAccuracyMps>2f))return null
  return (speedMps*3.6f).roundToInt()
 }
}
