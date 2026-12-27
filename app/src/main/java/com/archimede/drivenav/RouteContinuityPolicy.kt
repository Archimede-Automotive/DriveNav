package com.archimede.drivenav

import com.archimede.drivenav.localroad.CandidateBatch
import com.archimede.drivenav.localroad.CandidateStatus
import com.archimede.drivenav.localroad.SegmentCandidate
import java.util.Locale

/** Identity and topology must agree. Neither bearing, road class nor a matching
 * label on its own can prove continuation. Unknown evidence preserves the hint. */
internal object RouteContinuityPolicy {
 private const val TOLERANCE=2.0
 private data class Directed(val segment:SegmentCandidate,val forward:Boolean){
  val start get()=if(forward)segment.fromNode else segment.toNode
  val end get()=if(forward)segment.toNode else segment.fromNode
 }
 private fun near(a:RoutePoint,b:RoutePoint)=ArrivalPolicy.distance(a,b)<=TOLERANCE
 private fun label(s:String?)=s?.trim()?.lowercase(Locale.ROOT)?.replace(Regex("\\s+")," ")?.takeIf{it.isNotBlank()}
 private fun labelMatch(a:SegmentCandidate,b:SegmentCandidate):Boolean {
  val an=label(a.name);val bn=label(b.name);val ar=label(a.ref);val br=label(b.ref)
  if(an!=null&&bn!=null&&an!=bn || ar!=null&&br!=null&&ar!=br)return false
  return an!=null&&an==bn || ar!=null&&ar==br
 }
 private fun edges(batch:CandidateBatch,from:RoutePoint,to:RoutePoint):List<Directed>{
  if(ArrivalPolicy.distance(from,to)<4.0)return emptyList()
  return batch.candidates.flatMap{s->
   if(s.wayId==null||s.wayId<=0||s.sequence==null||s.sequence<0||
      s.fromNode==null||s.toNode==null||s.fromNode==s.toNode||
      s.highway.isNullOrBlank()||s.highway.endsWith("_link"))emptyList()
   else {
    val a=RoutePoint(s.ay,s.ax);val b=RoutePoint(s.by,s.bx)
    if(!a.valid()||!b.valid())emptyList()
    else listOfNotNull(
     Directed(s,true).takeIf{near(from,a)&&near(to,b)},
     Directed(s,false).takeIf{near(from,b)&&near(to,a)})
   }
  }.distinct()
 }
 fun proven(before:RoutePoint,node:RoutePoint,after:RoutePoint,batch:CandidateBatch,now:Long):Boolean{
  if(batch.status!=CandidateStatus.READY||batch.candidates.isEmpty()||
     listOf(before,node,after).any{!it.valid()}||
     batch.candidates.any{!it.dataset.isFresh(now)})return false
  val incoming=edges(batch,before,node).singleOrNull()?:return false
  val outgoing=edges(batch,node,after).singleOrNull()?:return false
  val a=incoming.segment;val b=outgoing.segment
  if(a.dataset!=b.dataset||a.highway!=b.highway||incoming.end==null||
     incoming.end!=outgoing.start||incoming.start==outgoing.end||a==b)return false
  val sameWay=a.wayId==b.wayId
  if(sameWay){
   if(incoming.forward!=outgoing.forward||
      b.sequence!=a.sequence!!+(if(incoming.forward)1 else -1))return false
  }else if(!labelMatch(a,b))return false
  // Other branches on the same road identity (or unnamed competing roads of
  // the same class) make the decision ambiguous. Different datasets are not
  // silently stitched across a junction.
  for(other in batch.candidates){
   if(other==a||other==b)continue
   val atNode=other.fromNode==incoming.end||other.toNode==incoming.end
   val nearby=near(node,RoutePoint(other.ay,other.ax))||near(node,RoutePoint(other.by,other.bx))
   if(nearby&&other.dataset!=a.dataset)return false
   if(!atNode)continue
   if(other.dataset!=a.dataset||other.wayId==null||other.wayId==a.wayId||
      other.wayId==b.wayId||labelMatch(a,other)||labelMatch(b,other)||
      other.highway.isNullOrBlank()||
      (other.highway==a.highway&&label(other.name)==null&&label(other.ref)==null))return false
  }
  return true
 }
}
