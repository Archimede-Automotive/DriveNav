package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class HomeLinkPolicyTest{
 @Test fun onlyPinnedDriveHomeIsAccepted(){
  val good={_:String->listOf(HomeLink.CLIENT_CERT)}
  assertTrue(HomeLinkPolicy.authorized(listOf("com.archimede.drivehome"),good))
  assertFalse(HomeLinkPolicy.authorized(listOf("com.example.other"),good))
  assertFalse(HomeLinkPolicy.authorized(listOf("com.archimede.drivehome")){listOf("00")})
  assertFalse(HomeLinkPolicy.authorized(listOf("com.archimede.drivehome")){emptyList()})
  assertFalse(HomeLinkPolicy.authorized(listOf("com.archimede.drivehome")){listOf(HomeLink.CLIENT_CERT,"00")})
  assertEquals(64,HomeLink.CLIENT_CERT.length)
 }
 @Test fun surfaceSizeIsBounded(){
  assertEquals(SurfaceSpec(700,360,160),HomeLinkPolicy.surface(700,360,160))
  assertNull(HomeLinkPolicy.surface(0,360,160))
  assertNull(HomeLinkPolicy.surface(2048,2048,160))
  assertNull(HomeLinkPolicy.surface(700,360,0))
 }
 @Test fun navigationStateNeverClaimsGuidanceWithoutFix(){
  assertEquals("IDLE",HomeLinkPolicy.navState(false,ProgressState.ON_ROUTE,false,false,true))
  assertEquals("WAITING_GPS",HomeLinkPolicy.navState(true,ProgressState.ON_ROUTE,false,false,false))
  assertEquals("REROUTING",HomeLinkPolicy.navState(true,ProgressState.OFF_ROUTE,true,false,true))
  assertEquals("OFF_ROUTE",HomeLinkPolicy.navState(true,ProgressState.OFF_ROUTE,false,false,true))
  assertEquals("NAVIGATING",HomeLinkPolicy.navState(true,ProgressState.ON_ROUTE,false,false,true))
  assertEquals("ARRIVED",HomeLinkPolicy.navState(false,ProgressState.WAITING,false,true,true))
 }
 @Test fun clientThemeWins(){
  assertTrue(HomeLinkPolicy.dark("night"){false})
  assertFalse(HomeLinkPolicy.dark("day"){true})
  assertTrue(HomeLinkPolicy.dark("auto"){true})
 }
}
