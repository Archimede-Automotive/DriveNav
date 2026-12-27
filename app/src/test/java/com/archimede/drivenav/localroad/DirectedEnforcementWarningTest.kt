package com.archimede.drivenav.localroad
import org.junit.Assert.*
import org.junit.Test
class DirectedEnforcementWarningTest{
 private val sha="a".repeat(64)
 private val first=EdgeId(1,0,Direction.FORWARD)
 private val second=EdgeId(1,1,Direction.FORWARD)
 private val zone=EnforcementCorridor(1,EnforcementKind.FIXED_SPEED,sha,100000,listOf(first,second))
 private fun sample(edge:EdgeId=first,time:Long=1000,progress:Double=1.0,hash:String=sha)=DirectedObservation(edge,hash,time,5.0,progress)
 @Test fun exactDirectedApproachOnce(){
  val w=DirectedEnforcementWarning()
  assertNull(w.observe(zone,sample(),1000,101000))
  assertEquals(EnforcementNotice(1,EnforcementKind.FIXED_SPEED),w.observe(zone,sample(time=1500,progress=8.0),1500,101500))
  assertNull(w.observe(zone,sample(second,2000,1.0),2000,102000))
 }
 @Test fun rejectsOppositeParallelAndStale(){
  val w=DirectedEnforcementWarning()
  assertNull(w.observe(zone,sample(),1000,101000))
  assertNull(w.observe(zone,sample(first.copy(direction=Direction.BACKWARD),1500,8.0),1500,101500))
  assertNull(w.observe(zone,sample(EdgeId(2,0,Direction.FORWARD),2000,8.0),2000,102000))
  assertNull(w.observe(zone,sample(time=2500,hash="b".repeat(64)),2500,102500))
  assertNull(w.observe(zone,sample(time=3000),5000,103000))
  assertNull(w.observe(zone,sample(time=6000),6000,100000+91L*86400000))
 }
 @Test fun rejectReversedProgressAndGaps(){
  val w=DirectedEnforcementWarning()
  assertNull(w.observe(zone,sample(time=1000,progress=20.0),1000,101000))
  assertNull(w.observe(zone,sample(time=1500,progress=10.0),1500,101500))
  assertNull(w.observe(zone,sample(time=5000,progress=12.0),5000,105000))
  assertNull(w.observe(zone,null,5500,105500))
  assertNull(w.observe(zone,sample(time=6000,progress=20.0),6000,106000))
 }
}
