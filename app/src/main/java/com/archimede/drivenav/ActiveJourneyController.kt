package com.archimede.drivenav

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

/** Single owner of live tracking, reroute, TTS and arrival, independent of UI. */
internal class ActiveJourneyController(
 context:Context,private val request:JourneyRequest,private val state:RouteState,private val finish:()->Unit
){
 private val app=context.applicationContext
 private val store=LibraryStore(app)
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 private val monitor=NavigationGps.monitor(app)
 private val voice=OfflineVoice(app)
 private var sharedRoad:com.archimede.roadshared.SharedRoadProbe?=null
 private val roadFixes=RoadFixWindow()
 private var closed=false
 private var active=true
 private var preview:RoutePreview?=null
 private var tracker:RouteProgressTracker?=null
 private var deviation=DeviationEvidence()
 private var arrival=ArrivalEvidence()
 private var guidance=VoiceGuidance()
 private var warning=SpeedWarning()
 private var lastReroute=-60_000L
 private var rerouteFailures=0
 private var retryDelay=5_000L
 private var exitIndex:Int?=null
 private var exit:HighwayExit?=null
 private var reminderPending=request.reminder
 private fun selected()=state.routes.value.getOrNull(state.chosen.intValue)?.route?.preview
 fun start(){
  state.sharedRoadStats.value=com.archimede.roadshared.SharedRoadStats()
  monitor.claim(this,true)
  state.rerouteTiming.value=null
  state.routes.value.getOrNull(state.chosen.intValue)?.route?.let{choice->DriveRouter(app,store).warm(choice.reference?.prefs?:request.prefs,choice.origin=="distance")}
  if(reminderPending)scope.launch{
   try{repeat(20){
    if(voice.ready){voice.speak("Accendi i fari e allaccia le cinture.",request.volume);return@launch}
    delay(200)
   }}finally{reminderPending=false}
  }
  scope.launch{
   monitor.fixes.collectLatest{fix->if(active){
    try{process(fix)}catch(e:CancellationException){throw e}catch(_:Exception){deviation=DeviationEvidence();arrival=ArrivalEvidence();state.progressState.value=ProgressState.WAITING;state.routeError.value="Verifica posizione non riuscita"}
   }}
  }
 }
 private fun trackerFor(route:RoutePreview):RouteProgressTracker{
  if(preview!==route){
   preview=route;tracker=RouteProgressTracker(route);deviation=DeviationEvidence();arrival=ArrivalEvidence()
   guidance=VoiceGuidance();warning=SpeedWarning();exit=null;exitIndex=null
  }
  if(state.trackedPreview!==route){state.trackedPreview=route;state.routeProgress.value=null;state.progressState.value=ProgressState.WAITING}
  return requireNotNull(tracker)
 }
 fun highwayExit(route:RoutePreview?,index:Int?,value:HighwayExit?){
  if(active&&route===preview&&index!=null&&tracker?.maneuver(state.routeProgress.value)?.hint?.index==index){
   exitIndex=index;exit=value
  }
 }
 private fun sharedSample(fix:GpsFix?,legacy:Int?){
  if(!store.sharedRoadTest()){sharedRoad?.close();sharedRoad=null;return}
  val probe=sharedRoad?:com.archimede.roadshared.SharedRoadProbe(app){a,b,c,d->state.sharedRoadStats.value=state.sharedRoadStats.value.add(a,b,c,d)}.also{sharedRoad=it}
  probe.offer(fix?.let{com.archimede.roadshared.SharedRoadFix(it.lat,it.lon,it.accuracy.toDouble(),it.elapsedNanos/1000000L,it.bearing?.toDouble()?.takeIf{v->it.bearingAccuracy?.let{a->a in 0f..30f}==true&&v.isFinite()},it.speed?.toDouble()?.takeIf{v->v.isFinite()&&v>=0})},legacy)
 }
 private suspend fun process(fix:GpsFix?){
  roadFixes.offer(fix,SystemClock.elapsedRealtimeNanos())
  val route=selected()?:return
  val t=trackerFor(route)
  if(fix==null||fix.accuracy>35f){
   sharedSample(null,null)
   deviation=DeviationEvidence();arrival=ArrivalEvidence();warning=SpeedWarning();state.progressState.value=ProgressState.WAITING
   return
  }
  val before=state.routeProgress.value
  if(before!=null&&fix.elapsedNanos<=before.elapsedNanos)return
  if(GpsPolicy.fresh(fix,SystemClock.elapsedRealtimeNanos())==null){
   sharedSample(null,null)
   deviation=DeviationEvidence();arrival=ArrivalEvidence();warning=SpeedWarning();state.progressState.value=ProgressState.WAITING
   return
  }
  val (matched,clear)=withContext(Dispatchers.Default){val m=t.match(fix,before);m to (m==null&&t.clearDeviation(fix,before))}
  if(!active||selected()!==route)return
  if(matched==null){
   sharedSample(fix,null)
   deviation=deviation.observe(fix.elapsedNanos,fix.accuracy,clear)
   state.progressState.value=if(deviation.confirmed)ProgressState.OFF_ROUTE else ProgressState.VERIFYING
   arrival=ArrivalEvidence();warning=SpeedWarning()
   if(state.progressState.value==ProgressState.OFF_ROUTE&&!state.routeBusy.value&&SystemClock.elapsedRealtime()-lastReroute>=retryDelay)reroute()
   return
  }
  if(state.routeBusy.value&&state.progressState.value in setOf(ProgressState.OFF_ROUTE,ProgressState.VERIFYING)){
   state.routeGeneration.intValue++;state.routeJob.value?.cancel();state.routeBusy.value=false;state.routeError.value=null
  }
  deviation=DeviationEvidence();rerouteFailures=0;retryDelay=5_000L;state.routeProgress.value=matched;state.progressState.value=ProgressState.ON_ROUTE
  if(state.routeError.value=="Verifica posizione non riuscita")state.routeError.value=null
  if(matched.elapsedNanos!=fix.elapsedNanos||state.routeBusy.value)return
  val endpoint=route.points.lastOrNull()?:return
  arrival=arrival.observe(fix,matched,endpoint,SystemClock.elapsedRealtimeNanos())
  if(arrival.confirmed){
   val near=ArrivalPolicy.distance(endpoint,RoutePoint(request.target.lat,request.target.lon))<=60
   arrive(near);return
  }
  val raw=t.maneuver(matched)
  val maneuver=raw?.let{it.copy(hint=it.hint.copy(highway=if(exitIndex==it.hint.index)exit else null))}
  if(request.voiceEnabled&&!reminderPending&&!voice.busy){
   val currentGuidance=guidance
   currentGuidance.candidate(maneuver,fix.speed)?.let{prompt->voice.speak(prompt.text,request.volume,onCompleted={if(guidance===currentGuidance)currentGuidance.mark(prompt)})}
  }
  val limit=t.limit(matched)
  sharedSample(fix,limit?.kmh)
  val warningSpeed=SpeedAdvisoryPolicy.freshSpeed(fix,SystemClock.elapsedRealtimeNanos())
  if(store.speedWarning()&&!reminderPending){
   val approximate=store.approximateSpeedWarning()
   val volume=store.voiceVolume()
   if(warning.observe(limit,warningSpeed,fix.elapsedNanos,approximate,!voice.busy&&voice.ready&&volume>0f)){
    if(!voice.speak(if(limit?.approximate==true)"Velocità superiore al limite indicativo." else "Limite cartografico superato.",volume))warning.retryUnspoken()
   }
  }else warning=SpeedWarning()
 }
 fun reroute(){
  val startNanos=SystemClock.elapsedRealtimeNanos()
  val from=GpsPolicy.fresh(monitor.reading.fix,startNanos)?.takeIf{startNanos-it.elapsedNanos<=3_000_000_000L}?:return
  val previous=state.routes.value.getOrNull(state.chosen.intValue)?.route?:return
  if(!active||state.routeBusy.value||from.accuracy>25f)return
  lastReroute=SystemClock.elapsedRealtime()
  if(request.voiceEnabled&&state.routeError.value==null)voice.speak("Ricalcolo del percorso.",request.volume,true)
  val requireFree=!previous.paid&&previous.tagsComplete
  val prefs=if(requireFree)request.prefs.copy(toll=true)else request.prefs
  val heading=FastReroutePolicy.heading(from).takeIf{rerouteFailures==0}
  val detectionMs=if(deviation.first>0)((startNanos-deviation.first)/1_000_000L).coerceAtLeast(0L)else 0L
  val gpsAgeMs=(startNanos-from.elapsedNanos)/1_000_000L
  val generation=++state.routeGeneration.intValue
  state.routeBusy.value=true;state.routeError.value=null
  state.routeJob.value=scope.launch{
   try{
    val result=DriveRouter(app,store).calculate(request.tree,RoutePoint(from.lat,from.lon),RoutePoint(request.target.lat,request.target.lon),prefs,single=true,shortOnly=previous.origin=="distance",reference=previous.reference,heading=heading,requireFree=requireFree)
    val validationStart=SystemClock.elapsedRealtime()
    if(active&&generation==state.routeGeneration.intValue){
     val choice=result.choices.firstOrNull();val next=choice?.route?.preview
     val now=SystemClock.elapsedRealtimeNanos()
     val recent=GpsPolicy.fresh(monitor.reading.fix,now)?.takeIf{now-it.elapsedNanos<=3_000_000_000L}
     val candidateTracker=if(next!=null)withContext(Dispatchers.Default){RouteProgressTracker(next)}else null
     suspend fun attach(fix:GpsFix,clock:Long):RouteProgress?{
      val history=roadFixes.snapshot(fix,clock)
      return withContext(Dispatchers.Default){
       candidateTracker?.match(fix,null)?:next?.let{AdaptiveRoadMatching.recover(it,history,clock)}
      }
     }
     var validated=if(candidateTracker!=null&&recent!=null)attach(recent,now)else null
     // If GPS advanced during validation, retry once using fresh evidence, never wider tolerances.
     val later=monitor.reading.fix
     val laterNow=SystemClock.elapsedRealtimeNanos()
     if(candidateTracker!=null&&later!=null&&later.elapsedNanos>(recent?.elapsedNanos?:0L)&&
      GpsPolicy.fresh(later,laterNow)!=null&&laterNow-later.elapsedNanos<=3_000_000_000L&&
      (validated?.let{later.elapsedNanos-it.elapsedNanos>1_500_000_000L}?:true)){
      validated=attach(later,laterNow)
     }
     val accepted=validated?.takeIf{RerouteAcceptance.fresh(it.elapsedNanos,monitor.reading.fix?.elapsedNanos,SystemClock.elapsedRealtimeNanos())}
     if(active&&generation==state.routeGeneration.intValue){
      val metrics=RerouteTiming(detectionMs,gpsAgeMs,result.timing,SystemClock.elapsedRealtime()-validationStart,(SystemClock.elapsedRealtimeNanos()-startNanos)/1_000_000L,accepted!=null)
      state.rerouteTiming.value=metrics
      android.util.Log.d("DriveNavReroute",metrics.summary())
      if(choice!=null&&next!=null&&accepted!=null){
       preview=next;tracker=candidateTracker;deviation=DeviationEvidence();arrival=ArrivalEvidence();guidance=VoiceGuidance();warning=SpeedWarning();exit=null;exitIndex=null
       state.trackedPreview=next;state.routeProgress.value=accepted;state.progressState.value=ProgressState.ON_ROUTE
       state.routes.value=listOf(choice);state.chosen.intValue=0;state.routePartial.value=result.partial;state.routeError.value=null
       rerouteFailures=0;retryDelay=5_000L
      }else if(state.progressState.value!=ProgressState.ON_ROUTE){
       rerouteFailures=(rerouteFailures+1).coerceAtMost(10)
       retryDelay=JourneyFeedbackPolicy.retryDelay(next!=null,rerouteFailures)
       state.routeError.value=when{
        next==null->"Nessun nuovo percorso disponibile · riprovo"
        recent==null&&later==null->"GPS non disponibile · riprovo"
        validated==null->"Nuovo percorso non agganciato · riprovo"
        else->"Posizione cambiata durante il ricalcolo · riprovo"
       }
       android.util.Log.d("DriveNavReroute","candidate="+(next!=null)+" matched="+(validated!=null)+" retryMs="+retryDelay)
      }
     }
    }
   }catch(e:CancellationException){throw e}
   catch(_:Exception){if(active&&generation==state.routeGeneration.intValue){rerouteFailures=(rerouteFailures+1).coerceAtMost(10);retryDelay=JourneyFeedbackPolicy.retryDelay(false,rerouteFailures);state.routeError.value="Ricalcolo non riuscito · riprovo"}}
   finally{if(generation==state.routeGeneration.intValue){state.routeBusy.value=false;lastReroute=SystemClock.elapsedRealtime()}}
  }
 }
 private fun arrive(near:Boolean){
  if(!active)return
  active=false;roadFixes.clear();sharedRoad?.close();sharedRoad=null;monitor.release(this);state.endJourney()
  val title=if(near)"Sei arrivato!" else "Fine del percorso"
  val text=if(near)"Sei arrivato a destinazione." else "Sei arrivato al termine del percorso, vicino alla destinazione."
  state.arrivalNotice.value=ArrivalNotice(title,request.target.name,SystemClock.elapsedRealtime()+5000L)
  val spoken=request.voiceEnabled&&voice.speak(text,request.volume,true)
  scope.launch{
   if(spoken)withTimeoutOrNull(8000){while(voice.busy)delay(100)}
   finish()
  }
 }
 fun end(){if(closed)return;active=false;state.endJourney();state.arrivalNotice.value=null;finish()}
 fun close(){if(closed)return;closed=true;active=false;roadFixes.clear();scope.cancel();sharedRoad?.close();sharedRoad=null;monitor.release(this);voice.close()}
}
