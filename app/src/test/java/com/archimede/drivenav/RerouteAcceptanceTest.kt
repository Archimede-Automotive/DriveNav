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
 @Test fun onlyNewFreshFixesWithinBoundedWindowAreRetried(){
  assertTrue(RerouteAcceptance.retry(1,100,1_000_000_000L,2_600_000_000L,2_700_000_000L,1_000_000_000L))
  assertTrue(RerouteAcceptance.retry(2,800,2_600_000_000L,3_000_000_000L,3_100_000_000L,null))
  assertFalse(RerouteAcceptance.retry(3,800,2_600_000_000L,3_000_000_000L,3_100_000_000L,null))
  assertFalse(RerouteAcceptance.retry(1,901,1_000_000_000L,2_600_000_000L,2_700_000_000L,null))
  assertFalse(RerouteAcceptance.retry(1,100,1_000_000_000L,1_000_000_000L,2_700_000_000L,null))
  assertFalse(RerouteAcceptance.retry(1,100,1_000_000_000L,2_600_000_000L,5_600_000_001L,null))
  assertFalse(RerouteAcceptance.retry(1,100,1_000_000_000L,2_000_000_000L,2_100_000_000L,1_000_000_000L))
 }
}
