package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class RoutingGenerationPolicyTest{
 @Test fun legacyAndNewInitialRoutesRemainAvailable(){
  assertTrue(RoutingGenerationPolicy.compatible(false,null,"a"))
  assertTrue(RoutingGenerationPolicy.compatible(false,null,null))
 }
 @Test fun rerouteNeverChangesGenerationEvenWithoutRawTrack(){
  assertTrue(RoutingGenerationPolicy.compatible(true,null,null))
  assertTrue(RoutingGenerationPolicy.compatible(true,"a","a"))
  assertFalse(RoutingGenerationPolicy.compatible(true,"a","b"))
  assertFalse(RoutingGenerationPolicy.compatible(true,"a",null))
  assertFalse(RoutingGenerationPolicy.compatible(true,null,"a"))
 }
}
