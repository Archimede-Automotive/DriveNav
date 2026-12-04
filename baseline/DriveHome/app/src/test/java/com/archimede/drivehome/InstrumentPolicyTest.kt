package com.archimede.drivehome

import org.junit.Assert.*
import org.junit.Test

class InstrumentPolicyTest {
 @Test fun convertsRealSpeed(){
  assertEquals(72,InstrumentPolicy.speedKmh(20f,100L,0.5f))
  assertEquals(0,InstrumentPolicy.speedKmh(0f,0L,0.1f))
  assertEquals(36,InstrumentPolicy.speedKmh(10f,4999L,null))
 }
 @Test fun rejectsMissingStaleAndInvalidSpeed(){
  assertNull(InstrumentPolicy.speedKmh(null,100L,null))
  assertNull(InstrumentPolicy.speedKmh(20f,5000L,0.5f))
  assertNull(InstrumentPolicy.speedKmh(20f,-1L,0.5f))
  assertNull(InstrumentPolicy.speedKmh(Float.NaN,100L,null))
  assertNull(InstrumentPolicy.speedKmh(Float.POSITIVE_INFINITY,100L,null))
  assertNull(InstrumentPolicy.speedKmh(-1f,100L,null))
  assertNull(InstrumentPolicy.speedKmh(101f,100L,null))
  assertNull(InstrumentPolicy.speedKmh(20f,100L,2.1f))
  assertNull(InstrumentPolicy.speedKmh(20f,100L,Float.NaN))
  assertNull(InstrumentPolicy.speedKmh(20f,100L,-1f))
 }
}
