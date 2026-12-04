package com.archimede.drivehome
import org.junit.Assert.*
import org.junit.Test
class DestinationFilterTest {
 @Test fun categoriesAreSeparate(){
  assertTrue(DestinationFilter.CITIES.accepts("PPLC"))
  assertTrue(DestinationFilter.CITIES.accepts("PPL"))
  assertFalse(DestinationFilter.CITIES.accepts("POI"))
  assertTrue(DestinationFilter.ADDRESSES.accepts("ADDRESS"))
  assertTrue(DestinationFilter.ADDRESSES.accepts("STREET"))
  assertFalse(DestinationFilter.ADDRESSES.accepts("POI"))
  assertTrue(DestinationFilter.PLACES.accepts("POI"))
  assertFalse(DestinationFilter.PLACES.accepts("ADDRESS"))
  assertTrue(DestinationFilter.ALL.accepts("POI"))
 }
}
