package com.archimede.drivenav

import btools.router.ProfileCache
import btools.router.RoutingContext
import btools.router.RoutingEngine
import btools.router.RoutingParamCollector
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Public town-centre fixture, not the owner's private GPS or exact chosen addresses.
 * The dedicated workflow supplies the original Italy release RD5 files. */
class PublishedRd5TollAuditTest{
 @Test fun pegognagaMirandolaPadova(){
  val root=System.getenv("DRIVENAV_AUDIT_RD5")
  assumeTrue("dedicated published RD5 audit only",!root.isNullOrBlank())
  val segments=File(requireNotNull(root))
  val profile=File(requireNotNull(System.getenv("DRIVENAV_AUDIT_PROFILES")))
  ProfileCache.setSize(3)
  fun run(label:String,toLat:Double,toLon:Double,short:Boolean,avoid:Boolean){
   val rc=RoutingContext().apply{
    localFunction=File(profile,"route-${short}-${avoid}.brf").absolutePath
    memoryclass=64;setAlternativeIdx(0)
   }
   val points=RoutingParamCollector().readPositions(doubleArrayOf(10.858, toLon),doubleArrayOf(44.992,toLat))
   val engine=RoutingEngine(null,null,segments,points,rc);engine.quite=true
   engine.doRun(60_000L)
   val t=engine.foundTrack
   assertNull("$label engine error",engine.errorMessage)
   assertNotNull("$label track",t)
   val track=requireNotNull(t)
   assertTrue(track.distance>0)
   val rows=track.aggregateMessages()
   val evidence=RouteTollEvidence.evaluate(rows,track.distance)
   val oldPaid=rows.any{r->
    val f=r.split('\t')
    f.size>=11&&(Regex("(^|\\s)toll(:motorcar|:motor_vehicle)?=yes(\\s|$)").containsMatchIn(f[9])||
     Regex("(^|\\s)barrier=toll_booth(\\s|$)").containsMatchIn(f[10]))
   }
   println("AUDIT $label short=$short avoid=$avoid metres=${track.distance} seconds=${track.totalSeconds} oldPaid=$oldPaid new=$evidence")
   rows.forEach{r->
    val f=r.split('\t')
    if(f.size>=11&&(f[9].contains("toll=")||f[10].contains("toll_booth")||f[10].contains("toll_gantry")))
     println("TOLL_EVIDENCE $label lon=${f[0]} lat=${f[1]} m=${f[3]} way=${f[9]} node=${f[10]}")
   }
   // Explicitly avoid claiming a real result from an incomplete snapshot.
   assertFalse("paid and unresolved simultaneously cannot establish a full free route",!evidence.paid&&evidence.complete&&evidence.unresolvedCharge)
  }
  run("Mirandola",44.887,11.066,false,false)
  run("Mirandola",44.887,11.066,true,false)
  // Public drivable street fixture: Via Chiesanuova (45.4093, 11.8536).
  // https://www.blia.it/in/104093-58536 ; old center coordinate was a target island.
  run("Padova",45.4093,11.8536,false,false)
  run("Padova",45.4093,11.8536,true,false)
  run("Padova",45.4093,11.8536,false,true)
 }
}
