package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class DeviationEvidenceTest{
 @Test fun requiresDistinctFixesOverTime(){val a=DeviationEvidence().observe(1_000_000_000L,10f);assertFalse(a.observe(1_000_000_000L,10f).confirmed);val b=a.observe(3_000_000_000L,10f);assertFalse(b.confirmed);assertTrue(b.observe(6_000_000_000L,10f).confirmed)}
 @Test fun weakSignalAndGapReset(){val a=DeviationEvidence().observe(1_000_000_000L,10f);assertEquals(0,a.observe(3_000_000_000L,40f).count);assertEquals(1,a.observe(20_000_000_000L,10f).count)}
 @Test fun ambiguousFirstFixDoesNotPoisonLaterClearEvidence(){
  val a=DeviationEvidence().observe(1_000_000_000L,10f,false)
    .observe(2_000_000_000L,5f,true).observe(3_000_000_000L,5f,true)
  assertFalse(a.confirmed)
  val b=a.observe(4_500_000_000L,5f,true)
  assertTrue(b.confirmed);assertTrue(b.fast)
 }
 @Test fun interruptedOrDuplicateClearEvidenceCannotTriggerFast(){
  val a=DeviationEvidence().observe(1_000_000_000L,5f,true).observe(2_000_000_000L,5f,true)
  assertFalse(a.observe(2_000_000_000L,5f,true).confirmed)
  assertFalse(a.observe(3_500_000_000L,5f,false).confirmed)
  assertFalse(a.observe(5_600_000_000L,5f,true).fast)
 }
}
