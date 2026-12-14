package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class OfflineAreaCatalogTest{
 @Test fun geographicSelectionDoesNotDependOnPosition(){
  assertEquals("IT-52",OfflineAreaCatalog.search("Toscana").single().id)
  assertEquals("IT-45",OfflineAreaCatalog.search("Emilia-Romagna").single().id)
  assertEquals("MA",OfflineAreaCatalog.search("Marocco").single().id)
  assertEquals("MA",OfflineAreaCatalog.search("ma").first{it.id=="MA"}.id)
 }
 @Test fun unavailablePacksAreNotInvented(){
  assertTrue(OfflineAreaCatalog.forArea("IT-52").isEmpty())
  assertTrue(OfflineAreaCatalog.forArea("MA").isEmpty())
  val world=OfflineAreaCatalog.forArea("WORLD").single()
  assertEquals(OfflinePackKind.CAMERAS,world.kind)
  assertEquals(9554246L,world.source.bytes)
  val signals=OfflineAreaCatalog.forArea("IT-NORD-EST").single()
  assertEquals(OfflinePackKind.SIGNALS,signals.kind)
  assertEquals(226134L,signals.source.bytes)
  assertEquals("42f3826bfab57658bf50338aedcb24cae7d8ded4f981068c177e8225dfa2a158",signals.source.sha256)
  assertTrue(signals.source.url.startsWith("https://drive.usercontent.google.com/download?"))
  assertEquals(OfflineAreaCatalog.northEast,OfflineAreaCatalog.search("Nord-Est").single())
  assertEquals(OfflineAreaCatalog.areas.size,OfflineAreaCatalog.areas.map{it.id}.distinct().size)
 }
}
