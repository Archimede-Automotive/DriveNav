package com.archimede.drivehome

import org.junit.Assert.*
import org.junit.Test

class LocationPolicyTest {
 @Test fun recentFixIsBounded() {
  assertTrue(LocationPolicy.usable(30_000,100f,true))
  assertFalse(LocationPolicy.usable(30_001,10f,true))
  assertFalse(LocationPolicy.usable(-1,10f,false))
  assertFalse(LocationPolicy.usable(1000,101f,true))
  assertTrue(LocationPolicy.usable(1000,101f,false))
  assertFalse(LocationPolicy.usable(1000,Float.NaN,false))
  assertFalse(LocationPolicy.usable(1000,0f,false))
 }
 @Test fun cameraMotionIsThrottled() {
  assertFalse(LocationPolicy.shouldMove(11f,2000))
  assertFalse(LocationPolicy.shouldMove(15f,1499))
  assertTrue(LocationPolicy.shouldMove(12f,1500))
 }
}
