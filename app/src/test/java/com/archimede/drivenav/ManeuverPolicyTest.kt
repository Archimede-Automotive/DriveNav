package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class ManeuverPolicyTest{
 private val c=doubleArrayOf(0.0,100.0,130.0,165.0,220.0,300.0)
 private val hints=listOf(RouteManeuver(1,3,ManeuverKind.ROUNDABOUT,2),RouteManeuver(4,4,ManeuverKind.LEFT))
 @Test fun approachingAndInsideRoundabout(){val a=ManeuverPolicy.next(hints,c,40.0)!!;assertEquals(60,a.metres);assertEquals(2,a.hint.exit);assertEquals(ManeuverKind.LEFT,a.next!!.kind);assertTrue(ManeuverPolicy.next(hints,c,140.0)!!.inside)}
 @Test fun switchesOnlyAfterExit(){assertEquals(ManeuverKind.ROUNDABOUT,ManeuverPolicy.next(hints,c,169.0)!!.hint.kind);assertEquals(ManeuverKind.LEFT,ManeuverPolicy.next(hints,c,175.0)!!.hint.kind);assertNull(ManeuverPolicy.next(hints,c,250.0))}
 @Test fun invalidHintIsNotInvented(){assertNull(ManeuverPolicy.next(listOf(RouteManeuver(1,2,ManeuverKind.ROUNDABOUT,-1)),c,0.0))}
 @Test fun adaptiveZoom(){val near=ManeuverPolicy.next(hints,c,95.0)!!;val far=near.copy(metres=600);assertEquals(16.0,ManeuverPolicy.zoom(16.0,far,12f),0.001);assertTrue(ManeuverPolicy.zoom(16.0,near,12f)>17.0);assertEquals(16.0,ManeuverPolicy.zoom(16.0,null,12f),0.001)}
 @Test fun straightThroughNeverBecomesAnUpcomingManeuverOrThenPrompt(){
  val straight=RouteManeuver(1,1,ManeuverKind.STRAIGHT)
  val real=RouteManeuver(3,3,ManeuverKind.RIGHT)
  val nextStraight=RouteManeuver(4,4,ManeuverKind.STRAIGHT)
  assertNull(ManeuverPolicy.next(listOf(straight),c,100.0))
  val a=ManeuverPolicy.next(listOf(straight,real,nextStraight),c,100.0)!!
  assertEquals(real,a.hint);assertEquals(65,a.metres);assertNull(a.next)
  val voice=VoiceGuidance().candidate(a.copy(metres=10,next=nextStraight),10f)!!
  assertEquals("Svolta a destra",voice.text)
  assertNull(VoiceGuidance().candidate(ManeuverAhead(straight,0,0,false),10f))
 }
}
