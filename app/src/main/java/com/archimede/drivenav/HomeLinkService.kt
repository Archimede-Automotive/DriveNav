package com.archimede.drivenav

import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.*
import android.view.Surface
import java.security.MessageDigest
import java.time.ZonedDateTime
import kotlinx.coroutines.*

/** Bound service for DriveHome only. Read-only view of navigation: it cannot start,
 * change or stop a journey. No work happens unless a verified client is visible. */
class HomeLinkService:Service(){
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 private val gpsToken=Any()
 private var client:Messenger?=null
 private var death:IBinder.DeathRecipient?=null
 private var renderer:HomeMapRenderer?=null
 private var ticker:Job?=null
 private var visible=true
 private var theme="auto"
 private var sequence=0L
 private var solar:SolarDay?=null
 private var tracked:RoutePreview?=null
 private var tracker:RouteProgressTracker?=null
 private var streets:Pair<String?,String?> = null to null
 private var streetKey:StreetKey?=null
 private var streetGeneration=0
 private val store by lazy{LibraryStore(this)}

 private val incoming=Messenger(object:Handler(Looper.getMainLooper()){
  override fun handleMessage(msg:Message){
   // Identity comes from the Binder transaction, never from the message content.
   val reply=msg.replyTo
   if(!trusted(msg.sendingUid)){runCatching{reply?.send(failure("UNAUTHORIZED"))};return}
   val data=msg.data.apply{classLoader=Surface::class.java.classLoader}
   if(msg.what==HomeLink.MSG_HELLO){if(reply!=null)hello(reply,data);return}
   if(client==null||(reply!=null&&reply.binder!==client?.binder))return
   when(msg.what){
    HomeLink.MSG_ATTACH_SURFACE->attach(data)
    HomeLink.MSG_DETACH_SURFACE->{renderer?.close();renderer=null}
    HomeLink.MSG_SET_THEME->{theme=data.getString("theme")?:"auto";renderer?.setDark(dark())}
    HomeLink.MSG_SET_VISIBLE->setVisible(data.getBoolean("visible",true))
    HomeLink.MSG_GESTURE->renderer?.gesture(data.getFloat("dx",0f),data.getFloat("dy",0f),data.getFloat("scale",1f),data.getBoolean("recenter",false),SystemClock.elapsedRealtime())
    HomeLink.MSG_BYE->release()
   }
  }
 })
 override fun onBind(intent:Intent?):IBinder?=if(intent?.action==HomeLink.ACTION)incoming.binder else null
 override fun onUnbind(intent:Intent?):Boolean{release();return false}
 override fun onDestroy(){release();scope.cancel();super.onDestroy()}

 private fun trusted(uid:Int):Boolean{
  if(uid<0)return false
  val packages=packageManager.getPackagesForUid(uid)?.toList()?:return false
  return HomeLinkPolicy.authorized(packages){name->signers(name)}
 }
 @Suppress("DEPRECATION")
 private fun signers(name:String):List<String> =runCatching{
  val found=if(Build.VERSION.SDK_INT>=28)packageManager.getPackageInfo(name,PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
   else packageManager.getPackageInfo(name,PackageManager.GET_SIGNATURES).signatures
  found.orEmpty().map{s->MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}}
 }.getOrDefault(emptyList())

 private fun failure(code:String):Message=Message.obtain(null,HomeLink.MSG_ERROR).apply{data=Bundle().apply{putString("code",code);putInt("protocol",HomeLink.VERSION)}}

 private fun hello(reply:Messenger,data:Bundle){
  if(data.getInt("protocol",0)!=HomeLink.VERSION){runCatching{reply.send(failure("UNSUPPORTED_PROTOCOL"))};return}
  release()
  val recipient=IBinder.DeathRecipient{scope.launch{if(client?.binder===reply.binder)release()}}
  if(runCatching{reply.binder.linkToDeath(recipient,0)}.isFailure)return
  client=reply;death=recipient;visible=true;theme=data.getString("theme")?:"auto";sequence=0
  val welcome=Message.obtain(null,HomeLink.MSG_WELCOME)
  welcome.data=Bundle().apply{
   putInt("protocol",HomeLink.VERSION)
   @Suppress("DEPRECATION")
   putString("appVersion",packageManager.getPackageInfo(packageName,0).versionName)
   putLong("intervalMs",HomeLink.INTERVAL_MS);putLong("staleMs",HomeLink.STALE_MS)
  }
  if(runCatching{reply.send(welcome)}.isFailure){release();return}
  startTicking()
 }
 private fun attach(data:Bundle){
  renderer?.close();renderer=null
  @Suppress("DEPRECATION")
  val surface=data.getParcelable<Surface>("surface")
  val spec=HomeLinkPolicy.surface(data.getInt("width"),data.getInt("height"),data.getInt("densityDpi"))
  if(surface==null||!surface.isValid||spec==null){surface?.release();runCatching{client?.send(failure("BAD_SURFACE"))};return}
  if(data.containsKey("theme"))theme=data.getString("theme")?:"auto"
  renderer=HomeMapRenderer(this,scope,surface,spec,dark()).also{it.start();if(!visible)it.pause()}
 }
 private fun setVisible(value:Boolean){
  visible=value
  if(value){renderer?.resume();startTicking()}
  else{ticker?.cancel();ticker=null;renderer?.pause();NavigationGps.monitor(this).release(gpsToken)}
 }
 private fun startTicking(){
  if(ticker?.isActive==true)return
  ticker=scope.launch{
   while(isActive){
    try{tick()}catch(e:CancellationException){throw e}catch(_:RemoteException){release()}catch(_:Exception){}
    delay(HomeLink.INTERVAL_MS)
   }
  }
 }
 private fun ownDark():Boolean{
  val now=ZonedDateTime.now()
  val fix=NavigationGps.monitor(this).reading.fix
  if(solar?.matches(now)!=true&&fix!=null)solar=SolarTheme.calculate(now,fix.lat,fix.lon)
  val day=solar
  val system=(resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES
  return SolarTheme.dark(store.theme(),now,day,system)
 }
 private fun dark():Boolean=HomeLinkPolicy.dark(theme){ownDark()}

 private fun tick(){
  val target=client?:return
  val state=JourneyRegistry.state
  val monitor=NavigationGps.monitor(this)
  val allowed=preciseGpsAllowed(this)
  val enabled=store.gpsEnabled(allowed)
  // Takes the GNSS listener only when nobody else holds it: a journey or DriveNav's screen keep priority.
  if(allowed&&enabled)monitor.claimIfIdle(gpsToken) else monitor.release(gpsToken)
  val now=SystemClock.elapsedRealtime()
  val fix=if(enabled)GpsPolicy.fresh(monitor.reading.fix,SystemClock.elapsedRealtimeNanos()) else null
  val following=state.routeFollowing.value
  val route=if(following)state.routes.value.getOrNull(state.chosen.intValue)?.route?.preview else null
  if(route!==tracked){tracked=route;tracker=route?.let{RouteProgressTracker(it)};streetKey=null;streets=null to null}
  val progressState=state.progressState.value
  val current=route!=null&&state.trackedPreview===route
  val progress=if(current)state.routeProgress.value else null
  val guiding=current&&fix!=null&&progressState==ProgressState.ON_ROUTE&&!state.routeBusy.value
  val maneuver=if(guiding)tracker?.maneuver(progress) else null
  val night=dark()
  renderer?.setDark(night)
  renderer?.update(fix,route,if(guiding)progress else null,maneuver,now)
  readStreets(if(guiding)progress?.point else fix?.let{RoutePoint(it.lat,it.lon)},fix?.let{MotionPolicy.measuredBearing(it)},route,maneuver,now)
  val notice=state.arrivalNotice.value?.takeIf{it.untilMillis>now}
  val bundle=Bundle().apply{
   putInt("protocol",HomeLink.VERSION)
   putLong("seq",++sequence)
   putLong("atElapsedMs",now)
   putString("gps",when{!allowed->"PERMISSION";!enabled->"DISABLED";fix==null->"SEARCHING";else->"OK"})
   putString("nav",HomeLinkPolicy.navState(following,progressState,state.routeBusy.value,notice!=null,fix!=null))
   putString("map",renderer?.status?:"NO_SURFACE")
   putBoolean("dark",night)
   if(fix!=null){
    putDouble("lat",fix.lat);putDouble("lon",fix.lon);putFloat("accuracyM",fix.accuracy)
    GpsPolicy.kmh(fix)?.let{putInt("speedKmh",it)}
    MotionPolicy.measuredBearing(fix)?.let{putDouble("bearingDeg",it)}
   }
   (state.target.value?.name?.takeIf{following}?:notice?.destination)?.let{putString("destination",it)}
   if(guiding&&progress!=null){
    putInt("remainingM",progress.metres);putInt("remainingS",progress.seconds)
    putLong("etaEpochMs",System.currentTimeMillis()+progress.seconds*1000L)
   }
   maneuver?.let{m->
    putString("maneuver",m.hint.kind.name);putString("instruction",m.instruction);putInt("maneuverM",m.metres)
    if(m.hint.kind==ManeuverKind.ROUNDABOUT&&m.hint.exit>0)putInt("roundaboutExit",m.hint.exit)
    m.next?.let{putString("thenManeuver",it.kind.name)}
   }
   streets.first?.let{putString("street",it)}
   streets.second?.takeIf{maneuver!=null}?.let{putString("nextStreet",it)}
  }
  target.send(Message.obtain(null,HomeLink.MSG_STATE).apply{data=bundle})
 }
 /** Road names come from the drawn map: they are dropped whenever position or map is not available. */
 private fun readStreets(point:RoutePoint?,heading:Double?,route:RoutePreview?,maneuver:ManeuverAhead?,now:Long){
  val map=renderer
  if(map==null||map.status!="READY"||point==null){streets=null to null;streetKey=null;return}
  if(streetGeneration!=map.generation){streetGeneration=map.generation;streetKey=null}
  val hint=maneuver?.hint?.index?:-1
  val last=streetKey
  if(!HomeRenderPolicy.queryStreets(last,now,point,heading,hint))return
  val found=map.streets(point,heading,route,maneuver)
  val ok=found.first!=null||found.second!=null
  val moved=last==null||last.hint!=hint||HomeRenderPolicy.metres(last.point,point)>=25.0
  streets=found
  streetKey=StreetKey(now,point,heading,hint,ok,if(moved)1 else (last?.attempts?:0)+1)
 }
 private fun release(){
  ticker?.cancel();ticker=null
  val binder=client?.binder;val recipient=death
  if(binder!=null&&recipient!=null)runCatching{binder.unlinkToDeath(recipient,0)}
  client=null;death=null
  renderer?.close();renderer=null
  tracked=null;tracker=null;streets=null to null;streetKey=null
  NavigationGps.monitor(this).release(gpsToken)
 }
}
