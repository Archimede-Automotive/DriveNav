package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class SmoothGuidanceTest{
 @Test fun followsCornerRatherThanChord(){
  val p=listOf(RoutePoint(44.0,11.0),RoutePoint(44.001,11.0),RoutePoint(44.001,11.001))
  val g=RouteGeometry(p);val s=g.sample(g.cumulative[1])!!
  assertEquals(p[1].lat,s.point.lat,1e-8);assertEquals(p[1].lon,s.point.lon,1e-8)
  assertEquals(1,s.segment);assertEquals(g.length,g.sample(g.length)!!.along,1e-8)
 }
 @Test fun guidanceSpeedAndDedup(){
  val h=RouteManeuver(2,2,ManeuverKind.RIGHT);val policy=VoiceGuidance()
  fun at(m:Int)=ManeuverAhead(h,m,0,false)
  assertNull(policy.candidate(at(300),5f))
  val early=policy.candidate(at(300),25f)!!
  assertEquals(1,early.stage);policy.mark(early);assertNull(policy.candidate(at(250),25f))
  val late=policy.candidate(at(50),25f)!!;assertEquals(2,late.stage);policy.mark(late);assertNull(policy.candidate(at(10),25f))
 }
 @Test fun noInventedExit(){
  val h=RouteManeuver(1,2,ManeuverKind.ROUNDABOUT)
  assertEquals("Segui la rotatoria",VoiceGuidance.phrase(h))
  assertEquals("Alla rotatoria, prendi la terza uscita",VoiceGuidance.phrase(h.copy(exit=3)))
  assertNotNull(ManeuverPolicy.next(listOf(h),doubleArrayOf(0.0,20.0,50.0),10.0))
 }
}
