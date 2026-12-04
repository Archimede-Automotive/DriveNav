package com.archimede.drivehome

internal object MotionPolicy {
 fun navigationZoom(speed:Float?,automatic:Boolean):Double {
  if(!automatic || speed==null || !speed.isFinite() || speed<0f)return 16.0
  return (17.0-speed.toDouble()/16.0).coerceIn(14.5,17.0)
 }
 // Never extrapolate beyond a received fix. Animation is deliberately bounded.
 fun duration(intervalMs:Long):Long=(intervalMs.coerceIn(250L,1000L)*3/4).coerceIn(180L,750L)
 fun interpolateAngle(from:Double,to:Double,fraction:Double):Double {
  val delta=((to-from+540.0)%360.0)-180.0
  return ((from+delta*fraction.coerceIn(0.0,1.0)+540.0)%360.0)-180.0
 }
 fun stationaryJitter(speed:Float,distance:Float,accuracy:Float):Boolean =
  speed.isFinite() && speed in 0f..0.8f && distance.isFinite() && distance>=0f && accuracy.isFinite() && accuracy>0f && distance<=accuracy.coerceIn(2f,8f)
 fun reliableBearing(speed:Float,accuracyDegrees:Float):Boolean =
  speed.isFinite() && speed>=3f && accuracyDegrees.isFinite() && accuracyDegrees in 0f..35f
 fun acceptSource(previousGoogle:Boolean,newGoogle:Boolean,previousAgeMs:Long,previousAccuracy:Float,newAccuracy:Float):Boolean =
  !previousGoogle || newGoogle || previousAgeMs !in 0L..4000L || newAccuracy<previousAccuracy*0.5f
}
