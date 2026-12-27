package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class CompactCockpitPolicyTest{
 @Test fun compactPipReservesControlsAndScalesText(){
  val small=MiniCockpitPolicy.forWidth(120f)
  val large=MiniCockpitPolicy.forWidth(280f)
  assertTrue(small.controlBand>=34f)
  assertTrue(large.controlBand>small.controlBand)
  assertTrue(large.glyph>small.glyph)
  assertTrue(large.distance>=small.distance)
  assertTrue(small.glyph<120f/2)
  assertEquals(76f,MiniCockpitPolicy.forWidth(1000f).controlBand,0f)
  assertEquals(MiniCockpitPolicy.forWidth(160f),MiniCockpitPolicy.forWidth(Float.NaN))
 }
 @Test fun roundaboutDirectionsUseActualAngles(){
  assertEquals(270f,RoundaboutGlyphPolicy.angle(0f)!!,0f)
  assertEquals(0f,RoundaboutGlyphPolicy.angle(90f)!!,0f)
  assertEquals(180f,RoundaboutGlyphPolicy.angle(-90f)!!,0f)
  assertNull(RoundaboutGlyphPolicy.angle(Float.NaN))
  assertNull(RoundaboutGlyphPolicy.angle(Float.POSITIVE_INFINITY))
  assertEquals(-180f,RoundaboutGlyphPolicy.sweep(270f,false),0f)
  assertEquals(180f,RoundaboutGlyphPolicy.sweep(270f,true),0f)
  assertEquals(-90f,RoundaboutGlyphPolicy.sweep(0f,false),0f)
  assertEquals(270f,RoundaboutGlyphPolicy.sweep(0f,true),0f)
 }
}
