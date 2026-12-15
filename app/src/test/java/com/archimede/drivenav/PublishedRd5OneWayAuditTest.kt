package com.archimede.drivenav

import btools.router.ProfileCache
import btools.router.RoutingContext
import btools.router.RoutingEngine
import btools.router.RoutingParamCollector
import java.io.File
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

/** Audit only: public road fixtures, both directions, actual released RD5.
 * A completed diagnostic is not a pass of legal direction compliance. */
class PublishedRd5OneWayAuditTest {
 @Test fun cortileOneWay(){
  val root=System.getenv("DRIVENAV_AUDIT_RD5")?:error("Missing diagnostic RD5")
  val profiles=File(requireNotNull(System.getenv("DRIVENAV_AUDIT_PROFILES")))
  val fixtures=File(requireNotNull(System.getenv("DRIVENAV_ONEWAY_FIXTURES"))).readLines().filter{it.isNotBlank()}
  assertTrue(fixtures.isNotEmpty())
  ProfileCache.setSize(3)
  for(line in fixtures){
   val f=line.split('\t');require(f.size==6)
   val id=f[0];val ay=f[1].toDouble();val ax=f[2].toDouble();val by=f[3].toDouble();val bx=f[4].toDouble();val one=f[5]
   val scale=111195.0*cos(Math.toRadians((ay+by)/2))
   val dx=(bx-ax)*scale;val dy=(by-ay)*111195.0;val len2=dx*dx+dy*dy
   fun xy(lat:Double,lon:Double)=((lon-ax)*scale) to ((lat-ay)*111195.0)
   fun project(p:Pair<Double,Double>):Pair<Double,Double>{
    val u=(p.first*dx+p.second*dy)/len2
    return u to hypot(p.first-u*dx,p.second-u*dy)
   }
   for(short in listOf(false,true))for(forward in listOf(true,false)){
    val start=if(forward)0.2 else 0.8;val end=1-start
    val rc=RoutingContext().apply{
     localFunction=File(profiles,"route-${short}-false.brf").absolutePath
     memoryclass=64;setAlternativeIdx(0)
    }
    val positions=RoutingParamCollector().readPositions(doubleArrayOf(ax+start*(bx-ax),ax+end*(bx-ax)),doubleArrayOf(ay+start*(by-ay),ay+end*(by-ay)))
    val engine=RoutingEngine(null,null,File(root),positions,rc);engine.quite=true
    engine.doRun(30_000L)
    val t=engine.foundTrack
    val disallowed=if(one in listOf("yes","true","1"))!forward else if(one=="-1")forward else false
    if(t==null||engine.errorMessage!=null){
     println("ONEWAY_AUDIT way=$id short=$short forward=$forward source=$one result=NO_ROUTE_OR_ERROR")
     continue
    }
    val coords=t.nodes.map{project(xy(it.iLat/1e6-90.0,it.iLon/1e6-180.0))}
    var directed=0.0
    for((a,b) in coords.zipWithNext()){
     if(a.second<=5&&b.second<=5&&a.first in -0.02..1.02&&b.first in -0.02..1.02){
      directed+=max(0.0,(b.first-a.first)*(if(forward)1 else -1))
     }
    }
    val direct=directed>=0.4
    println("ONEWAY_AUDIT way=$id short=$short forward=$forward source=$one distance=${t.distance} directProgress=$directed traversesFixture=$direct forbiddenBySource=$disallowed possibleViolation=${direct&&disallowed}")
   }
  }
 }
}
