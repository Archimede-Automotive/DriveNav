package com.archimede.drivenav

import btools.router.ProfileCache
import btools.router.RoutingContext
import btools.router.RoutingEngine
import btools.router.RoutingParamCollector
import java.io.File
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

/** Separate diagnostic branch, never publish an APK. A source comparison is not legal certification. */
class PublishedRd5DirectionalRegressionTest {
 @Test fun explicitDirectionsAndTwoWayControls(){
  val root=File(requireNotNull(System.getenv("DRIVENAV_AUDIT_RD5")))
  val profiles=File(requireNotNull(System.getenv("DRIVENAV_AUDIT_PROFILES")))
  val fixtures=File(requireNotNull(System.getenv("DRIVENAV_ONEWAY_FIXTURES"))).readLines().filter{it.isNotBlank()}
  assertEquals(6,fixtures.size)
  val failures=mutableListOf<String>()
  ProfileCache.setSize(3)
  for(line in fixtures){
   val f=line.split('\t');require(f.size==6)
   val id=f[0];val ay=f[1].toDouble();val ax=f[2].toDouble();val by=f[3].toDouble();val bx=f[4].toDouble();val one=f[5]
   require(one in listOf("yes","-1","no"))
   val scale=111195.0*cos(Math.toRadians((ay+by)/2))
   val dx=(bx-ax)*scale;val dy=(by-ay)*111195.0;val len2=dx*dx+dy*dy
   fun project(lat:Double,lon:Double):Pair<Double,Double>{
    val x=(lon-ax)*scale;val y=(lat-ay)*111195.0
    val u=(x*dx+y*dy)/len2
    return u to hypot(x-u*dx,y-u*dy)
   }
   for(short in listOf(false,true))for(forward in listOf(true,false)){
    val forbidden=(one=="yes"&&!forward)||(one=="-1"&&forward)
    val start=if(forward)0.25 else 0.75;val end=1-start
    // Primary routes in both directions; also inspect a returned alternative in forbidden direction.
    for(alt in if(forbidden)listOf(0,1)else listOf(0)){
     val rc=RoutingContext().apply{
      localFunction=File(profiles,"route-${short}-false.brf").absolutePath
      memoryclass=64;setAlternativeIdx(alt)
     }
     val positions=RoutingParamCollector().readPositions(doubleArrayOf(ax+start*(bx-ax),ax+end*(bx-ax)),doubleArrayOf(ay+start*(by-ay),ay+end*(by-ay)))
     val engine=RoutingEngine(null,null,root,positions,rc);engine.quite=true
     engine.doRun(30_000L)
     val track=engine.foundTrack
     val key="way=$id source=$one short=$short forward=$forward alternative=$alt"
     if(track==null||engine.errorMessage!=null){
      println("DIRECTION_AUDIT $key NO_ROUTE_OR_ERROR")
      if(alt==0)failures.add("$key inconclusive: no primary route")
      continue
     }
     val coords=track.nodes.map{project(it.iLat/1e6-90.0,it.iLon/1e6-180.0)}
     var directed=0.0
     for((a,b) in coords.zipWithNext()){
      if(a.second<=5&&b.second<=5&&a.first in -0.02..1.02&&b.first in -0.02..1.02)
       directed+=max(0.0,(b.first-a.first)*(if(forward)1 else -1))
     }
     println("DIRECTION_AUDIT $key distance=${track.distance} directed=$directed forbidden=$forbidden")
     if(forbidden&&directed>=0.1)failures.add("$key possible forbidden traversal: $directed")
     if(!forbidden&&directed<0.35)failures.add("$key inconclusive: allowed/control traversal not observed")
    }
   }
  }
  assertTrue(failures.joinToString("\n"),failures.isEmpty())
 }
}
