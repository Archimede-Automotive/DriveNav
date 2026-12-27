package com.archimede.drivenav
import org.junit.Test
import org.junit.Assert.*
class RouteChoicesTest{
 private fun route(m:Int,s:Int,n:Double,paid:Boolean=false,complete:Boolean=true)=RouteCandidate(RoutePreview(listOf(RoutePoint(44.0,11.0),RoutePoint(44.0+n,11.1),RoutePoint(44.2,11.2)),m,s),paid,complete,"test")
 @Test fun optimal(){val a=route(1000,60,.1);assertEquals(listOf("Ottimale"),RouteChoices.select(listOf(a,a.copy(origin="distance"))).map{it.label})}
 @Test fun twoUsefulChoices(){val a=route(2000,60,.1);val b=route(1000,80,.11);val pointless=route(2500,100,.12,true);assertEquals(listOf("Più veloce","Più breve"),RouteChoices.select(listOf(a,b,pointless)).map{it.label})}
 @Test fun paidComparison(){val a=route(2000,60,.1,true);val b=route(1000,80,.11,true);val c=route(3000,120,.12);assertEquals(3,RouteChoices.select(listOf(a,b,c)).size)}
 @Test fun partialIsNotOptimal(){assertEquals("Percorso disponibile",RouteChoices.select(listOf(route(1000,60,.1)),true).single().label)}
 @Test fun sameRoadWithDifferentVertexSampling(){
  val a=RouteCandidate(RoutePreview(listOf(RoutePoint(44.0,11.0),RoutePoint(44.002,11.0)),222,60),false,true,"time")
  val b=a.copy(preview=RoutePreview(listOf(RoutePoint(44.0,11.0),RoutePoint(44.001,11.0),RoutePoint(44.002,11.0)),221,61),origin="distance")
  assertTrue(RouteChoices.sameItinerary(a,b))
  assertEquals(listOf("Ottimale"),RouteChoices.select(listOf(a,b)).map{it.label})
  assertFalse(RouteChoices.sameItinerary(a,b.copy(paid=true)))
  val detour=b.copy(preview=RoutePreview(listOf(RoutePoint(44.0,11.0),RoutePoint(44.001,11.00004),RoutePoint(44.002,11.0)),221,61))
  assertFalse(RouteChoices.sameItinerary(a,detour))
  assertFalse(RouteChoices.sameItinerary(a,b.copy(preview=b.preview.copy(points=b.preview.points.reversed()))))
 }
 @Test fun retainsDistinctAlternativesWhenFastestAndShortestCoincide(){
  val best=route(1000,60,.1);val b=route(1100,65,.11);val c=route(1300,70,.12);val d=route(1500,80,.13)
  val result=RouteChoices.select(listOf(d,b,b.copy(origin="distance"),c,best))
  assertEquals(listOf("Ottimale","Alternativa","Alternativa"),result.map{it.label})
  assertEquals(listOf(best,b,c),result.map{it.route})
 }
 @Test fun alternativeCanReplaceEarlierWinner(){
  val initial=route(2000,90,.1);val shortest=route(1000,100,.11);val discovered=route(1500,60,.12)
  val result=RouteChoices.select(listOf(initial,shortest,discovered))
  assertEquals(listOf(discovered,shortest,initial),result.map{it.route})
 }
 @Test fun noUnknownZero(){assertEquals("Pedaggi non verificati",RouteChoices.tollLabel(route(1000,60,.1,false,false)))}
}
