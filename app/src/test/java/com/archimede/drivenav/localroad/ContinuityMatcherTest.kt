package com.archimede.drivenav.localroad

import org.junit.Assert.*
import org.junit.Test

class ContinuityMatcherTest {
    private val wall=1760000000000L
    private val dataset=DatasetInfo(DatasetFormat.DRIVEROAD_V2_PILOT,"nord-est",wall-1000,"IT","a".repeat(64))
    private fun known(k:Int)=SpeedLimit.Known(k,SpeedOrigin.EXPLICIT_OSM,"fixture")
    private val missing=SpeedLimit.Unknown(UnknownReason.MISSING_TAG)
    private val blocked=SpeedLimit.Unknown(UnknownReason.DIRECTION)
    private fun road(id:Long=1, y:Double=0.0, x1:Double=0.0,x2:Double=0.003,
        f:SpeedLimit=known(50),b:SpeedLimit=known(70),a:Long=1,z:Long=2,
        ds:DatasetInfo=dataset)=SegmentCandidate(ds,y,x1,y,x2,f,b,id,0,a,z)
    private fun fix(x:Double,t:Long,y:Double=0.0,accuracy:Double=3.0)=GpsFix(y,x,accuracy,t)
    private fun matcher(vararg s:SegmentCandidate)=ContinuityMatcher(CandidateLookup { _,_,_ ->
        CandidateBatch(CandidateStatus.READY,s.toList(),s.size)
    })
    private fun feed(m:ContinuityMatcher,x:Double,t:Long,y:Double=0.0,acc:Double=3.0)=
        m.observe(fix(x,t,y,acc),t,wall)
    @Test fun consecutiveMotionAndUnknownLimit() {
        val m=matcher(road(f=missing))
        assertEquals(MatchStage.WARMING_UP,feed(m,0.0002,1000).stage)
        assertEquals(MatchStage.WARMING_UP,feed(m,0.0004,2000).stage)
        val r=feed(m,0.0006,3000)
        assertEquals(MatchStage.MATCHED,r.stage)
        assertEquals(Direction.FORWARD,r.direction); assertEquals(missing,r.limit)
        assertEquals(MatchStage.INSUFFICIENT_MOTION,feed(m,0.00061,4000).stage)
        assertEquals(MatchStage.WARMING_UP,feed(m,0.0008,5000).stage)
    }
    @Test fun lowSpeedUsesDisjointMotionWindowsAndSuppressesIntermediateOutput() {
        val m=matcher(road())
        val results=(0..6).map { i -> feed(m,0.0002+i*0.00003,1000L+i*1000L) }
        assertEquals(MatchStage.INSUFFICIENT_MOTION,results[1].stage)
        assertNull(results[1].limit)
        assertEquals(MatchStage.WARMING_UP,results[3].stage)
        assertEquals(MatchStage.MATCHED,results[6].stage)
        assertEquals(known(50),results[6].limit)
        assertNull(feed(m,0.00038,8000).limit)
    }
    @Test fun reverseDirectionAndBlockedDirection() {
        val m=matcher(road())
        feed(m,0.001,1000); feed(m,0.0008,2000)
        val r=feed(m,0.0006,3000)
        assertEquals(MatchStage.MATCHED,r.stage)
        assertEquals(Direction.BACKWARD,r.direction); assertEquals(known(70),r.limit)
        val one=matcher(road(b=blocked))
        feed(one,0.001,1000)
        assertEquals(MatchStage.DIRECTION,feed(one,0.0008,2000).stage)
    }
    @Test fun parallelUnknownRoadCompetesWithoutSpeedBias() {
        val m=matcher(road(id=1,y=0.000025,f=known(80)),
            road(id=2,y=-0.000025,f=missing,a=3,z=4))
        feed(m,0.0002,1000); feed(m,0.0004,2000)
        val r=feed(m,0.0006,3000)
        assertEquals(MatchStage.AMBIGUOUS,r.stage); assertNull(r.limit)
    }
    @Test fun sharedNodeAllowsTransitionButCoincidentEndpointDoesNot() {
        val a=road(id=1,x2=0.001,a=10,z=11)
        val b=road(id=2,x1=0.001,x2=0.003,a=11,z=12,f=known(90))
        fun drive(next:SegmentCandidate):ContinuityResult {
            val m=ContinuityMatcher(CandidateLookup { fix,_,_ ->
                val s=if(fix.longitude<0.001) a else next
                CandidateBatch(CandidateStatus.READY,listOf(s),1)
            }, TurnEvidenceProvider { _,_,_,_ -> TurnEvidence.ALLOWED })
            feed(m,0.0005,1000); feed(m,0.0008,2000)
            return feed(m,0.0011,3000)
        }
        val connected=drive(b)
        assertEquals(MatchStage.MATCHED,connected.stage); assertEquals(known(90),connected.limit)
        assertEquals(MatchStage.DISCONTINUITY,drive(b.copy(fromNode=99)).stage)
    }
    @Test fun staleFixGapAndLowAccuracyResetEvidence() {
        val m=matcher(road())
        feed(m,0.0002,1000); feed(m,0.0004,2000)
        assertEquals(MatchStage.WARMING_UP,feed(m,0.0006,7000).stage)
        assertEquals(MatchStage.WARMING_UP,feed(m,0.0008,8000).stage)
        assertEquals(MatchStage.STALE_FIX,m.observe(fix(0.001,9000),13000,wall).stage)
        assertEquals(MatchStage.WARMING_UP,feed(m,0.0011,14000).stage)
        assertEquals(MatchStage.LOW_ACCURACY,feed(m,0.0013,15000,acc=30.0).stage)
    }
    @Test fun stageDiagnosticsAndOverflow() {
        fun stage(status:CandidateStatus):MatchStage {
            val m=ContinuityMatcher(CandidateLookup{_,_,_->CandidateBatch(status)})
            feed(m,0.0002,1000); return feed(m,0.0004,2000).stage
        }
        assertEquals(MatchStage.NO_DATA,stage(CandidateStatus.NO_DATA))
        assertEquals(MatchStage.NO_CANDIDATES,stage(CandidateStatus.NO_CANDIDATES))
        assertEquals(MatchStage.STALE_DATA,stage(CandidateStatus.STALE))
        assertEquals(MatchStage.DATA_ERROR,stage(CandidateStatus.ERROR))
        assertEquals(MatchStage.OVERFLOW,stage(CandidateStatus.OVERFLOW))
        val far=matcher(road(y=0.001))
        feed(far,0.0002,1000); assertEquals(MatchStage.DISTANCE,feed(far,0.0004,2000).stage)
        val many=matcher(*(1L..33L).map{road(id=it)}.toTypedArray())
        feed(many,0.0002,1000); assertEquals(MatchStage.OVERFLOW,feed(many,0.0004,2000).stage)
    }
    @Test fun shadowCurveRecoveryRequiresVerifiedConnectivityAndMeasuredCourse() {
        val first=road(id=1,x2=0.001,a=10,z=11)
        val next=first.copy(ay=0.0,ax=0.001,by=0.001,bx=0.001,sequence=1,fromNode=11,toNode=12)
        fun run(enabled:Boolean,second:SegmentCandidate,course:Double?):ContinuityResult {
            val m=ContinuityMatcher(CandidateLookup { fix,_,_ ->
                val s=if(fix.latitude==0.0) first else second
                CandidateBatch(CandidateStatus.READY,listOf(s),1)
            },curveAware=enabled)
            feed(m,0.00055,1000);feed(m,0.0008,2000)
            return m.observe(GpsFix(0.00003,0.001,3.0,3000,course,10.0),3000,wall)
        }
        assertEquals(MatchStage.MATCHED,run(true,next,0.0).stage)
        assertEquals(MatchStage.DIRECTION,run(false,next,0.0).stage)
        assertEquals(MatchStage.DIRECTION,run(true,next.copy(fromNode=99),0.0).stage)
        assertEquals(MatchStage.DIRECTION,run(true,next,null).stage)
        assertEquals(MatchStage.DIRECTION,run(true,next.copy(forward=blocked),0.0).stage)
    }
    @Test fun legacyDoesNotInventIdentityOrConnectivity() {
        val ds=dataset.copy(format=DatasetFormat.DRIVEHOME_V1,sourceSha256=null)
        val a=road(ds=ds).copy(wayId=null,sequence=null,fromNode=null,toNode=null)
        val m=matcher(a)
        feed(m,0.0002,1000); feed(m,0.0004,2000)
        val r=feed(m,0.0006,3000)
        assertEquals(MatchStage.MATCHED,r.stage); assertNull(r.segment!!.wayId)
    }
}
