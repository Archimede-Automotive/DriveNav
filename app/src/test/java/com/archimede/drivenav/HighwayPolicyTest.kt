package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class HighwayPolicyTest{
 @Test fun directionalLimitsAndNoInventedDefaults(){
  assertEquals(RoadLimit(110,false),RoadIntelligence.limit("highway=motorway maxspeed=130 maxspeed:backward=110 reversedirection=yes"))
  assertEquals(RoadLimit(130,false),RoadIntelligence.limit("highway=motorway maxspeed=130 maxspeed:backward=110"))
  assertEquals(RoadLimit(50,true),RoadIntelligence.limit("maxspeed=50"))
  assertNull(RoadIntelligence.limit("highway=motorway"))
  assertNull(RoadIntelligence.limit("maxspeed=130 maxspeed:forward=unknown"))
 }
 @Test fun fastDeviationRequiresContinuousEvidence(){
  val a=DeviationEvidence().observe(1_000_000_000,8f,true).observe(2_000_000_000,8f,true)
  assertFalse(a.confirmed);assertTrue(a.observe(3_500_000_000,8f,true).confirmed)
  assertFalse(a.observe(3_500_000_000,8f,false).confirmed)
 }
 @Test fun highSpeedSkippedFixesAndOppositeRoad(){
  val route=RoutePreview((0..400).map{RoutePoint(44.0+it*.00015,11.0)},6670,220)
  val tracker=RouteProgressTracker(route)
  fun fix(i:Int,n:Long)=GpsFix(44.0+i*.00015,11.0,5f,32.5f,.5f,n,0f,5f)
  val first=tracker.match(fix(1,1_000_000_000),null)!!
  val second=tracker.match(fix(9,5_000_000_000),first)!!
  assertTrue(second.along>first.along+100)
  assertNull(tracker.match(fix(11,6_000_000_000).copy(bearing=180f),second))
  assertNull(tracker.match(fix(11,6_000_000_000).copy(lon=11.002),second))
 }
 @Test fun exitOnlyWhenUnique(){
  val p=RoutePoint(44.0,11.0)
  val a=ExitCandidate(p,"7","Centro")
  assertEquals(HighwayExit("7","Centro"),HighwayExitPolicy.resolve(p,listOf(a,a)))
  assertNull(HighwayExitPolicy.resolve(p,listOf(a,ExitCandidate(RoutePoint(44.00015,11.0),"8",null))))
 }
 @Test fun approximateWarningRequiresOptInAndDistinguishesLevel(){
  val l=RoadLimit(50,true)
  assertEquals(SpeedAdvisory.NONE,SpeedAdvisoryPolicy.classify(l,58,false))
  assertEquals(SpeedAdvisory.INDICATIVE,SpeedAdvisoryPolicy.classify(l,58,true))
  assertEquals(SpeedAdvisory.NONE,SpeedAdvisoryPolicy.classify(l,53,true))
  val w=SpeedWarning()
  assertFalse(w.observe(l,58,1_000_000_000,true))
  assertFalse(w.observe(l,58,4_000_000_000,true,false))
  assertTrue(w.observe(l,58,4_500_000_000,true,true))
  assertFalse(w.observe(l,58,5_000_000_000,true))
 }
 @Test fun onlyFreshMatchingFixCanShowRoadLimit(){
  val f=GpsFix(44.0,11.0,5f,20f,1f,1_000_000_000)
  assertTrue(SpeedAdvisoryPolicy.currentMatch(f,1_000_000_000,2_000_000_000))
  assertFalse(SpeedAdvisoryPolicy.currentMatch(f,900_000_000,2_000_000_000))
  assertFalse(SpeedAdvisoryPolicy.currentMatch(f,1_000_000_000,4_000_000_001))
  assertFalse(SpeedAdvisoryPolicy.currentMatch(f.copy(accuracy=26f),1_000_000_000,2_000_000_000))
 }
 @Test fun staleOrUncertainSpeedNotAdvisory(){
  val f=GpsFix(44.0,11.0,5f,20f,1f,1_000_000_000)
  assertEquals(72,SpeedAdvisoryPolicy.freshSpeed(f,2_000_000_000))
  assertNull(SpeedAdvisoryPolicy.freshSpeed(f,4_000_000_001))
  assertNull(SpeedAdvisoryPolicy.freshSpeed(f.copy(accuracy=13f),2_000_000_000))
 }
 @Test fun outOfOrderEvidenceCannotTriggerOrRepeatWarning(){
  val w=SpeedWarning();val l=RoadLimit(110,false)
  assertFalse(w.observe(l,117,1_000_000_000))
  assertFalse(w.observe(l,117,1_500_000_000))
  assertFalse(w.observe(l,117,1_200_000_000))
  assertFalse(w.observe(l,117,2_000_000_000))
  assertTrue(w.observe(l,117,3_000_000_000))
  assertFalse(w.observe(l,117,2_500_000_000))
  assertFalse(w.observe(l,117,4_000_000_000))
 }
 @Test fun failedVoiceSubmissionCanRetryOnFreshSample(){
  val w=SpeedWarning();val l=RoadLimit(110,false)
  assertFalse(w.observe(l,117,1_000_000_000))
  assertTrue(w.observe(l,117,4_000_000_000))
  w.retryUnspoken()
  assertFalse(w.observe(l,117,4_000_000_000))
  assertTrue(w.observe(l,117,5_000_000_000))
  assertFalse(w.observe(l,117,6_000_000_000))
 }
 @Test fun exactLimitSmallExcessTriggersAfterIndependentFixes(){
  val w=SpeedWarning();val l=RoadLimit(50,false)
  assertEquals(SpeedAdvisory.MAP_LIMIT,SpeedAdvisoryPolicy.classify(l,52,false))
  assertFalse(w.observe(l,52,1_000_000_000))
  assertFalse(w.observe(l,52,1_000_000_000))
  assertTrue(w.observe(l,52,2_000_000_000))
  assertFalse(w.observe(l,52,3_000_000_000))
  assertFalse(w.observe(l,50,4_000_000_000))
  assertFalse(w.observe(l,51,5_000_000_000))
  assertTrue(w.observe(l,51,6_000_000_000))
 }
 @Test fun warningDoesNotRepeatOrUseApproximateLimit(){
  val w=SpeedWarning();val l=RoadLimit(110,false)
  assertFalse(w.observe(l,117,1_000_000_000))
  assertFalse(w.observe(l,117,1_500_000_000))
  assertTrue(w.observe(l,117,2_000_000_000))
  assertFalse(w.observe(l,117,3_000_000_000))
  assertFalse(w.observe(RoadLimit(90,true),117,6_000_000_000))
 }
}
