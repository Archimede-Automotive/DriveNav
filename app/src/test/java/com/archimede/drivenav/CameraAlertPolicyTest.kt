package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class CameraAlertPolicyTest {
 private val route=listOf(RoutePoint(45.0,11.0),RoutePoint(45.01,11.0))
 private fun camera(id:Long,lat:Double,lon:Double=11.0,kind:CameraCandidateKind=CameraCandidateKind.FIXED)=CameraCandidate(id,lat,lon,kind)
 @Test fun announcesNearestPointOnTheRouteAhead(){
  val found=CameraAlertPolicy.ahead(route,0.0,listOf(camera(2,45.004),camera(1,45.002)),500.0)!!
  assertEquals(1L,found.id);assertEquals(222,found.metres)
 }
 @Test fun ignoresPassedFarSideRoadSignalAndAlreadyAlerted(){
  assertNull(CameraAlertPolicy.ahead(route,300.0,listOf(camera(1,45.002)),500.0))
  assertNull(CameraAlertPolicy.ahead(route,0.0,listOf(camera(1,45.009)),500.0))
  assertNull(CameraAlertPolicy.ahead(route,0.0,listOf(camera(1,45.002,11.001)),500.0))
  assertNull(CameraAlertPolicy.ahead(route,0.0,listOf(camera(1,45.002,kind=CameraCandidateKind.SIGNAL)),500.0))
  assertNull(CameraAlertPolicy.ahead(route,0.0,listOf(camera(1,45.002)),500.0,setOf(1L)))
 }
 @Test fun radiusGrowsWithSpeedAndSoundModes(){
  assertEquals(300.0,CameraAlertPolicy.radius(null),0.0)
  assertEquals(450.0,CameraAlertPolicy.radius(30f),0.0)
  assertEquals(600.0,CameraAlertPolicy.radius(60f),0.0)
  assertTrue(NavSound.CAMERAS.cameras);assertFalse(NavSound.CAMERAS.guidance);assertFalse(NavSound.MUTE.cameras)
  assertEquals("Possibile autovelox tra 200 metri.",CameraAlertPolicy.phrase(CameraAhead(1,CameraCandidateKind.FIXED,222)))
 }
}
