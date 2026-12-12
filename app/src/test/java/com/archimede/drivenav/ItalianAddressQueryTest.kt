package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class ItalianAddressQueryTest{
 @Test fun copiedMapsAddressDoesNotRequireProvinceOrCap(){
  val a=ItalianAddressQuery.parse("Via J. F. Kennedy, 12, 46020 Pegognaga MN")!!
  assertEquals("12",a.civic);assertEquals("Pegognaga",a.locality);assertEquals("46020",a.postcode)
  assertEquals("via kennedy",a.streetTerm)
  assertTrue(a.expressions(true).contains("via kennedy 12 Pegognaga"))
  assertTrue(a.expressions(true).none{it.contains(" MN")})
 }
 @Test fun civicAndTownMustMatch(){
  val a=ItalianAddressQuery.parse("Via J. F. Kennedy, 12, 46020 Pegognaga MN")!!
  val item=CityResult("Via John Fitzgerald Kennedy 12","Pegognaga",44.99,10.86,"ADDRESS")
  assertNotNull(a.qualify(item,null,true))
  assertNull(a.qualify(item.copy(name="Via Kennedy 120"),null,true))
  assertNull(a.qualify(item.copy(context="Mantova"),null,true))
  assertNull(a.qualify(item.copy(context="Pegognaga, 46100"),null,true))
  assertNull(a.qualify(item.copy(context=""),null,true))
 }
 @Test fun unverifiedAndStreetFallbackAreExplicit(){
  val a=ItalianAddressQuery.parse("Via Kennedy 12, Pegognaga")!!
  val point=RoutePoint(44.99,10.86)
  val street=CityResult("Via J. F. Kennedy","",point.lat,point.lon,"STREET")
  val result=a.qualify(street,point,false)!!
  assertTrue(result.context.contains("Località da verificare"))
  assertTrue(result.context.contains("Civico 12 non trovato"))
  assertNull(a.qualify(street,point,true))
 }
 @Test fun googleSearchPathAndShortShare(){
  assertEquals(DestinationInput.Name("Via Roma 12"),DestinationParser.parse("https://www.google.com/maps/search/Via+Roma+12"))
  assertTrue(DestinationParser.parse("Luogo\nhttps://maps.app.goo.gl/Example123?g_st=ac") is DestinationInput.ShortLink)
  assertEquals(DestinationInput.Unsupported,DestinationParser.parse("https://evil.example/maps/search/Via+Roma"))
 }
}
