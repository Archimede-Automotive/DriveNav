package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class RouteAdoptionPolicyTest{
 private val car=RoutePoint(44.8871,11.0661)
 @Test fun onlyAfterRepeatedFailuresAndNearTheCar(){
  val near=RoutePoint(44.8876,11.0661)
  assertFalse(RouteAdoptionPolicy.adopt(1,car,near))
  assertTrue(RouteAdoptionPolicy.adopt(2,car,near))
  assertFalse(RouteAdoptionPolicy.adopt(2,car,RoutePoint(44.8901,11.0661)))
  assertFalse(RouteAdoptionPolicy.adopt(2,null,near))
 }
}
