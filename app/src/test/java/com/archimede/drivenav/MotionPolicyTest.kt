package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class MotionPolicyTest {
 @Test fun navigationZoomIsBounded() {
  assertEquals(16.0,MotionPolicy.navigationZoom(30f,false),0.0001)
  assertEquals(16.0,MotionPolicy.navigationZoom(null,true),0.0001)
  assertEquals(17.0,MotionPolicy.navigationZoom(0f,true),0.0001)
  assertEquals(16.0,MotionPolicy.navigationZoom(16f,true),0.0001)
  assertEquals(14.5,MotionPolicy.navigationZoom(90f,true),0.0001)
 }
 @Test fun motionBounded() {
  assertEquals(750L,MotionPolicy.duration(9000))
  assertEquals(187L,MotionPolicy.duration(10))
  assertEquals(450L,MotionPolicy.duration(600))
  assertEquals(-180.0,MotionPolicy.interpolateAngle(179.0,-179.0,0.5),0.0001)
  assertEquals(10.0,MotionPolicy.interpolateAngle(350.0,10.0,2.0),0.0001)
 }
 @Test fun jitterAndBearing() {
  assertTrue(MotionPolicy.stationaryJitter(0.1f,2f,3f))
  assertFalse(MotionPolicy.stationaryJitter(8f,2f,3f))
  assertFalse(MotionPolicy.stationaryJitter(0.1f,12f,100f))
  assertTrue(MotionPolicy.reliableBearing(3f,20f))
  assertFalse(MotionPolicy.reliableBearing(0.1f,20f))
  assertFalse(MotionPolicy.reliableBearing(10f,40f))
 }
 @Test fun directionUsesOnlyReliableGnss() {
  val fix=GpsFix(44.0,11.0,5f,10f,0.5f,1L,359f,10f)
  assertEquals(359.0,MotionPolicy.measuredBearing(fix)!!,0.0001)
  assertNull(MotionPolicy.measuredBearing(fix.copy(bearing=null)))
  assertNull(MotionPolicy.measuredBearing(fix.copy(bearingAccuracy=50f)))
  assertNull(MotionPolicy.measuredBearing(fix.copy(speed=0.1f)))
  assertNull(MotionPolicy.measuredBearing(fix.copy(bearing=Float.NaN)))
 }
 @Test fun fallback() {
  assertFalse(MotionPolicy.acceptSource(true,false,1000,5f,5f))
  assertTrue(MotionPolicy.acceptSource(true,false,5000,5f,5f))
  assertTrue(MotionPolicy.acceptSource(true,false,1000,10f,3f))
  assertTrue(MotionPolicy.acceptSource(false,true,1000,5f,5f))
 }
}
