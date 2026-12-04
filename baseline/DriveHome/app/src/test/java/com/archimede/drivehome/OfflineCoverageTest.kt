package com.archimede.drivehome
import org.junit.Assert.*
import org.junit.Test
class OfflineCoverageTest {
 private val a=MapBounds.checked(6.0,36.0,19.0,48.0)!!
 private val b=MapBounds.checked(-13.0,27.0,-1.0,36.0)!!
 @Test fun eitherArchiveCanCoverViewport(){
  assertFalse(OfflineCoverage.outsideKnownBounds(listOf(a,b),44.0,11.0))
  assertFalse(OfflineCoverage.outsideKnownBounds(listOf(a,b),33.0,-7.0))
  assertTrue(OfflineCoverage.outsideKnownBounds(listOf(a,b),42.0,0.0))
 }
 @Test fun unknownIsNotProvenOutside(){
  assertFalse(OfflineCoverage.outsideKnownBounds(listOf(a,null),33.0,-7.0))
  assertFalse(OfflineCoverage.outsideKnownBounds(emptyList(),33.0,-7.0))
 }
 @Test fun boundsValidationAndDateline(){
  assertNull(MapBounds.parse("0,0,0,0"))
  assertNull(MapBounds.parse("NaN,0,1,1"))
  assertEquals(a,MapBounds.parse("6,36,19,48"))
  val wrap=MapBounds.checked(170.0,-10.0,-170.0,10.0)!!
  assertTrue(wrap.contains(0.0,179.0))
  assertTrue(wrap.contains(0.0,-179.0))
  assertFalse(wrap.contains(0.0,0.0))
 }
}
