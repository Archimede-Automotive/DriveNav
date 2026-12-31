package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class HomeRenderPolicyTest{
 private val here=RoutePoint(44.8870,11.0650)
 private fun north(m:Double)=RoutePoint(here.lat+m/111_320.0,here.lon)

 @Test fun standingNoiseDoesNotRedraw(){
  val camera=CameraKey(here,16.0,90.0,0.0)
  assertTrue(HomeRenderPolicy.cameraChanged(null,camera,0f))
  assertFalse(HomeRenderPolicy.cameraChanged(camera,camera,0f))
  assertFalse(HomeRenderPolicy.cameraChanged(camera,camera.copy(point=north(4.0)),0f))
  assertTrue(HomeRenderPolicy.cameraChanged(camera,camera.copy(point=north(7.0)),0f))
  val marker=MarkerKey(here,null,1)
  assertFalse(HomeRenderPolicy.markerChanged(marker,marker.copy(point=north(4.0)),0f))
 }
 @Test fun realChangesRedraw(){
  val camera=CameraKey(here,16.0,359.0,0.0)
  assertTrue(HomeRenderPolicy.cameraChanged(camera,camera.copy(point=north(3.0)),10f))
  assertFalse(HomeRenderPolicy.cameraChanged(camera,camera.copy(bearing=1.0),10f))
  assertTrue(HomeRenderPolicy.cameraChanged(camera,camera.copy(bearing=3.0),10f))
  assertTrue(HomeRenderPolicy.cameraChanged(camera,camera.copy(zoom=16.2),10f))
  assertTrue(HomeRenderPolicy.cameraChanged(camera,camera.copy(bottomPadding=100.0),10f))
 }
 @Test fun gpsLossAndRecoveryAlwaysRedraw(){
  val marker=MarkerKey(here,90.0,1)
  assertTrue(HomeRenderPolicy.markerChanged(marker,MarkerKey(null,null,-1),null))
  assertTrue(HomeRenderPolicy.markerChanged(MarkerKey(null,null,-1),marker,0f))
  assertTrue(HomeRenderPolicy.markerChanged(marker,marker.copy(accuracyStep=3),0f))
 }
 @Test fun streetNamesAreNotReadAgainWhileStill(){
  val first=StreetKey(1000,here,90.0,-1,true,1)
  assertTrue(HomeRenderPolicy.queryStreets(null,1000,here,90.0,-1))
  assertFalse(HomeRenderPolicy.queryStreets(first,60_000,here,90.0,-1))
  assertFalse(HomeRenderPolicy.queryStreets(first,3000,north(100.0),90.0,-1))
  assertTrue(HomeRenderPolicy.queryStreets(first,7000,north(30.0),90.0,-1))
  assertTrue(HomeRenderPolicy.queryStreets(first,2000,here,90.0,4))
  assertTrue(HomeRenderPolicy.queryStreets(first.copy(found=false),7000,here,90.0,-1))
  assertFalse(HomeRenderPolicy.queryStreets(first.copy(found=false,attempts=3),7000,here,90.0,-1))
 }
}
