package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test

class RouteEndpointPolicyTest {
 private val start=RoutePoint(43.716,10.401)
 private val end=RoutePoint(43.843,10.504)
 private fun north(p:RoutePoint,metres:Double)=p.copy(lat=p.lat+metres/111195.0)
 @Test fun nearbyEndpointsAccepted(){
  assertTrue(RouteEndpointPolicy.accepts(start,end,north(start,31.55),north(end,50.25)))
 }
 @Test fun distantDestinationRejectedForBothObjectives(){
  assertFalse(RouteEndpointPolicy.accepts(start,end,north(start,31.55),north(end,341.63)))
 }
 @Test fun farStartAndNonFiniteRejected(){
  assertFalse(RouteEndpointPolicy.accepts(start,end,north(start,101.0),end))
  assertFalse(RouteEndpointPolicy.accepts(start,end,start,end.copy(lat=Double.NaN)))
 }
 @Test fun boundaryNotRelaxed(){
  assertTrue(RouteEndpointPolicy.accepts(start,end,start,north(end,99.9)))
  assertFalse(RouteEndpointPolicy.accepts(start,end,start,north(end,100.1)))
 }
}
