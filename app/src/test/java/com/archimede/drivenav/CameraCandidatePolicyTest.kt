package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class CameraCandidatePolicyTest{
 @Test fun boundedTypes(){
  val decoded=CameraCandidatePolicy.decode(longArrayOf(1,2,3),doubleArrayOf(44.0,44.0,44.0),doubleArrayOf(11.0,11.0,11.0),arrayOf("fixed","average","red_light"))
  assertEquals(listOf(CameraCandidateKind.FIXED,CameraCandidateKind.AVERAGE,CameraCandidateKind.RED_LIGHT),decoded.map{it.kind})
  assertTrue(CameraCandidatePolicy.decode(longArrayOf(1),doubleArrayOf(44.0),doubleArrayOf(11.0),arrayOf("unknown")).isEmpty())
  assertTrue(CameraCandidatePolicy.decode(longArrayOf(1,1),doubleArrayOf(44.0,44.0),doubleArrayOf(11.0,11.0),arrayOf("fixed","fixed")).isEmpty())
  assertTrue(CameraCandidatePolicy.decode(longArrayOf(1),doubleArrayOf(Double.NaN),doubleArrayOf(11.0),arrayOf("fixed")).isEmpty())
 }
 @Test fun signalNamespace(){
  assertEquals(CameraCandidateKind.SIGNAL,CameraCandidatePolicy.decode(longArrayOf(-10),doubleArrayOf(44.0),doubleArrayOf(11.0),arrayOf("signal")).single().kind)
  assertTrue(CameraCandidatePolicy.decode(longArrayOf(10),doubleArrayOf(44.0),doubleArrayOf(11.0),arrayOf("signal")).isEmpty())
  assertTrue(CameraCandidatePolicy.decode(longArrayOf(-10),doubleArrayOf(44.0),doubleArrayOf(11.0),arrayOf("fixed")).isEmpty())
 }
 @Test fun expiryAndJump(){
  val f=GpsFix(44.0,11.0,5f,10f,0.5f,10_000_000_000L)
  assertTrue(CameraCandidatePolicy.retain(f,f,10_100_000_000L))
  assertFalse(CameraCandidatePolicy.retain(f,f,15_000_000_000L))
  assertFalse(CameraCandidatePolicy.retain(f,f.copy(lat=45.0),10_100_000_000L))
 }

 @Test fun movingViewportCoveredByPrefetch(){
  val original=MapViewport(44.0,11.0,44.01,11.01)
  val query=original.expanded()
  assertTrue(query.valid())
  assertTrue(query.covers(original))
  assertTrue(query.covers(MapViewport(44.001,11.001,44.011,11.011)))
  assertFalse(query.covers(MapViewport(44.02,11.0,44.03,11.01)))
  assertFalse(query.covers(null))
  assertTrue(query.contains(CameraCandidate(1,44.005,11.005,CameraCandidateKind.FIXED)))
 }
 @Test fun prefetchRespectsBounds(){
  val nearEdge=MapViewport(84.0,179.0,85.0,180.0)
  assertTrue(nearEdge.expanded().valid())
  assertTrue(nearEdge.expanded().covers(nearEdge))
  val max=MapViewport(0.0,0.0,2.0,2.0)
  assertTrue(max.expanded().valid())
  assertTrue(max.expanded().covers(max))
  val invalid=MapViewport(0.0,179.0,1.0,-179.0)
  assertFalse(invalid.expanded().valid())
 }
}
