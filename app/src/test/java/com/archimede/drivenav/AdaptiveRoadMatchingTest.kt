package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class AdaptiveRoadMatchingTest {
 private fun fix(lat:Double,lon:Double,t:Long,bearing:Float?=null,accuracy:Float=4f)=
  GpsFix(lat,lon,accuracy,10f,.5f,t*1_000_000_000L,bearing,if(bearing!=null)5f else null)
 private val curve=RoutePreview(listOf(RoutePoint(44.0,11.0),RoutePoint(44.0003,11.0),RoutePoint(44.0003,11.0005)),74,20,listOf(0f,10f,20f))
 @Test fun followsSequenceOnRuralBend(){
  val fixes=listOf(fix(44.00005,11.0,1,0f),fix(44.00017,11.0,2,0f),fix(44.0003,11.00010,3,90f))
  val p=AdaptiveRoadMatching.recover(curve,fixes,3_000_000_000L)
  assertNotNull(p);assertTrue(p!!.along>30.0)
 }
 @Test fun recoversAtBendWhenInstantHeadingDisagrees(){
  val bent=RoutePreview(listOf(RoutePoint(44.0,11.0),RoutePoint(44.0003,11.0),RoutePoint(44.00027,11.0003)),58,12,listOf(0f,6f,12f))
  val fixes=listOf(fix(44.00007,11.0,1,0f),fix(44.00020,11.0,2,0f),fix(44.00028,11.0,3,100f))
  assertNotNull(AdaptiveRoadMatching.recover(bent,fixes,3_000_000_000L))
 }
 @Test fun distantParallelRoadNotAccepted(){
  val fixes=listOf(fix(44.00005,11.0006,1),fix(44.00017,11.0006,2),fix(44.00028,11.0006,3))
  assertNull(AdaptiveRoadMatching.recover(curve,fixes,3_000_000_000L))
 }
 @Test fun staleStationaryAndReverseReject(){
  val same=(1L..3L).map{fix(44.00015,11.0,it,0f)}
  assertNull(AdaptiveRoadMatching.recover(curve,same,3_000_000_000L))
  val reverse=listOf(fix(44.00025,11.0,1,180f),fix(44.00015,11.0,2,180f),fix(44.00005,11.0,3,180f))
  assertNull(AdaptiveRoadMatching.recover(curve,reverse,3_000_000_000L))
  assertNull(AdaptiveRoadMatching.recover(curve,reverse,7_000_000_000L))
 }
 @Test fun historyClearsOnLossAndGap(){
  val w=RoadFixWindow();val a=fix(44.0,11.0,1);val b=fix(44.0001,11.0,2)
  w.offer(a,a.elapsedNanos);w.offer(b,b.elapsedNanos)
  assertEquals(2,w.snapshot(b,b.elapsedNanos).size)
  w.offer(null,3_000_000_000L)
  assertEquals(1,w.snapshot(b,b.elapsedNanos).size)
  val c=fix(44.0002,11.0,7);w.offer(b,b.elapsedNanos);w.offer(c,c.elapsedNanos)
  assertEquals(1,w.snapshot(c,c.elapsedNanos).size)
 }
}
