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
  assertEquals(OfflineAreaCatalog.areas.size,OfflineAreaCatalog.areas.map{it.id}.distinct().size)
 }
}
