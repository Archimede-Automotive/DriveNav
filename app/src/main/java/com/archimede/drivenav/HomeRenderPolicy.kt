package com.archimede.drivenav

import kotlin.math.abs

internal data class HomeMarkerTarget(val point:RoutePoint,val direction:Double?,val accuracy:Float)
internal data class HomeCameraTarget(val point:RoutePoint,val zoom:Double,val bearing:Double,val topPadding:Double)

/** Minimap-only rendering budget; does not affect journey, GPS or protocol heartbeat. */
internal object HomeRenderPolicy {
 const val IDLE_FPS=12
 const val MOVING_FPS=24
 const val GESTURE_FPS=30
 fun fps(following:Boolean,moving:Boolean,gesturing:Boolean)=when{
  gesturing->GESTURE_FPS
  following||moving->MOVING_FPS
  else->IDLE_FPS
 }
 private fun angleDiff(a:Double,b:Double)=abs(((b-a+540.0)%360.0)-180.0)
 fun cameraChanged(old:HomeCameraTarget?,next:HomeCameraTarget):Boolean =
  old==null || RouteGeometry.distance(old.point,next.point)>=1.5 ||
   abs(old.zoom-next.zoom)>=0.02 || angleDiff(old.bearing,next.bearing)>=2 ||
   old.topPadding!=next.topPadding
 fun queryStreets(now:Long,last:Long,point:RoutePoint,previous:RoutePoint?,
                  heading:Double?,previousHeading:Double?,following:Boolean,changed:Boolean):Boolean{
  if(last<=0||now<last||previous==null||changed)return true
  val moved=RouteGeometry.distance(previous,point)>=10.0
  val turned=if(heading==null||previousHeading==null) heading!=previousHeading
   else angleDiff(previousHeading,heading)>=15.0
  return now-last >= (if(following||moved||turned)3000L else 12000L)
 }
}
