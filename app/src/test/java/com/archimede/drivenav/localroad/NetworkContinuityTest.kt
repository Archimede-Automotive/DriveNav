package com.archimede.drivenav.localroad

import org.junit.Assert.*
import org.junit.Test

class NetworkContinuityTest {
    private val wall=1760000000000L
    private val ds=DatasetInfo(DatasetFormat.DRIVEROAD_V2_PILOT,"nord-est",wall-1000,"IT","a".repeat(64))
    private val speed=SpeedLimit.Known(70,SpeedOrigin.EXPLICIT_OSM,"fixture")
    private val missing=SpeedLimit.Unknown(UnknownReason.MISSING_TAG)
    private val blocked=SpeedLimit.Unknown(UnknownReason.DIRECTION)
    private val allow=TurnEvidenceProvider{_,_,_,_->TurnEvidence.ALLOWED}
    private fun edge(id:Long,x1:Double,x2:Double,n1:Long,n2:Long,limit:SpeedLimit=speed)=
        SegmentCandidate(ds,0.0,x1,0.0,x2,limit,blocked,id,0,n1,n2)
    private fun roads()=listOf(edge(10,0.0,0.001,1,2),edge(20,0.001,0.0011,2,3,missing),
        edge(30,0.0011,0.0012,3,4),edge(40,0.0012,0.003,4,5))
    private fun drive(roads:List<SegmentCandidate>,policy:TurnEvidenceProvider?,
                      points:List<Double> = listOf(0.0006,0.0009,0.00125),
                      overflow:Boolean=false):ContinuityResult {
        val matcher=ContinuityMatcher(CandidateLookup{fix,radius,_->
            if(radius>30) {
                if(overflow) CandidateBatch(CandidateStatus.OVERFLOW,rawRows=4097)
                else CandidateBatch(CandidateStatus.READY,roads,roads.size)
            } else {
                val r=roads.filter{fix.longitude>=it.ax && fix.longitude<it.bx}
                CandidateBatch(if(r.isEmpty())CandidateStatus.NO_CANDIDATES else CandidateStatus.READY,r,r.size)
            }
        },policy)
        var r=ContinuityResult(MatchStage.WARMING_UP)
        points.forEachIndexed{i,x->
            val time=1000L*(i+1)
            r=matcher.observe(GpsFix(0.0,x,3.0,time),time,wall)
        }
        return r
    }
    @Test fun multiWayPathRequiresExplicitTurnEvidence() {
        val r=drive(roads(),allow)
        assertEquals(MatchStage.MATCHED,r.stage)
        assertEquals(40L,r.segment?.wayId); assertEquals(speed,r.limit)
        assertEquals(MatchStage.DISCONTINUITY,drive(roads(),null).stage)
        assertEquals(MatchStage.DISCONTINUITY,drive(roads(),TurnEvidenceProvider{_,_,_,_->TurnEvidence.UNKNOWN}).stage)
    }
    @Test fun blockedTurnOrConnectorAndDisconnectedNode() {
        val p=TurnEvidenceProvider{a,_,b,_->if(a.wayId==20L && b.wayId==30L)TurnEvidence.FORBIDDEN else TurnEvidence.ALLOWED}
        assertEquals(MatchStage.DISCONTINUITY,drive(roads(),p).stage)
        assertEquals(MatchStage.DISCONTINUITY,drive(roads().map{if(it.wayId==20L)it.copy(forward=blocked)else it},allow).stage)
        assertEquals(MatchStage.DISCONTINUITY,drive(roads().map{if(it.wayId==30L)it.copy(fromNode=99)else it},allow).stage)
        assertEquals(MatchStage.DISCONTINUITY,drive(roads().filter{it.wayId!=20L},allow).stage)
    }
    @Test fun directTurnAlsoRequiresPermissionAndProviderFailureIsSafe() {
        val r=listOf(edge(10,0.0,0.001,1,2),edge(40,0.001,0.003,2,5))
        assertEquals(MatchStage.DISCONTINUITY,drive(r,null).stage)
        assertEquals(MatchStage.MATCHED,drive(r,allow).stage)
        assertEquals(MatchStage.DATA_ERROR,drive(r,TurnEvidenceProvider{_,_,_,_->error("fixture")}).stage)
    }
    @Test fun overflowAndDuplicateConflictDoNotChoosePartialPath() {
        assertEquals(MatchStage.OVERFLOW,drive(roads(),allow,overflow=true).stage)
        val r=roads()
        assertEquals(MatchStage.DISCONTINUITY,drive(r+r[1].copy(forward=speed),allow).stage)
    }
}
