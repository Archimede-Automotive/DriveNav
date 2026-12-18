package com.archimede.drivenav

import com.archimede.drivenav.localroad.*
import org.junit.Assert.*
import org.junit.Test

class RouteContinuityPolicyTest {
 private val now=1_800_000_000_000L
 private val data=DatasetInfo(DatasetFormat.DRIVEROAD_V2_PILOT,"test",now-1000,"IT","a".repeat(64))
 private val unknown=SpeedLimit.Unknown(UnknownReason.NO_DATA)
 private val before=RoutePoint(44.0,10.0)
 private val node=RoutePoint(44.0001,10.0)
 private val after=RoutePoint(44.0001,10.00015)
 private val branch=RoutePoint(44.00025,10.0)
 private fun edge(a:RoutePoint,b:RoutePoint,way:Long,seq:Int,from:Long,to:Long,name:String?,road:String="residential",ref:String?=null)=
  SegmentCandidate(data,a.lat,a.lon,b.lat,b.lon,unknown,unknown,way,seq,from,to,road,name,ref)
 private val inEdge=edge(before,node,100,0,1,2,"Via Uno")
 private val outEdge=edge(node,after,100,1,2,3,"Via Uno")
 private val other=edge(node,branch,200,0,2,4,"Via Due")
 private fun proven(vararg edges:SegmentCandidate)=RouteContinuityPolicy.proven(before,node,after,CandidateBatch(CandidateStatus.READY,edges.toList()),now)
 @Test fun naturalBendWithDistinctBranch(){assertTrue(proven(inEdge,outEdge,other))}
 @Test fun sameNamedSplitWay(){assertTrue(proven(inEdge,outEdge.copy(wayId=101,sequence=0),other))}
 @Test fun actualTurnToDifferentRoad(){assertFalse(proven(inEdge,outEdge.copy(wayId=101,name="Via Due"),other))}
 @Test fun forkWithIdenticalName(){assertFalse(proven(inEdge,outEdge,other.copy(name="Via Uno")))}
 @Test fun ambiguityOrUnconnectedRoadPreservesInstruction(){
  assertFalse(proven(inEdge,outEdge.copy(fromNode=9),other))
  assertFalse(proven(inEdge,outEdge,other.copy(name=null)))
  assertFalse(proven(inEdge,outEdge,outEdge.copy(wayId=999),other))
 }
 @Test fun inconsistentSequenceOrClass(){
  assertFalse(proven(inEdge,outEdge.copy(sequence=3),other))
  assertFalse(proven(inEdge,outEdge.copy(highway="tertiary"),other))
 }
 @Test fun reverseDirectionAlsoWorks(){
  val a=inEdge.copy(ay=node.lat,ax=node.lon,by=before.lat,bx=before.lon,fromNode=2,toNode=1,sequence=1)
  val b=outEdge.copy(ay=after.lat,ax=after.lon,by=node.lat,bx=node.lon,fromNode=3,toNode=2,sequence=0)
  assertTrue(proven(a,b,other))
 }
 @Test fun staleOrNoArchivePreservesInstruction(){
  assertFalse(RouteContinuityPolicy.proven(before,node,after,CandidateBatch(CandidateStatus.STALE,listOf(inEdge,outEdge)),now))
  assertFalse(RouteContinuityPolicy.proven(before,node,after,CandidateBatch(CandidateStatus.NO_DATA),now))
 }
 @Test fun slightCurveWithDistinctCrossStreetIsSameRoadButAmbiguousForkIsNot(){
  val north=RoutePoint(node.lat+0.00015,node.lon+0.000005)
  val cross=RoutePoint(node.lat,node.lon+0.00015)
  val o=edge(node,north,100,1,2,3,"Via Uno")
  val branchEdge=edge(node,cross,200,0,2,4,"Via Due")
  fun check(vararg candidates:SegmentCandidate)=RouteContinuityPolicy.proven(before,node,north,CandidateBatch(CandidateStatus.READY,candidates.toList()),now)
  assertTrue(check(inEdge,o,branchEdge))
  assertTrue(check(inEdge,o.copy(wayId=101,sequence=0),branchEdge))
  assertFalse(check(inEdge,o.copy(wayId=101,sequence=0,name="Via Due"),branchEdge))
  assertFalse(check(inEdge,o,branchEdge.copy(name="Via Uno")))
 }
}
