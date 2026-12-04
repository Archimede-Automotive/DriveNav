package com.archimede.drivehome
import org.junit.Test
import org.junit.Assert.*
class RoutingModelsTest {
 @Test fun diagnostics(){
  assertEquals(RouteFailure.INCOMPATIBLE_SEGMENT,RoutingModels.classify("lookup version mismatch (old rd5?) lookups.dat=10 E10_N45.rd5=11"))
  assertEquals(RouteFailure.CORRUPT_SEGMENT,RoutingModels.classify("top index checksum error"))
  assertEquals(RouteFailure.TIMEOUT,RoutingModels.classify("routing timeout after 30 seconds"))
  assertEquals(RouteFailure.NO_ROAD,RoutingModels.classify("from-position not mapped in existing datafile"))
  assertEquals(RouteFailure.ENGINE,RoutingModels.classify("unrecognized failure"))
 }

 @Test fun tiles(){assertEquals("E10_N40.rd5",RoutingModels.segment(RoutePoint(44.0,11.0)));assertEquals("W10_N30.rd5",RoutingModels.segment(RoutePoint(31.0,-7.0)));assertTrue(RoutingModels.segmentName("W10_N30.rd5"));assertFalse(RoutingModels.segmentName("../E10_N40.rd5"));assertFalse(RoutingModels.segmentName("E11_N40.rd5"))}
 @Test fun names(){assertEquals("fes",RoutingModels.normalized("Fès"));val row=listOf("1","Fès","Fes","","34.0","-5.0","P","PPLA","MA","","","","","","100000","","","","").joinToString("\t");assertEquals("Fès",RoutingModels.parsePlace(row,"MA")?.name);assertNull(RoutingModels.parsePlace(row,"IT"))}
}
