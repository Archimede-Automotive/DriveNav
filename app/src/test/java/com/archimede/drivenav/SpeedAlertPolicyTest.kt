package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class SpeedAlertPolicyTest{
 @Test fun defaultsAndMigration(){
  assertEquals(SpeedAlertMode.BEEP,SpeedAlertPolicy.mode(null,null))
  assertEquals(SpeedAlertMode.BEEP,SpeedAlertPolicy.mode(null,true))
  assertEquals(SpeedAlertMode.OFF,SpeedAlertPolicy.mode(null,false))
  assertEquals(SpeedAlertMode.VOICE,SpeedAlertPolicy.mode("VOICE",false))
 }
 @Test fun indicativeAlertAt54Not65WithTwoFreshFixes(){
  val w=SpeedWarning();val l=RoadLimit(50,true)
  assertFalse(w.observe(l,53,1_000_000_000,true))
  assertFalse(w.observe(l,54,2_000_000_000,true))
  assertFalse(w.observe(l,54,2_000_000_000,true))
  assertFalse(w.observe(l,54,2_500_000_000,true))
  assertTrue(w.observe(l,54,3_000_000_000,true))
  assertFalse(w.observe(l,60,4_000_000_000,true))
 }
 @Test fun busyOrFailedAudioRetriesOnlyOnFreshEvidence(){
  val w=SpeedWarning();val l=RoadLimit(50,true)
  assertFalse(w.observe(l,54,1_000_000_000,true,false))
  assertFalse(w.observe(l,54,2_000_000_000,true,false))
  assertTrue(w.observe(l,54,2_500_000_000,true,true))
  w.retryUnspoken()
  assertFalse(w.observe(l,54,2_500_000_000,true,true))
  assertTrue(w.observe(l,54,3_000_000_000,true,true))
  assertFalse(w.observe(l,54,4_000_000_000,true,true))
 }
 @Test fun invalidSpeedGapAndLimitChangeResetEvidence(){
  val w=SpeedWarning();val l=RoadLimit(50,true)
  assertFalse(w.observe(l,54,1_000_000_000,true))
  assertFalse(w.observe(l,null,2_000_000_000,true))
  assertFalse(w.observe(l,54,3_000_000_000,true))
  assertFalse(w.observe(l,54,7_000_000_001,true))
  assertFalse(w.observe(RoadLimit(60,true),64,8_000_000_001,true))
  assertTrue(w.observe(RoadLimit(60,true),64,9_000_000_001,true))
 }
 @Test fun exactWordsAndModes(){
  assertEquals("Limite di velocità superato.",SpeedAlertPolicy.phrase(false))
  assertEquals("Verifica il limite di velocità.",SpeedAlertPolicy.phrase(true))
  assertTrue(SpeedAlertMode.BEEP.beep);assertFalse(SpeedAlertMode.BEEP.voice)
  assertTrue(SpeedAlertMode.BOTH.beep&&SpeedAlertMode.BOTH.voice)
  assertFalse(SpeedAlertMode.OFF.beep||SpeedAlertMode.OFF.voice)
 }
}
