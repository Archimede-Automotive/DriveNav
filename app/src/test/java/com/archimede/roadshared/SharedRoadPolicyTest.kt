package com.archimede.roadshared
import org.junit.Assert.*
import org.junit.Test
class SharedRoadPolicyTest{
 @Test fun staleOrOtherFixCannotBeUsed(){
  val wall=10000000000L
  assertEquals(70,SharedRoadPolicy.freshLimit(70,1000,1100,wall-100,wall-1000,1200,wall,1000))
  assertNull(SharedRoadPolicy.freshLimit(70,1000,1100,wall-100,wall-1000,4600,wall,1000))
  assertNull(SharedRoadPolicy.freshLimit(70,1000,1100,wall-100,wall-1000,1200,wall,999))
  assertNull(SharedRoadPolicy.freshLimit(70,1000,1100,wall-100,wall-91L*86400000L,1200,wall,1000))
 }
 @Test fun noCoordinatesInStatistics(){
  val s=SharedRoadStats().add(70,70,false,false).add(50,90,false,false).add(null,null,false,false).add(70,null,true,false)
  assertEquals(1,s.agree);assertEquals(1,s.differ);assertEquals(1,s.unknown);assertEquals(1,s.reader)
 }

 @Test fun boundedUnknownReasons(){
  val stats=SharedRoadStats().addReason("AMBIGUOUS").addReason("AMBIGUOUS").addReason("untrusted")
  assertEquals(2,stats.reasons["AMBIGUOUS"])
  assertEquals(1,stats.reasons["OTHER"])
  assertFalse(stats.reasonSummary().contains("untrusted"))
  val gps=stats.addReason("GPS_ACCURACY").addReason("GPS_SPEED")
  assertEquals(1,gps.reasons["GPS_ACCURACY"])
  assertEquals(1,gps.reasons["GPS_SPEED"])
  assertEquals(stats.unknown,gps.unknown)
 }
}
