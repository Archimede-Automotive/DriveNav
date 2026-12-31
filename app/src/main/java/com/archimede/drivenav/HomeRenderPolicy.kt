package com.archimede.drivenav

import kotlin.math.*

internal data class CameraKey(val point:RoutePoint,val zoom:Double,val bearing:Double,val bottomPadding:Double)
internal data class MarkerKey(val point:RoutePoint?,val bearing:Double?,val accuracyStep:Int)
internal data class StreetKey(val atMs:Long,val point:RoutePoint,val heading:Double?,val hint:Int,val found:Boolean,val attempts:Int)

/** Decides when the Home preview really has something new to draw. Every comparison is
 * against the last value actually applied, so slow drift still accumulates into an update. */
internal object HomeRenderPolicy{
 const val MAX_FPS=20
 private const val MOVING_M=2.0
 private const val STANDING_M=6.0
 private const val TURN_DEGREES=3.0
 private const val STREET_MIN_MS=5000L
 private const val STREET_MOVE_M=25.0
 private const val STREET_TURN_DEGREES=30.0
 private const val STREET_ATTEMPTS=3

 fun metres(a:RoutePoint,b:RoutePoint):Double{
  val x=(b.lon-a.lon)*cos(Math.toRadians((a.lat+b.lat)/2))
  val y=b.lat-a.lat
  return sqrt(x*x+y*y)*111_320.0
 }
 fun degrees(a:Double,b:Double):Double{val d=abs(a-b)%360.0;return if(d>180)360-d else d}
 /** GNSS noise while standing must not keep the renderer awake. */
 private fun threshold(speed:Float?)=if(speed!=null&&speed<1f)STANDING_M else MOVING_M
 fun accuracyStep(accuracy:Float?):Int=if(accuracy==null||!accuracy.isFinite())-1 else ceil(accuracy/10.0).toInt()

 fun markerChanged(old:MarkerKey?,new:MarkerKey,speed:Float?):Boolean{
  if(old==null)return true
  if((old.point==null)!=(new.point==null)||(old.bearing==null)!=(new.bearing==null)||old.accuracyStep!=new.accuracyStep)return true
  if(old.point!=null&&new.point!=null&&metres(old.point,new.point)>=threshold(speed))return true
  return old.bearing!=null&&new.bearing!=null&&degrees(old.bearing,new.bearing)>=TURN_DEGREES
 }
 fun cameraChanged(old:CameraKey?,new:CameraKey,speed:Float?):Boolean=old==null||
  old.bottomPadding!=new.bottomPadding||abs(old.zoom-new.zoom)>=0.1||
  degrees(old.bearing,new.bearing)>=TURN_DEGREES||metres(old.point,new.point)>=threshold(speed)

 /** Reading road names walks every loaded street geometry: only on real movement, a new
  * manoeuvre, or a few retries while tiles are still arriving. */
 fun queryStreets(last:StreetKey?,now:Long,point:RoutePoint,heading:Double?,hint:Int):Boolean{
  if(last==null||last.hint!=hint)return true
  if(now-last.atMs<STREET_MIN_MS)return false
  if(metres(last.point,point)>=STREET_MOVE_M)return true
  if(heading!=null&&(last.heading==null||degrees(last.heading,heading)>=STREET_TURN_DEGREES))return true
  return !last.found&&last.attempts<STREET_ATTEMPTS
 }
}
