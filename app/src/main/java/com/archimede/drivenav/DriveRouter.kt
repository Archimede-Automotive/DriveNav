package com.archimede.drivenav

import android.content.Context
import android.net.Uri
import btools.mapaccess.PhysicalFile
import btools.router.RoutingContext
import btools.router.RoutingEngine
import btools.router.OsmTrack
import btools.router.ProfileCache
import android.os.SystemClock
import java.util.concurrent.TimeUnit
import btools.router.DriveNavHints
import btools.router.RoutingParamCollector
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.suspendCancellableCoroutine
import com.archimede.drivenav.localroad.NationalRoutingSession

internal data class RawRouteReference(val root:String,val target:RoutePoint,val prefs:RoutePrefs,val short:Boolean,val track:OsmTrack)
internal data class RoutingTiming(val queueMs:Long=0,val setupMs:Long=0,val engineMs:Long=0,val totalMs:Long=0,val reused:Boolean=false,val fallback:Boolean=false,val failure:RouteFailure?=null)
internal data class RouteBatch(val choices:List<RouteChoice>,val error:String?=null,val partial:Boolean=false,val timing:RoutingTiming=RoutingTiming())
internal class DriveRouter(private val context:Context,private val store:LibraryStore){
 companion object {
  private val executor=Executors.newSingleThreadExecutor()
  private val watchdog=Executors.newSingleThreadScheduledExecutor()
  init{ProfileCache.setSize(3)}
 }
 private fun prepareDir():File{
  val dir=File(context.noBackupFilesDir,"router-profiles");check(dir.mkdirs()||dir.isDirectory)
  val lookup=File(dir,"lookups.dat")
  val data=context.assets.open("brouter/lookups.dat").use{it.readBytes()}
  if(!lookup.isFile||!lookup.readBytes().contentEquals(data))lookup.writeBytes(data)
  return dir
 }
 fun warm(prefs:RoutePrefs,short:Boolean){
  RouteContinuityArchive.prepare(context)
  executor.execute{runCatching{
   val rc=RoutingContext().apply{localFunction=profile(prepareDir(),prefs,short).absolutePath;memoryclass=64}
   try{ProfileCache.parseProfile(rc)}finally{ProfileCache.releaseProfile(rc)}
  }}
 }
 private fun profile(dir:File,prefs:RoutePrefs,short:Boolean):File{
  val source=context.assets.open("brouter/car-vario.brf").bufferedReader().use{it.readText()}
  fun set(input:String,name:String,value:String):String{
   val pattern=Regex("(?m)^assign\\s+"+name+"\\s*=\\s*[^#\\r\\n]+")
   require(pattern.findAll(input).count()==1)
   return pattern.replace(input,"assign "+name+" = "+value+" ")
  }
  var p=source
  p=set(p,"avoid_toll",prefs.toll.toString())
  p=set(p,"avoid_motorways",prefs.motorway.toString())
  p=set(p,"avoid_unpaved",prefs.unpaved.toString())
  p=set(p,"vmax","130")
  p=set(p,"turnInstructionMode","3")
  p=RouteProfileTuning.apply(p,short,prefs.unpaved)
  p=p.replace("---context:way","assign drivenav_shortest = "+short+"\nassign drivenav_avoid_ferry = "+prefs.ferry+"\nassign processUnusedTags = true\nassign turnInstructionRoundabouts = true\n\n---context:way")
  require(p.contains("else if is_avoided_motorway then 10"))
  p=p.replace("else if is_avoided_motorway then 10","else if is_avoided_motorway then 10000\n  else if and drivenav_avoid_ferry route=ferry then 10000")
  val file=File(dir,"route-"+short+"-"+prefs.hashCode()+".brf")
  if(!file.isFile||file.readText()!=p)file.writeText(p);return file
 }
 suspend fun calculate(tree:Uri,from:RoutePoint,to:RoutePoint,prefs:RoutePrefs,onUpdate:(RouteBatch)->Unit={},single:Boolean=false,shortOnly:Boolean=false,reference:RawRouteReference?=null,heading:Int?=null,requireFree:Boolean=false,expectedGeneration:String?=null):RouteBatch=suspendCancellableCoroutine{cont->
  RouteContinuityArchive.prepare(context)
  val queuedAt=SystemClock.elapsedRealtime()
  val active=AtomicReference<RoutingEngine?>(null)
  cont.invokeOnCancellation{active.get()?.terminate()}
  executor.execute{
   if(!cont.isActive)return@execute
   val workerAt=SystemClock.elapsedRealtime()
   var setupMs=0L;var engineMs=0L;var reused=false;var fallback=false;var failure:RouteFailure?=null
   var dataLease:java.io.Closeable?=null
   var national:NationalRoutingSession?=null
   var roadContinuity:RouteContinuityArchive.Session?=null
   val result=try{
    val root=store.managedRoot(tree) ?: error("Installa le mappe da Mappe e dati offline: il motore usa i segmenti senza duplicarli.")
    dataLease=NationalRuntime.lease()
    national=NationalRuntime.acquire(context)
    val generation=national?.generation?.id
    require(RoutingGenerationPolicy.compatible(single,expectedGeneration,generation)){"Segmento cartografico cambiato: termina il viaggio prima di aggiornare"}
    val segments=national?.segments?.toFile()?:File(root,"routing")
    val routingRoot=segments.parentFile!!.canonicalPath
    roadContinuity=if(national!=null)RouteContinuityArchive.fromNational(requireNotNull(national))
                   else RouteContinuityArchive.open(context)
    require(from.valid()&&to.valid()&&from!=to){"Partenza e destinazione non valide"}
    for(point in listOf(from,to)){
     val file=File(segments,RoutingModels.segment(point))
     require(file.isFile && PhysicalFile.checkVersionIntegrity(file)==RoutingModels.LOOKUP_VERSION){"Segmento RD5 mancante o incompatibile"}
    }
    val dir=prepareDir()
    setupMs=SystemClock.elapsedRealtime()-workerAt
    val candidates=mutableListOf<RouteCandidate>();var partial=false
    var endpointRejection=RouteEndpointPolicy.Rejection()
    fun run(short:Boolean,p:RoutePrefs,alternative:Int=0,raw:RawRouteReference?=null,forceHeading:Boolean=true){
     if(!cont.isActive)return
     val rc=RoutingContext().apply{
      localFunction=profile(dir,p,short).absolutePath;memoryclass=64;setAlternativeIdx(alternative)
      driveNavContinuation=java.util.function.BiPredicate { track,hint ->
       cont.isActive&&(DriveNavHints.rawOrdinaryContinuation(hint)||DriveNavHints.noDrivableChoice(hint)||roadContinuity?.proven(track,hint)==true)
      }
      if(single&&forceHeading&&heading!=null&&heading in 0..359){startDirection=heading;forceUseStartDirection=true;driveNavWrongWayPenalty=FastReroutePolicy.WRONG_WAY_PENALTY}
      if(raw!=null)driveNavRawTrack=raw.track
     }
     val points=RoutingParamCollector().readPositions(doubleArrayOf(from.lon,to.lon),doubleArrayOf(from.lat,to.lat))
     val e=RoutingEngine(null,null,segments,points,rc);e.quite=true;active.set(e)
     if(!cont.isActive){e.terminate();active.set(null);return}
     val engineStart=SystemClock.elapsedRealtime()
     val timedOut=java.util.concurrent.atomic.AtomicBoolean(false)
     // Fast attempt is externally bounded even when upstream resets its own timer.
     val timer=when{raw!=null->watchdog.schedule({timedOut.set(true);e.terminate()},8L,TimeUnit.SECONDS);alternative>0->watchdog.schedule({timedOut.set(true);e.terminate()},15L,TimeUnit.SECONDS);else->null}
     try{
      e.doRun(if(raw!=null)6_000L else if(alternative>0)12_000L else 30_000L)
      val t=e.foundTrack
      if(!cont.isActive||timedOut.get()||e.errorMessage!=null||t==null||t.nodes.size !in 2..200_000||t.distance<=0||t.totalSeconds<=0){partial=true;failure=if(timedOut.get())RouteFailure.TIMEOUT else RoutingModels.classify(e.errorMessage);return}
      val route=t.nodes.map{RoutePoint(it.iLat/1e6-90.0,it.iLon/1e6-180.0)}
      if(route.any{!it.valid()}){partial=true;return}
      val rejection=RouteEndpointPolicy.assess(from,to,route.first(),route.last())
      if(rejection.rejected){endpointRejection=endpointRejection.combine(rejection);partial=true;failure=RouteFailure.NO_ROAD;return}
      val toll=RouteTollEvidence.evaluate(t.aggregateMessages(),t.distance)
      val paid=toll.paid;val complete=toll.complete
      if((p.toll&&(paid||toll.unresolvedCharge))||(requireFree&&(!complete||paid))){partial=true;failure=RouteFailure.NO_ROUTE;return}
      val linkTags=DriveNavHints.linkTags(t)
      val hints=DriveNavHints.read(t).mapNotNull{h->runCatching{RouteManeuver(h.index,h.endIndex,ManeuverKind.valueOf(h.kind),h.exit,roundaboutClockwise(route,h.index,h.endIndex,h.clockwise),roundaboutExitAngle(route,h.index,h.endIndex),motorwayExit(linkTags,h.index))}.getOrNull()}
      val nextRaw=e.foundRawTrack?.takeIf{!it.isDirty&&it.endPoint!=null&&it.nodes.size in 2..200_000}
      val retained=nextRaw?.let{RawRouteReference(routingRoot,to,p,short,it)}
      candidates.add(RouteCandidate(RoutePreview(route,t.distance,t.totalSeconds,t.nodes.map{it.time},hints,linkTags.map{RoadIntelligence.limit(it)}),paid,complete,if(short)"distance" else "time",retained,generation))
      failure=null
      if(raw!=null)reused=rc.driveNavReferenceUsed
     }finally{
      timer?.cancel(false)
      val elapsed=SystemClock.elapsedRealtime()-engineStart
      engineMs+=elapsed;active.compareAndSet(e,null)
      if(single)android.util.Log.d("DriveNavReroute","engineAttempt="+(if(raw!=null)"reference" else if(forceHeading&&heading!=null)"heading" else "full")+" ms="+elapsed+" timeout="+timedOut.get()+" acceptedCandidate="+candidates.isNotEmpty()+" failure="+failure)
     }
    }
    val reusable=reference?.takeIf{single&&it.root==routingRoot&&it.target==to&&it.short==shortOnly&&!it.track.isDirty&&
     (it.prefs==prefs||(requireFree&&prefs.toll&&it.prefs==prefs.copy(toll=false)))}
    if(reusable!=null){
     run(shortOnly,reusable.prefs,raw=reusable)
     if(candidates.isEmpty()&&cont.isActive){
       fallback=true;run(shortOnly,prefs)
       if(heading!=null&&candidates.isEmpty()&&cont.isActive&&failure in setOf(RouteFailure.NO_ROUTE,RouteFailure.TIMEOUT))run(shortOnly,prefs,forceHeading=false)
     }
    }else{
     run(if(single)shortOnly else false,prefs)
     if(single&&heading!=null&&candidates.isEmpty()&&cont.isActive&&failure in setOf(RouteFailure.NO_ROUTE,RouteFailure.TIMEOUT)){
      fallback=true;run(shortOnly,prefs,forceHeading=false)
     }
    }
    if(!single){
     if(cont.isActive&&candidates.isNotEmpty())onUpdate(RouteBatch(RouteChoices.select(candidates,true),partial=true))
     run(true,prefs)
     if(cont.isActive&&candidates.isNotEmpty())onUpdate(RouteBatch(RouteChoices.select(candidates,true),partial=true))
     // Do not spend another 30s if the natural choices already include a verified free route.
     if(!prefs.toll&&candidates.any{it.paid}&&candidates.none{!it.paid&&it.tagsComplete})run(false,prefs.copy(toll=true))
     if(cont.isActive&&candidates.isNotEmpty())onUpdate(RouteBatch(RouteChoices.select(candidates,true),partial=true))
     // Bounded diversity search: retain baseline winners, never run extra alternatives during reroute.
     if(cont.isActive&&candidates.isNotEmpty())run(false,prefs,alternative=1)
     if(cont.isActive&&candidates.isNotEmpty())onUpdate(RouteBatch(RouteChoices.select(candidates,true),partial=true))
     if(cont.isActive&&candidates.isNotEmpty()&&RouteChoices.select(candidates).size<3)run(true,prefs,alternative=1)
    }
    val choices=RouteChoices.select(candidates,partial||single)
    RouteBatch(choices,RouteEndpointPolicy.failureMessage(endpointRejection,choices.isNotEmpty()),partial)
   }catch(e:Exception){RouteBatch(emptyList(),if(e is IllegalStateException || e is IllegalArgumentException)e.message?.takeIf{it.startsWith("Installa")||it.startsWith("Segmento")||it.startsWith("Partenza")} ?: "Calcolo non riuscito. Controlla libreria e preferenze." else "Calcolo non riuscito. Controlla libreria e preferenze.")}
   catch(_:OutOfMemoryError){RouteBatch(emptyList(),"Memoria insufficiente per il calcolo")}
   catch(_:LinkageError){RouteBatch(emptyList(),"Motore di calcolo non disponibile")}
   finally{try{roadContinuity?.close()}finally{try{national?.close()}finally{dataLease?.close()}}}
   val timing=RoutingTiming(workerAt-queuedAt,setupMs,engineMs,SystemClock.elapsedRealtime()-queuedAt,reused,fallback,failure)
   if(cont.isActive)cont.resumeWith(Result.success(result.copy(timing=timing)))
  }
 }
}

private fun roundaboutExitAngle(points:List<RoutePoint>,start:Int,end:Int):Float{
 if(start<=0||end>=points.lastIndex||end<=start)return Float.NaN
 return MotionPolicy.interpolateAngle(0.0,RouteGeometry.bearing(points[end],points[end+1])-RouteGeometry.bearing(points[start-1],points[start]),1.0).toFloat()
}

private fun roundaboutClockwise(points:List<RoutePoint>,start:Int,end:Int,fallback:Boolean):Boolean{
 if(start<0||end>points.lastIndex||end-start<2)return fallback
 var turn=0.0
 for(i in start+1 until end){
  val a=RouteGeometry.bearing(points[i-1],points[i]);val b=RouteGeometry.bearing(points[i],points[i+1])
  turn+=MotionPolicy.interpolateAngle(0.0,b-a,1.0)
 }
 return if(kotlin.math.abs(turn)>10)turn>0 else fallback
}

private fun motorwayExit(tags:List<String?>,index:Int):Boolean{
 val before=tags.getOrNull(index-1).orEmpty().split(' ')
 val after=tags.getOrNull(index).orEmpty().split(' ')
 return "highway=motorway" in before && "highway=motorway_link" in after
}
