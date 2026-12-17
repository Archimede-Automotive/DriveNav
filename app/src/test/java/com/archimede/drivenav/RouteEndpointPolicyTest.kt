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
 @Test fun destinationFeedbackRetainsEvidenceAcrossAttempts(){
  val rejected=RouteEndpointPolicy.assess(start,end,start,north(end,341.63))
  val accumulated=rejected.combine(RouteEndpointPolicy.Rejection())
  assertTrue(accumulated.destination)
  assertFalse(accumulated.start)
  assertTrue(RouteEndpointPolicy.failureMessage(accumulated,false)!!.contains("termina troppo lontano"))
  assertNull(RouteEndpointPolicy.failureMessage(accumulated,true))
 }
 @Test fun startAndCombinedRejectionsAreDistinct(){
  val a=RouteEndpointPolicy.assess(start,end,north(start,145.90),end)
  val b=RouteEndpointPolicy.assess(start,end,start,north(end,145.90))
  assertTrue(a.start);assertFalse(a.destination)
  assertTrue(RouteEndpointPolicy.failureMessage(a,false)!!.contains("inizia troppo lontano"))
  assertTrue(RouteEndpointPolicy.failureMessage(a.combine(b),false)!!.contains("Partenza o destinazione"))
 }
 @Test fun invalidGeometryDoesNotInventAccessRestriction(){
  val a=RouteEndpointPolicy.assess(start,end,start,end.copy(lat=Double.NaN))
  assertTrue(a.invalid);assertFalse(a.destination)
  assertTrue(RouteEndpointPolicy.failureMessage(a,false)!!.contains("Nessun itinerario"))
 }
}
