package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class HomeRenderPolicyTest{
 @Test fun previewFrameBudgetPreservesMotionAndGestures(){
  assertEquals(12,HomeRenderPolicy.fps(false,false,false))
  assertEquals(24,HomeRenderPolicy.fps(true,false,false))
  assertEquals(24,HomeRenderPolicy.fps(false,true,false))
  assertEquals(30,HomeRenderPolicy.fps(false,false,true))
 }
 @Test fun sameCameraDoesNotRestartAnimationAndMovementAccumulates(){
  val old=HomeCameraTarget(RoutePoint(45.0,11.0),16.0,359.5,0.0)
  assertTrue(HomeRenderPolicy.cameraChanged(null,old))
  assertFalse(HomeRenderPolicy.cameraChanged(old,old))
  assertFalse(HomeRenderPolicy.cameraChanged(old,old.copy(point=RoutePoint(45.000005,11.0),bearing=0.5)))
  assertTrue(HomeRenderPolicy.cameraChanged(old,old.copy(point=RoutePoint(45.00003,11.0))))
  assertTrue(HomeRenderPolicy.cameraChanged(old,old.copy(zoom=16.1)))
  assertTrue(HomeRenderPolicy.cameraChanged(old,old.copy(topPadding=80.0)))
 }
 @Test fun roadLookupsThrottledOnlyWhenIdleAndInvalidatedOnChange(){
  val p=RoutePoint(45.0,11.0)
  assertFalse(HomeRenderPolicy.queryStreets(4000,1000,p,p,0.0,0.0,false,false))
  assertTrue(HomeRenderPolicy.queryStreets(13000,1000,p,p,0.0,0.0,false,false))
  assertTrue(HomeRenderPolicy.queryStreets(4000,1000,p,p,0.0,0.0,true,false))
  assertTrue(HomeRenderPolicy.queryStreets(4000,1000,RoutePoint(45.0002,11.0),p,0.0,0.0,false,false))
  assertTrue(HomeRenderPolicy.queryStreets(1001,1000,p,p,0.0,0.0,false,true))
 }
}
