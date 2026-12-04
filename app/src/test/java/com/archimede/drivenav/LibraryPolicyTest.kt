package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class LibraryPolicyTest {
 @Test fun recognizesFormats(){
  assertTrue(LibraryPolicy.candidate("maps","Italia.PMTILES"))
  assertTrue(LibraryPolicy.candidate("routing","E10_N40.rd5"))
  assertTrue(LibraryPolicy.candidate("cities","IT.zip"))
  assertTrue(LibraryPolicy.candidate("search","IT-NORTH.sqlite.gz"))
  assertFalse(LibraryPolicy.candidate("maps","italy.osm.pbf"))
  assertFalse(LibraryPolicy.candidate("routing","random.rd5"))
  assertFalse(LibraryPolicy.candidate("voices","test.mp3"))
  assertFalse(LibraryPolicy.candidate("maps",".gitkeep"))
 }
}
