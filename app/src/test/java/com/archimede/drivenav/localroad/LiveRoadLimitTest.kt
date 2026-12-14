package com.archimede.drivenav.localroad

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Test

class LiveRoadLimitTest {
    private val wall=1760000000000L
    private val ds=DatasetInfo(DatasetFormat.DRIVEROAD_V2_PILOT,"nord-est",wall-1000,"IT","a".repeat(64))
    private val known=SpeedLimit.Known(50,SpeedOrigin.EXPLICIT_OSM,"fixture")
    private val missing=SpeedLimit.Unknown(UnknownReason.MISSING_TAG)
    private fun road(limit:SpeedLimit=known)=SegmentCandidate(ds,0.0,0.0,0.0,0.02,limit,limit,1,0,1,2)
    private fun live(lookup:CandidateLookup=CandidateLookup{_,_,_->CandidateBatch(CandidateStatus.READY,listOf(road()),1)})=
        LiveRoadLimit(ContinuityMatcher(lookup))
    private fun fix(t:Long,x:Double=t/1000.0*0.0002,accuracy:Double=3.0)=GpsFix(0.0,x,accuracy,t)
    private fun feed(l:LiveRoadLimit,t:Long,x:Double=t/1000.0*0.0002)=l.observe(fix(t,x),t,wall+t)
    private fun warm(l:LiveRoadLimit){
        assertEquals(MatchStage.WARMING_UP,feed(l,1000L).stage)
        assertEquals(MatchStage.WARMING_UP,feed(l,2000L).stage)
        assertEquals(MatchStage.MATCHED,feed(l,3000L).stage)
        assertEquals(known,l.currentLimit(3000L,wall+3000L))
    }
    @Test fun snapshotIsBoundedAndRevocable(){
        val l=live();warm(l)
        val s=l.currentSnapshot(3000L,wall+3000L)!!
        assertEquals(known,s.limit)
        assertEquals(ds.region,s.region)
        assertEquals(ds.timestampMs,s.datasetTimestampMs)
        assertEquals(3000L,s.fixElapsedMs)
        assertTrue(s.isFresh(6500L,wall+6500L))
        assertFalse(s.isFresh(6501L,wall+6501L))
        assertFalse(s.isFresh(2999L,wall+3000L))
        assertFalse(s.isFresh(3001L,wall+2999L))
        l.invalidate()
        assertNull(l.currentSnapshot(3001L,wall+3001L))
    }
    @Test fun noNewFixExpiresAndCannotBeRevivedByOlderClock(){
        val l=live();warm(l)
        assertEquals(known,l.currentLimit(6500L,wall+6500L))
        assertNull(l.currentLimit(6501L,wall+6501L))
        assertNull(l.currentLimit(6500L,wall+6500L))
        assertEquals(MatchStage.WARMING_UP,feed(l,7000L).stage)
        assertNull(l.currentLimit(7000L,wall+7000L))
        assertEquals(MatchStage.WARMING_UP,feed(l,8000L).stage)
        assertEquals(MatchStage.MATCHED,feed(l,9000L).stage)
        assertEquals(known,l.currentLimit(9000L,wall+9000L))
    }
    @Test fun explicitLossRequiresReacquisitionEvenBeforeTimeout(){
        val l=live();warm(l);l.invalidate()
        assertNull(l.currentLimit(3001L,wall+3001L))
        assertEquals(MatchStage.WARMING_UP,feed(l,4000L).stage)
        assertEquals(MatchStage.WARMING_UP,feed(l,5000L).stage)
        assertNull(l.currentLimit(5000L,wall+5000L))
        assertEquals(MatchStage.MATCHED,feed(l,6000L).stage)
        l.reset()
        assertNull(l.currentLimit(6001L,wall+6001L))
        assertEquals(MatchStage.WARMING_UP,feed(l,7000L).stage)
    }
    @Test fun stationaryPoorStaleAndUnknownFixesClearImmediately(){
        val l=live();warm(l)
        assertEquals(MatchStage.INSUFFICIENT_MOTION,feed(l,4000L,0.0006).stage)
        assertNull(l.currentLimit(4000L,wall+4000L))
        feed(l,5000L);feed(l,6000L)
        assertEquals(known,l.currentLimit(6000L,wall+6000L))
        assertEquals(MatchStage.LOW_ACCURACY,l.observe(fix(7000L,accuracy=30.0),7000L,wall+7000L).stage)
        assertNull(l.currentLimit(7000L,wall+7000L))
        feed(l,8000L);feed(l,9000L);feed(l,10000L)
        assertEquals(known,l.currentLimit(10000L,wall+10000L))
        assertEquals(MatchStage.STALE_FIX,l.observe(fix(11000L),15000L,wall+15000L).stage)
        assertNull(l.currentLimit(15000L,wall+15000L))
        var limit:SpeedLimit=known
        val u=live(CandidateLookup{_,_,_->CandidateBatch(CandidateStatus.READY,listOf(road(limit)),1)})
        warm(u);limit=missing
        val r=feed(u,4000L)
        assertEquals(MatchStage.MATCHED,r.stage);assertEquals(missing,r.limit)
        assertNull(u.currentLimit(4000L,wall+4000L))
    }
    @Test fun ageUsesFixTimestampAndClocksNeverReviveOldLimit(){
        val l=live()
        feed(l,1000L);feed(l,2000L)
        assertEquals(MatchStage.MATCHED,l.observe(fix(3000L),5000L,wall+5000L).stage)
        assertEquals(known,l.currentLimit(6500L,wall+6500L))
        assertNull(l.currentLimit(6501L,wall+6501L))
        val backwards=live();warm(backwards)
        assertNull(backwards.currentLimit(2999L,wall+3000L))
        assertNull(backwards.currentLimit(3000L,wall+3000L))
        val wallBack=live();warm(wallBack)
        assertNull(wallBack.currentLimit(3001L,wall+2999L))
        val expired=live();warm(expired)
        assertNull(expired.currentLimit(3001L,ds.timestampMs+90L*86400000L+1L))
    }
    @Test fun invalidationDuringLookupCannotPublishLateResult(){
        val executor=Executors.newSingleThreadExecutor()
        val entered=CountDownLatch(1)
        val release=CountDownLatch(1)
        val block=AtomicBoolean(false)
        try{
            val l=executor.submit<LiveRoadLimit>{
                live(CandidateLookup{_,_,_->
                    if(block.get()){
                        entered.countDown()
                        check(release.await(5,TimeUnit.SECONDS))
                    }
                    CandidateBatch(CandidateStatus.READY,listOf(road()),1)
                }).also{warm(it)}
            }.get(5,TimeUnit.SECONDS)
            block.set(true)
            val future=executor.submit<ContinuityResult>{feed(l,4000L)}
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            assertNull(l.currentLimit(4000L,wall+4000L))
            l.invalidate()
            release.countDown()
            assertEquals(MatchStage.STALE_FIX,future.get(5,TimeUnit.SECONDS).stage)
            assertNull(l.currentLimit(4001L,wall+4001L))
            block.set(false)
            assertEquals(MatchStage.WARMING_UP,executor.submit<ContinuityResult>{feed(l,5000L)}.get(5,TimeUnit.SECONDS).stage)
            assertEquals(MatchStage.WARMING_UP,executor.submit<ContinuityResult>{feed(l,6000L)}.get(5,TimeUnit.SECONDS).stage)
            assertEquals(MatchStage.MATCHED,executor.submit<ContinuityResult>{feed(l,7000L)}.get(5,TimeUnit.SECONDS).stage)
            assertEquals(known,l.currentLimit(7000L,wall+7000L))
        }finally{release.countDown();executor.shutdownNow()}
    }
}
