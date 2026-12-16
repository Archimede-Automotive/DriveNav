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
 @Test fun terminalRecoveryAfterOvershootNeedsThreeFreshSlowFixes(){
  val anchor=progress(fix(1_000_000_000L),0)
  val target=RoutePoint(44.00015,11.0)
  fun terminal(a:ArrivalEvidence,t:Long,lat:Double=44.00016)=a.observeTerminal(fix(t,lat),anchor,4,end,target,t)
  val a=terminal(ArrivalEvidence(),2_000_000_000L)
  assertFalse(a.confirmed);assertEquals(1,terminal(a,2_000_000_000L).count)
  val b=terminal(a,3_500_000_000L);assertFalse(b.confirmed)
  assertTrue(terminal(b,5_000_000_000L).confirmed)
 }
 @Test fun terminalRecoveryRejectsEarlierLegStaleAnchorAndDistantTarget(){
  val f=fix(5_000_000_000L)
  val anchor=progress(fix(1_000_000_000L),0)
  fun check(a:RouteProgress?,target:RoutePoint=end)=ArrivalEvidence().observeTerminal(f,a,4,end,target,f.elapsedNanos).count
  assertEquals(0,check(null));assertEquals(0,check(anchor.copy(segment=2)))
  assertEquals(0,check(anchor.copy(metres=100)));assertEquals(0,check(anchor.copy(elapsedNanos=-20_000_000_000L)))
  assertEquals(0,check(anchor,RoutePoint(44.001,11.0)))
 }
 @Test fun terminalRecoveryRejectsFastPassingAndPoorFix(){
  val anchor=progress(fix(1_000_000_000L),0)
  val f=fix(3_000_000_000L)
  fun check(x:GpsFix)=ArrivalEvidence().observeTerminal(x,anchor,4,end,end,x.elapsedNanos).count
  assertEquals(0,check(f.copy(speed=10f)));assertEquals(0,check(f.copy(accuracy=20f)))
  assertEquals(0,check(f.copy(lat=44.001)))
 }
 @Test fun continuousCountdown(){assertEquals(5000L,EndCountdown.remaining(6000,1000));assertEquals(3456L,EndCountdown.remaining(6000,2544));assertEquals(4,EndCountdown.seconds(3456));assertEquals(0L,EndCountdown.remaining(6000,7000))}
}
