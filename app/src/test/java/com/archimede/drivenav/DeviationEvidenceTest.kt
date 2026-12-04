package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class DeviationEvidenceTest{
 @Test fun requiresDistinctFixesOverTime(){val a=DeviationEvidence().observe(1_000_000_000L,10f);assertFalse(a.observe(1_000_000_000L,10f).confirmed);val b=a.observe(3_000_000_000L,10f);assertFalse(b.confirmed);assertTrue(b.observe(6_000_000_000L,10f).confirmed)}
 @Test fun weakSignalAndGapReset(){val a=DeviationEvidence().observe(1_000_000_000L,10f);assertEquals(0,a.observe(3_000_000_000L,40f).count);assertEquals(1,a.observe(20_000_000_000L,10f).count)}
}
