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
 @Test fun dateAliasesAndNaturalAddressFindRealIndexedSpelling(){
  for(query in listOf("VIA IV NOVEMBRE 12 soliera","Via IV Novembre 12, Soliera","Via 4 Novembre 12, Soliera","Via Quattro Novembre 12, Soliera")){
   val a=ItalianAddressQuery.parse(query)!!
   assertEquals("12",a.civic)
   assertEquals("soliera",SearchPolicy.normalize(a.locality))
   assertTrue(a.expressions(true,false).any{SearchPolicy.normalize(it)=="via quattro novembre 12 soliera"})
   val item=CityResult("Via Quattro Novembre 12","Soliera",44.7,10.9,"ADDRESS")
   assertNotNull(a.qualify(item,null,true))
   assertNull(a.qualify(item.copy(name="Via Quattro Novembre 13"),null,true))
   assertNull(a.qualify(item.copy(context="Carpi"),null,true))
  }
 }
 @Test fun punctuationMatrixPreservesStreetCivicAndTown(){
  val forms=listOf(
   "%s 12 Soliera","%s 12, Soliera","%s, 12 Soliera","%s, 12, Soliera",
   "%s,12,Soliera","%s,12 Soliera","%s, 12 41019 Soliera MO",
   "%s 12, 41019 Soliera MO","%s, 12, 41019 Soliera MO")
  for(street in listOf("Via IV Novembre","Via 4 Novembre","Via Quattro Novembre"))
   for(form in forms){
    val query=form.format(street)
    val a=ItalianAddressQuery.parse(query)!!
    assertEquals(query,"12",a.civic)
    assertEquals(query,"soliera",SearchPolicy.normalize(a.locality))
    assertEquals(query,"via 4 novembre",a.streetTerm)
    assertTrue(query,a.expressions(true,false).any{SearchPolicy.normalize(it)=="via quattro novembre 12 soliera"})
    assertNotNull(query,a.qualify(CityResult("Via Quattro Novembre 12","Soliera",44.7,10.9,"ADDRESS"),null,true))
    assertNull(query,a.qualify(CityResult("Via Quattro Novembre 13","Soliera",44.7,10.9,"ADDRESS"),null,true))
   }
 }
 @Test fun splitCivicDoesNotConsumePostalCodeOrDate(){
  val a=ItalianAddressQuery.parse("Via XXV Aprile, 7/B San Possidonio")!!
  assertEquals("7/b",a.civic);assertEquals("San Possidonio",a.locality)
  assertEquals("via 25 aprile",a.streetTerm)
  val b=ItalianAddressQuery.parse("Via Roma, 41019 Soliera MO")!!
  assertNull(b.civic);assertEquals("41019",b.postcode);assertEquals("Soliera",b.locality)
  val c=ItalianAddressQuery.parse("Via Roma, 12 41019 Soliera MO")!!
  assertEquals("12",c.civic);assertEquals("41019",c.postcode)
 }
 @Test fun streetOnlyWithOrWithoutComma(){
  for(query in listOf("via IV Novembre, Soliera","via IV Novembre Soliera")){
   val a=ItalianAddressQuery.parse(query)!!
   assertNull(a.civic)
   assertTrue(a.expressions(true).isEmpty())
   assertNotNull(a.qualify(CityResult("Via 4 Novembre","Soliera",44.7,10.9,"STREET"),null,false))
   assertNotNull(a.qualify(CityResult("Via Quattro Novembre 12","Soliera",44.7,10.9,"ADDRESS"),null,false))
  }
 }
 @Test fun dayAliasesAreGeneralButDoNotAlterOtherNames(){
  val a=ItalianAddressQuery.parse("Via XXV Aprile 7, San Possidonio")!!
  assertEquals("via 25 aprile",a.streetTerm)
  assertTrue(a.expressions(true,false).contains("via venticinque aprile 7 San Possidonio"))
  assertEquals("via vittorio emanuele ii",ItalianAddressQuery.parse("Via Vittorio Emanuele II 12, Soliera")!!.streetTerm)
  assertFalse(a.expressions(true,false).contains("via 25 aprile 7"))
 }
 @Test fun naturalAddressWithPostalCode(){
  val a=ItalianAddressQuery.parse("Via Roma 12 41019 Soliera MO")!!
  assertEquals("12",a.civic);assertEquals("41019",a.postcode);assertEquals("Soliera",a.locality)
 }
 @Test fun googleSearchPathAndShortShare(){
  assertEquals(DestinationInput.Name("Via Roma 12"),DestinationParser.parse("https://www.google.com/maps/search/Via+Roma+12"))
  assertTrue(DestinationParser.parse("Luogo\nhttps://maps.app.goo.gl/Example123?g_st=ac") is DestinationInput.ShortLink)
  assertEquals(DestinationInput.Unsupported,DestinationParser.parse("https://evil.example/maps/search/Via+Roma"))
 }
}
