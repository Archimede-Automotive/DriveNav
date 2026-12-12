package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class RouteTollEvidenceTest{
 private fun row(m:Int,way:String,node:String="")=listOf("100","200","0",m.toString(),"1000","0","0","0","0",way,node,"0","0").joinToString("\t")
 @Test fun ordinaryRoadsAreNotPaid(){
  val r=RouteTollEvidence.evaluate(listOf(row(600,"highway=primary"),row(400,"highway=secondary")),1000)
  assertFalse(r.paid);assertTrue(r.complete);assertFalse(r.unresolvedCharge)
 }
 @Test fun isolatedBoothIsNotConfirmedPaidOrFree(){
  val r=RouteTollEvidence.evaluate(listOf(row(1000,"highway=primary","barrier=toll_booth")),1000)
  assertFalse(r.paid);assertFalse(r.complete);assertTrue(r.unresolvedCharge)
 }
 @Test fun realPaidMotorwayAndOtherRoad(){
  for(h in listOf("motorway","primary","motorway_link")){
   val r=RouteTollEvidence.evaluate(listOf(row(1000,"highway=$h toll=yes")),1000)
   assertTrue(r.paid);assertTrue(r.complete)
  }
 }
 @Test fun specificMotorcarExemptionTakesPrecedence(){
  val r=RouteTollEvidence.evaluate(listOf(row(1000,"highway=primary toll=yes toll:motorcar=no")),1000)
  assertFalse(r.paid);assertTrue(r.complete)
 }
 @Test fun noUnknownZero(){
  for(s in listOf("direct_segment=1","highway=unknown toll=yes","highway=primary toll=unknown","highway=primary toll=yes toll=no","route=ferry toll=yes")){
   val r=RouteTollEvidence.evaluate(listOf(row(1000,s)),1000)
   assertFalse(s,r.paid);assertFalse(s,r.complete)
  }
  assertFalse(RouteTollEvidence.evaluate(listOf(row(600,"highway=primary")),1000).complete)
 }
}
