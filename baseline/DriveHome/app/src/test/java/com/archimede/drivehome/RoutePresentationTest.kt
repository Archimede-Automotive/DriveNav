package com.archimede.drivehome

import org.junit.Assert.*
import org.junit.Test

class RoutePresentationTest {
 @Test fun boundsContainAllPoints() {
  val points=listOf(RoutePoint(44.0,11.0),RoutePoint(43.2,12.4),RoutePoint(41.9,12.5))
  val box=RoutePresentation.bounds(points)!!
  assertTrue(points.all{it.lat in box.south..box.north && it.lon in box.west..box.east})
 }
 @Test fun narrowRoutesGetPadding() {
  val box=RoutePresentation.bounds(listOf(RoutePoint(44.0,11.0),RoutePoint(44.0,11.00001)))!!
  assertTrue(box.north>box.south);assertTrue(box.east>box.west)
 }
 @Test fun onlyMatchingAdministrativeRecordsAreGrouped() {
  val city=LocalPlace("Roma","IT",RoutePoint(41.9,12.5),1000,"Lazio","PPLC",1,"A.B.C")
  val municipality=city.copy(kind="ADM3",id=2)
  val unrelated=city.copy(kind="PPL",id=3,adminKey="D.E.F")
  val unknown=municipality.copy(id=4,adminKey="")
  assertEquals(listOf(1L,3L,4L),RoutePresentation.distinctPlaces(listOf(city,municipality,unrelated,unknown)).map{it.id})
 }
 @Test fun staleOrInvalidFixCannotBeSaved() {
  val p=RoutePoint(44.0,11.0)
  assertEquals(p,RoutePresentation.freshPoint(p,1000,8f,true))
  assertNull(RoutePresentation.freshPoint(p,10001,8f,true))
  assertNull(RoutePresentation.freshPoint(p,1000,Float.NaN,true))
  assertNull(RoutePresentation.freshPoint(p,1000,101f,true))
  assertNull(RoutePresentation.freshPoint(p,1000,8f,false))
 }
}
