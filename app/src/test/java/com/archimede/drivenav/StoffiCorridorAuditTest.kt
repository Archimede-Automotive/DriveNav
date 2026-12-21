package com.archimede.drivenav

import btools.router.ProfileCache
import btools.router.RoutingContext
import btools.router.RoutingEngine
import btools.router.RoutingParamCollector
import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Isolated diagnostic branch: public road samples only, using real RD5 and
 * the production endpoint and toll-evidence policies. Not a physical GPS replay. */
class StoffiCorridorAuditTest {
 @Test fun compareFullRerouteCandidates(){
  val work=File(requireNotNull(System.getenv("DRIVENAV_CORRIDOR_WORK")))
  val samples=File(work,"corridor.tsv").readLines().filter{it.isNotBlank()}
  assertTrue(samples.isNotEmpty())
  ProfileCache.setSize(3)
  var count=0;var review=0;var strictRejected=0
  for(graph in listOf(File(work,"rd5"),File(work,"aligned"))){
   for(row in samples){
    val f=row.split('\t');require(f.size==5)
    val from=RoutePoint(f[1].toDouble(),f[2].toDouble())
    val to=RoutePoint(f[3].toDouble(),f[4].toDouble())
    for(short in listOf(false,true))for(avoid in listOf(false,true)){
     count++
     val label="graph=${graph.name} ${f[0]} shortest=$short avoidToll=$avoid"
     val rc=RoutingContext().apply{
      localFunction=File(work,"profiles/route-$short-$avoid.brf").absolutePath
      memoryclass=64;setAlternativeIdx(0)
     }
     val e=RoutingEngine(null,null,graph,RoutingParamCollector().readPositions(doubleArrayOf(from.lon,to.lon),doubleArrayOf(from.lat,to.lat)),rc)
     e.quite=true
     val start=System.nanoTime()
     e.doRun(30_000L)
     val ms=(System.nanoTime()-start)/1_000_000L
     val t=e.foundTrack
     if(e.errorMessage!=null||t==null||t.nodes.size !in 2..200_000||t.distance<=0||t.totalSeconds<=0){
      review++
      println("CORRIDOR_RESULT $label NO_ENGINE_ROUTE cause=${RoutingModels.classify(e.errorMessage)} engineMs=$ms")
      continue
     }
     val first=t.nodes.first().let{RoutePoint(it.iLat/1e6-90,it.iLon/1e6-180)}
     val last=t.nodes.last().let{RoutePoint(it.iLat/1e6-90,it.iLon/1e6-180)}
     val reject=RouteEndpointPolicy.assess(from,to,first,last)
     val toll=RouteTollEvidence.evaluate(t.aggregateMessages(),t.distance)
     val filtered=avoid&&(toll.paid||toll.unresolvedCharge)
     val strictFree=avoid&&(!toll.complete||toll.paid)
     val startSnap=RouteGeometry.distance(from,first)
     val endSnap=RouteGeometry.distance(to,last)
     val status=when{
      reject.rejected -> "ENDPOINT_REJECTED"
      filtered -> "TOLL_FILTER_REJECTED"
      strictFree -> "STRICT_FREE_REJECTED"
      startSnap>8||endSnap>8 -> "DISTANT_MATCH_REVIEW"
      else -> "SAMPLE_CANDIDATE"
     }
     if(strictFree)strictRejected++
     if(status!="SAMPLE_CANDIDATE")review++
     println("CORRIDOR_RESULT $label $status startSnap=$startSnap endSnap=$endSnap metres=${t.distance} toll=$toll engineMs=$ms")
    }
   }
  }
  assertEquals(samples.size*8,count)
  println("CORRIDOR_SUMMARY cases=$count review=$review strictFreeRejected=$strictRejected PHYSICAL_REPLAY=UNPROVEN RELEASE_GATE=BLOCKED")
  assertEquals("Review observed candidate failures; do not treat diagnostic red as a release failure",0,review)
 }
}
