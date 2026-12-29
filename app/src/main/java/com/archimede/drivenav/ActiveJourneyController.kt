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
 private val roadFixes=RoadFixWindow()
 private var closed=false
 private var active=true
 private var preview:RoutePreview?=null
 private var tracker:RouteProgressTracker?=null
 private var terminalGeometry:RouteGeometry?=null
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
 private val alertedCameras=HashSet<Long>()
 private var cameraPoints=emptyList<CameraCandidate>()
 private var cameraCentre:RoutePoint?=null
 private var cameraJob:Job?=null
 fun soundChanged(){voice.stop()}
 private fun loadCameras(at:RoutePoint){
  if(cameraJob?.isActive==true||cameraCentre?.let{ArrivalPolicy.distance(it,at)<400}==true)return
  cameraJob=scope.launch{
   val found=withContext(Dispatchers.IO){runCatching{
    LocalCameraArchive.viewport(LocalCameraDownload.directory(app),at.lat-.012,at.lon-.017,at.lat+.012,at.lon+.017).mapNotNull{row->
     val kind=when(row.type){"fixed"->CameraCandidateKind.FIXED;"average"->CameraCandidateKind.AVERAGE;"red_light"->CameraCandidateKind.RED_LIGHT;else->null}
     kind?.let{CameraCandidate(row.id,row.lat,row.lon,it)}
    }
   }.getOrDefault(emptyList())}
   cameraPoints=found;cameraCentre=at
  }
 }
 private fun cameraCheck(route:RoutePreview,along:Double,fix:GpsFix){
  loadCameras(RoutePoint(fix.lat,fix.lon))
  val radius=CameraAlertPolicy.radius(fix.speed)
  // Visual notice in every sound mode, until the point is passed.
  state.cameraAhead.value=CameraAlertPolicy.ahead(route.points,along,cameraPoints,radius)
  if(!store.navSound().cameras||reminderPending)return
  val next=CameraAlertPolicy.ahead(route.points,along,cameraPoints,radius,alertedCameras)?:return
  if(voice.alert(CameraAlertPolicy.phrase(next),store.speedAlertVolume())){alertedCameras.add(next.id);ProblemLog.add("camera-alert,metres="+next.metres)}
 }
 private fun selected()=state.routes.value.getOrNull(state.chosen.intValue)?.route?.preview
 fun start(){
  monitor.claim(this,true)
  state.rerouteTiming.value=null
  state.routes.value.getOrNull(state.chosen.intValue)?.route?.let{choice->DriveRouter(app,store).warm(choice.reference?.prefs?:request.prefs,choice.origin=="distance")}
  if(reminderPending)scope.launch{
   try{repeat(20){
    if(voice.ready){if(store.navSound().guidance)voice.speak("Accendi i fari e allaccia le cinture.",request.volume);return@launch}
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
   preview=route;tracker=RouteProgressTracker(route);terminalGeometry=RouteGeometry(route.points);deviation=DeviationEvidence();arrival=ArrivalEvidence()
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
 private suspend fun process(fix:GpsFix?){
  roadFixes.offer(fix,SystemClock.elapsedRealtimeNanos())
  if(fix!=null)ProblemLog.fix(fix)
  val route=selected()?:return
  val t=trackerFor(route)
  if(fix==null||fix.accuracy>35f){
   state.cameraAhead.value=null
   deviation=DeviationEvidence();arrival=ArrivalEvidence();warning=SpeedWarning();state.progressState.value=ProgressState.WAITING
   return
  }
  val before=state.routeProgress.value
  if(before!=null&&fix.elapsedNanos<=before.elapsedNanos)return
  if(GpsPolicy.fresh(fix,SystemClock.elapsedRealtimeNanos())==null){
   deviation=DeviationEvidence();arrival=ArrivalEvidence();warning=SpeedWarning();state.progressState.value=ProgressState.WAITING
   return
  }
  val (matched,clear)=withContext(Dispatchers.Default){val m=t.match(fix,before);m to (m==null&&t.clearDeviation(fix,before))}
  if(!active||selected()!==route)return
  if(matched==null){
   state.cameraAhead.value=null
   val endpoint=route.points.lastOrNull()
   val target=RoutePoint(request.target.lat,request.target.lon)
   if(endpoint!=null){
    arrival=arrival.observeTerminalApproach(fix,before,terminalGeometry?.let{ArrivalPolicy.terminalAnchor(before,it)}==true,endpoint,target,SystemClock.elapsedRealtimeNanos())
    if(arrival.confirmed){
     android.util.Log.d("DriveNavArrival","confirmed=terminal-evidence")
     arrive(ArrivalPolicy.distance(endpoint,target)<=60);return
    }
    if(arrival.count>0){
     // Terminal evidence has precedence over deviation, without fabricating a
     // match. Cancel outstanding results before they can replace the endpoint.
     if(state.routeBusy.value){state.routeGeneration.intValue++;state.routeJob.value?.cancel();state.routeBusy.value=false}
     state.routeError.value=null;state.progressState.value=ProgressState.VERIFYING
     deviation=DeviationEvidence();warning=SpeedWarning()
     return
    }
   }
   deviation=if(SystemClock.elapsedRealtimeNanos()-fix.elapsedNanos<=3_000_000_000L)deviation.observe(fix.elapsedNanos,fix.accuracy,clear)else DeviationEvidence()
   state.progressState.value=if(deviation.confirmed)ProgressState.OFF_ROUTE else ProgressState.VERIFYING
   arrival=ArrivalEvidence();warning=SpeedWarning()
   if(state.progressState.value==ProgressState.OFF_ROUTE&&!state.routeBusy.value&&SystemClock.elapsedRealtime()-lastReroute>=retryDelay)reroute()
   return
  }
  val recovered=state.progressState.value in setOf(ProgressState.OFF_ROUTE,ProgressState.VERIFYING)
  if(state.routeBusy.value&&recovered){
   state.routeGeneration.intValue++;state.routeJob.value?.cancel();state.routeBusy.value=false;state.routeError.value=null
  }
  deviation=DeviationEvidence();rerouteFailures=0;retryDelay=5_000L;state.routeProgress.value=matched;state.progressState.value=ProgressState.ON_ROUTE
  if(recovered||state.routeError.value=="Verifica posizione non riuscita")state.routeError.value=null
  if(matched.elapsedNanos!=fix.elapsedNanos)return
  val endpoint=route.points.lastOrNull()?:return
  arrival=arrival.observe(fix,matched,endpoint,SystemClock.elapsedRealtimeNanos())
  if(arrival.confirmed){
   val near=ArrivalPolicy.distance(endpoint,RoutePoint(request.target.lat,request.target.lon))<=60
   android.util.Log.d("DriveNavArrival","confirmed=matched-evidence")
   arrive(near);return
  }
  if(state.routeBusy.value)return
  val raw=t.maneuver(matched)
  val maneuver=raw?.let{it.copy(hint=it.hint.copy(highway=if(exitIndex==it.hint.index)exit else null))}
  val currentGuidance=guidance
  val prompt=if(request.voiceEnabled&&store.navSound().guidance&&!reminderPending&&!voice.busy)currentGuidance.candidate(maneuver,fix.speed)else null
  fun speakPrompt(){if(prompt!=null&&!voice.busy)voice.speak(prompt.text,request.volume,onCompleted={if(guidance===currentGuidance)currentGuidance.mark(prompt)})}
  // Near maneuvers retain priority; advance prompts yield to mature speed warnings.
  if(prompt?.stage==2)speakPrompt()
  val limit=t.limit(matched)
  val warningSpeed=SpeedAdvisoryPolicy.freshSpeed(fix,SystemClock.elapsedRealtimeNanos())
  cameraCheck(route,matched.along,fix)
  if(store.speedWarning()&&store.navSound().guidance&&!reminderPending){
   val approximate=store.approximateSpeedWarning()
   val volume=store.speedAlertVolume()
   val mode=store.speedAlertMode()
   if(warning.observe(limit,warningSpeed,fix.elapsedNanos,approximate,voice.canWarn(mode,volume))){
    val currentWarning=warning
    if(!voice.warn(mode,limit?.approximate==true,volume,onFailed={if(warning===currentWarning)currentWarning.retryUnspoken()}))currentWarning.retryUnspoken()
   }
  }else warning=SpeedWarning()
  if(prompt?.stage!=2)speakPrompt()
 }
 fun reroute(){
  val startNanos=SystemClock.elapsedRealtimeNanos()
  val from=GpsPolicy.fresh(monitor.reading.fix,startNanos)?.takeIf{startNanos-it.elapsedNanos<=3_000_000_000L}?:return
  val previous=state.routes.value.getOrNull(state.chosen.intValue)?.route?:return
  if(!active||state.routeBusy.value||from.accuracy>25f)return
  lastReroute=SystemClock.elapsedRealtime()
  ProblemLog.add("reroute-start,failures="+rerouteFailures+",heading="+FastReroutePolicy.heading(from)+",destination="+request.target.lat+","+request.target.lon)
  if(request.voiceEnabled&&store.navSound().guidance&&state.routeError.value==null)voice.speak("Ricalcolo del percorso.",request.volume,true)
  val requireFree=!previous.paid&&previous.tagsComplete
  val prefs=if(requireFree)request.prefs.copy(toll=true)else request.prefs
  val heading=FastReroutePolicy.heading(from)
  val detectionMs=if(deviation.first>0)((startNanos-deviation.first)/1_000_000L).coerceAtLeast(0L)else 0L
  val gpsAgeMs=(startNanos-from.elapsedNanos)/1_000_000L
  val generation=++state.routeGeneration.intValue
  state.routeBusy.value=true;state.routeError.value=null
  state.routeJob.value=scope.launch{
   try{
    val result=DriveRouter(app,store).calculate(request.tree,RoutePoint(from.lat,from.lon),RoutePoint(request.target.lat,request.target.lon),prefs,single=true,shortOnly=previous.origin=="distance",reference=previous.reference.takeIf{JourneyFeedbackPolicy.reuseReference(rerouteFailures)},heading=heading,requireFree=requireFree,expectedGeneration=previous.generation)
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
     val attachStart=SystemClock.elapsedRealtime()
     var used=recent
     var attempts=0
     var validated:RouteProgress?=null
     if(candidateTracker!=null&&used!=null){validated=attach(used,now);attempts++}
     // Coalesce newer GPS fixes during the bounded attachment window. Never
     // recalculate a route merely because the fix changed while validating.
     while(active&&generation==state.routeGeneration.intValue&&candidateTracker!=null){
      val latest=monitor.reading.fix
      val clock=SystemClock.elapsedRealtimeNanos()
      if(!RerouteAcceptance.retry(attempts,SystemClock.elapsedRealtime()-attachStart,used?.elapsedNanos,latest?.elapsedNanos,clock,validated?.elapsedNanos))break
      val nextFix=GpsPolicy.fresh(latest,clock)?.takeIf{it.accuracy<=25f}?:break
      used=nextFix;attempts++
      validated=attach(nextFix,clock)
     }
     val accepted=validated?.takeIf{RerouteAcceptance.fresh(it.elapsedNanos,monitor.reading.fix?.elapsedNanos,SystemClock.elapsedRealtimeNanos())}
     if(active&&generation==state.routeGeneration.intValue){
      val metrics=RerouteTiming(detectionMs,gpsAgeMs,result.timing,SystemClock.elapsedRealtime()-validationStart,(SystemClock.elapsedRealtimeNanos()-startNanos)/1_000_000L,accepted!=null)
      state.rerouteTiming.value=metrics
      android.util.Log.d("DriveNavReroute",metrics.summary())
      ProblemLog.add("reroute-result,candidate="+(next!=null)+",accepted="+(accepted!=null)+","+next?.points?.take(20)?.joinToString(";"){it.lat.toString()+" "+it.lon})
      if(choice!=null&&next!=null&&accepted!=null){
       preview=next;tracker=candidateTracker;terminalGeometry=RouteGeometry(next.points);deviation=DeviationEvidence();arrival=ArrivalEvidence();guidance=VoiceGuidance();warning=SpeedWarning();exit=null;exitIndex=null
       state.trackedPreview=next;state.routeProgress.value=accepted;state.progressState.value=ProgressState.ON_ROUTE
       state.routes.value=listOf(choice);state.chosen.intValue=0;state.routePartial.value=result.partial;state.routeError.value=null
       rerouteFailures=0;retryDelay=5_000L
      }else if(state.progressState.value!=ProgressState.ON_ROUTE){
       rerouteFailures=(rerouteFailures+1).coerceAtMost(10)
       retryDelay=JourneyFeedbackPolicy.retryDelay(next!=null,rerouteFailures)
       state.routeError.value=when{
        next==null->"Nessun nuovo percorso disponibile · riprovo"
        used==null->"GPS non disponibile · riprovo"
        validated==null->"Nuovo percorso non agganciato · riprovo"
        else->"Posizione cambiata durante il ricalcolo · riprovo"
       }
       val car=recent?.let{RoutePoint(it.lat,it.lon)}
       if(choice!=null&&next!=null&&candidateTracker!=null&&RouteAdoptionPolicy.adopt(rerouteFailures,car,next.points.firstOrNull())){
        preview=next;tracker=candidateTracker;terminalGeometry=RouteGeometry(next.points);deviation=DeviationEvidence();arrival=ArrivalEvidence();guidance=VoiceGuidance();warning=SpeedWarning();exit=null;exitIndex=null
        state.trackedPreview=next;state.routeProgress.value=null;state.progressState.value=ProgressState.OFF_ROUTE
        state.routes.value=listOf(choice);state.chosen.intValue=0;state.routePartial.value=result.partial
        state.routeError.value=RouteAdoptionPolicy.MESSAGE
        retryDelay=RouteAdoptionPolicy.RETRY_DELAY_MS
        ProblemLog.add("reroute-adopted-unattached")
        if(request.voiceEnabled&&store.navSound().guidance)voice.speak("Raggiungi il percorso evidenziato.",request.volume,true)
       }
       android.util.Log.d("DriveNavReroute","attempt="+rerouteFailures+" candidate="+(next!=null)+" matched="+(validated!=null)+" retryMs="+retryDelay+" accepted="+(accepted!=null))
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
  active=false;roadFixes.clear();monitor.release(this);state.endJourney()
  val title=if(near)"Sei arrivato!" else "Fine del percorso"
  val text=if(near)"Sei arrivato a destinazione." else "Sei arrivato al termine del percorso, vicino alla destinazione."
  state.arrivalNotice.value=ArrivalNotice(title,request.target.name,SystemClock.elapsedRealtime()+5000L)
  val spoken=request.voiceEnabled&&store.navSound().guidance&&voice.speak(text,request.volume,true)
  scope.launch{
   if(spoken)withTimeoutOrNull(8000){while(voice.busy)delay(100)}
   finish()
  }
 }
 fun end(){if(closed)return;active=false;state.endJourney();state.arrivalNotice.value=null;finish()}
 fun close(){if(closed)return;closed=true;active=false;roadFixes.clear();scope.cancel();monitor.release(this);voice.close()}
}
