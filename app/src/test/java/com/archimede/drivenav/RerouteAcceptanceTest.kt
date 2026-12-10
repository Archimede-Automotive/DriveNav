package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class RerouteAcceptanceTest{
 @Test fun onlyFreshValidation(){
  assertTrue(RerouteAcceptance.fresh(1_000_000_000,2_000_000_000,2_500_000_000))
  assertFalse(RerouteAcceptance.fresh(1_000_000_000,3_000_000_000,3_000_000_000))
  assertFalse(RerouteAcceptance.fresh(1_000_000_000,1_000_000_000,4_000_000_001))
  assertFalse(RerouteAcceptance.fresh(2_000_000_000,1_000_000_000,3_000_000_000))
  assertFalse(RerouteAcceptance.fresh(1_000_000_000,null,2_000_000_000))
 }
}
