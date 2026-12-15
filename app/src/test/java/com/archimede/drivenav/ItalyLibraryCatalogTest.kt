package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class ItalyLibraryCatalogTest{
 @Test fun pinnedPartsAndManifest(){
  val c=ItalyLibraryCatalog
  assertEquals(2,c.parts.size)
  assertEquals(2698769303L,c.totalBytes)
  assertEquals(2,c.parts.map{it.sha256}.distinct().size)
  assertTrue((c.parts+listOf(c.manifest)).all{it.url.startsWith(ReleaseRedirectPolicy.PREFIX+"data-IT-47306287174/")})
  assertTrue(c.parts.all{it.bytes<2L*1024*1024*1024})
 }
}
