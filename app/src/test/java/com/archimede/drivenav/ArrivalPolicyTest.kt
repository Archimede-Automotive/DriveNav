package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class ArrivalPolicyTest{
 private val end=RoutePoint(44.0,11.0)
 private fun fix(t:Long,lat:Double=44.00005,accuracy:Float=5f)=GpsFix(lat,11.0,accuracy,0f,0.5f,t)
 private fun progress(f:GpsFix,remaining:Int=8)=RouteProgress(4,0.9,100.0,RoutePoint(f.lat,11.0),remaining,1,f.elapsedNanos)
 private fun step(a:ArrivalEvidence,f:GpsFix,remaining:Int=8)=a.observe(f,progress(f,remaining),end,f.elapsedNanos)
 @Test fun requiresDistinctFixesOverThreeSeconds(){
  val x=fix(1_000_000_000L);val a=step(ArrivalEvidence(),x);assertFalse(step(a,x).confirmed)
  val b=step(a,fix(2_500_000_000L));assertFalse(b.confirmed)
  assertTrue(step(b,fix(4_000_000_000L)).confirmed)
 }
 @Test fun rejectsPassingNearEndpointEarlierInRoute(){assertEquals(0,step(ArrivalEvidence(),fix(1_000_000_000L),500).count)}
 @Test fun rejectsBadAccuracyAndRealDistance(){
  val f=fix(1_000_000_000L,accuracy=30f);assertEquals(0,step(ArrivalEvidence(),f).count)
  assertEquals(0,step(ArrivalEvidence(),fix(1_000_000_000L,44.001)).count)
 }
 @Test fun staleFixAndGapReset(){
  val f=fix(1_000_000_000L);assertEquals(0,ArrivalEvidence().observe(f,progress(f),end,5_000_000_000L).count)
  assertEquals(1,step(step(ArrivalEvidence(),f),fix(7_000_000_000L)).count)
 }
 @Test fun rejectsLargeCrossTrackError(){
  val f=fix(1_000_000_000L,44.0002)
  assertEquals(0,ArrivalEvidence().observe(f,progress(f).copy(point=end),end,f.elapsedNanos).count)
 }
 @Test fun continuousCountdown(){assertEquals(5000L,EndCountdown.remaining(6000,1000));assertEquals(3456L,EndCountdown.remaining(6000,2544));assertEquals(4,EndCountdown.seconds(3456));assertEquals(0L,EndCountdown.remaining(6000,7000))}
}
