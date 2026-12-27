package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class StreetNamePolicyTest{
 private val point=RoutePoint(44.8871,11.0661)
 private fun line(name:String,a:RoutePoint,b:RoutePoint)=NamedLine(name,listOf(a,b))
 private val eastWest=line("Via Est",RoutePoint(44.8871,11.0651),RoutePoint(44.8871,11.0671))
 private val northSouth=line("Via Nord",RoutePoint(44.8861,11.0661),RoutePoint(44.8881,11.0661))
 @Test fun choosesTheRoadAlongTheRoute(){
  assertEquals("Via Est",StreetNamePolicy.pick(point,90.0,listOf(northSouth,eastWest)))
  assertEquals("Via Nord",StreetNamePolicy.pick(point,180.0,listOf(northSouth,eastWest)))
 }
 @Test fun unsureMeansNoName(){
  assertNull(StreetNamePolicy.pick(RoutePoint(44.8874,11.0665),90.0,listOf(eastWest)))
  assertNull(StreetNamePolicy.pick(point,45.0,listOf(northSouth,eastWest)))
 }
}
