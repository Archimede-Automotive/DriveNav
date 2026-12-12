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
 @Test fun exactWordsAndModes(){
  assertEquals("Limite di velocità superato.",SpeedAlertPolicy.phrase(false))
  assertEquals("Verifica il limite di velocità.",SpeedAlertPolicy.phrase(true))
  assertTrue(SpeedAlertMode.BEEP.beep);assertFalse(SpeedAlertMode.BEEP.voice)
  assertTrue(SpeedAlertMode.BOTH.beep&&SpeedAlertMode.BOTH.voice)
  assertFalse(SpeedAlertMode.OFF.beep||SpeedAlertMode.OFF.voice)
 }
}
