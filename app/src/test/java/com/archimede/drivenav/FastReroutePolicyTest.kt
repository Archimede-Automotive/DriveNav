package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class FastReroutePolicyTest{
 @Test fun clearUrbanEvidenceRequiresPreciseGpsAndMotion(){
  assertEquals(35.0,FastReroutePolicy.clearSeparation(40,8f,true)!!,0.0)
  assertNull(FastReroutePolicy.clearSeparation(40,9f,true))
  assertNull(FastReroutePolicy.clearSeparation(40,4f,false))
  assertNull(FastReroutePolicy.clearSeparation(5,4f,true))
  assertEquals(55.0,FastReroutePolicy.clearSeparation(90,12f,true)!!,0.0)
 }
 @Test fun fastStillNeedsDistinctFixes(){
  val a=DeviationEvidence().observe(1000000000L,5f,true)
  val b=a.observe(2000000000L,5f,true)
  assertFalse(b.confirmed)
  assertTrue(b.observe(3500000000L,5f,true).confirmed)
  assertFalse(b.observe(3500000000L,5f,false).confirmed)
 }
 @Test fun headingRequiresReliableMotion(){
  val fix=GpsFix(44.0,10.0,5f,10f,1f,1000000000L,359.9f,10f)
  assertEquals(0,FastReroutePolicy.heading(fix))
  assertNull(FastReroutePolicy.heading(fix.copy(bearingAccuracy=60f)))
  assertNull(FastReroutePolicy.heading(fix.copy(speed=0f)))
 }
}
