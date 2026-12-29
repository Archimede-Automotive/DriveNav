package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class StopsAndSharingTest {
 private val route=listOf(RoutePoint(45.0,11.0),RoutePoint(45.1,11.0))
 private fun place(name:String,lat:Double,lon:Double=11.0)=CityResult(name,"",lat,lon,"POI")
 @Test fun placesAlongTheRouteAreOrderedAndFarOnesDropped(){
  val found=AlongRoute.order(route,listOf(place("b",45.08),place("far",45.05,11.02),place("a",45.02)))
  assertEquals(listOf("a","b"),found.map{it.name})
 }
 @Test fun wazeLinksAreReadOffline(){
  val a=DestinationParser.parse("https://waze.com/ul?ll=45.4642,9.19&navigate=yes") as DestinationInput.Point
  assertEquals(45.4642,a.lat,1e-6);assertEquals(9.19,a.lon,1e-6)
  assertTrue(DestinationParser.parse("https://www.waze.com/live-map/directions?to=ll.44.88%2C11.06") is DestinationInput.Point)
  assertEquals(DestinationInput.Unsupported,DestinationParser.parse("https://waze.com/ul?navigate=yes"))
 }
 @Test fun freeDriveAlertsOnlyPointsStraightAheadWhileMoving(){
  val at=RoutePoint(45.0,11.0)
  val north=listOf(CameraCandidate(1,45.002,11.0,CameraCandidateKind.FIXED))
  assertEquals(1L,CameraAlertPolicy.aheadByHeading(at,0f,15f,north)!!.id)
  assertNull(CameraAlertPolicy.aheadByHeading(at,180f,15f,north))
  assertNull(CameraAlertPolicy.aheadByHeading(at,0f,1f,north))
 }
}
