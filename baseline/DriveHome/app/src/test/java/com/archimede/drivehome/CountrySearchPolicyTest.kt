package com.archimede.drivehome
import org.junit.Assert.*
import org.junit.Test
class CountrySearchPolicyTest {
 @Test fun exactNumbersAndSafeTokens(){
  assertEquals("\"via*\" \"roma*\" \"15\"",CountrySearchPolicy.expression("Via Roma 15"))
  assertEquals("\"41036\"",CountrySearchPolicy.expression("41036"))
  assertEquals("\"coop*\" \"or*\"",CountrySearchPolicy.expression("Coop OR"))
 }
 @Test fun nearbyAndCapital(){
  val origin=RoutePoint(44.0,11.0)
  assertTrue(CountrySearchPolicy.distance(origin,RoutePoint(44.01,11.0)) in 1100..1120)
  val a=LocalPlace("Coop","IT",origin,0,kind="POI",distanceMetres=10)
  val b=a.copy(point=RoutePoint(44.01,11.0),distanceMetres=1112)
  assertEquals(a,CountrySearchPolicy.merge(emptyList(),listOf(b,a),"Coop",origin).first())
 }
}
