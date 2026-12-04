package com.archimede.drivehome
import org.junit.Assert.*
import org.junit.Test
class BusinessSearchPolicyTest {
 @Test fun explicitAliasesOnly(){
  assertEquals(listOf("post office","ufficio postale"),CountrySearchPolicy.poiAlternatives("Poste Italiane"))
  assertEquals(listOf("ipercoop"),CountrySearchPolicy.poiAlternatives("COOP"))
  assertTrue(CountrySearchPolicy.poiAlternatives("Roma").isEmpty())
  assertTrue(CountrySearchPolicy.poiAlternatives("41037").isEmpty())
 }
}
