package com.archimede.drivehome
import org.junit.Assert.*
import org.junit.Test
class OfflineMapTest {
 @Test fun tmsConversion(){assertEquals(1256,tmsRow(11,791))}
 @Test fun center(){assertEquals(MapPosition(2,2,2),mapPosition(0.0,0.0,2))}
 @Test fun bounds(){assertEquals(MapPosition(2,0,3),moveMap(MapPosition(2,0,3),-5,5))}
 @Test fun zoom(){assertEquals(MapPosition(3,5,5),zoomMap(MapPosition(2,2,2),3))}
}
