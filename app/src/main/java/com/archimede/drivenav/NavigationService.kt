package com.archimede.drivenav

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder

internal data class JourneyRequest(
 val tree:Uri,val target:CityResult,val choice:RouteChoice,val prefs:RoutePrefs,
 val reminder:Boolean,val voiceEnabled:Boolean,val volume:Float,val speedWarning:Boolean
)

/** All operations on the main looper. No persisted journey, no boot receiver. */
internal object JourneyRegistry {
 val state=RouteState()
 var pending:JourneyRequest?=null
 var controller:ActiveJourneyController?=null
 fun start(context:Context,request:JourneyRequest):Boolean{
  if(state.nationalUpdating.value||pending!=null||controller!=null||state.routeFollowing.value||!preciseGpsAllowed(context))return false
  state.routeGeneration.intValue++;state.routeJob.value?.cancel();state.routeJob.value=null
  state.routes.value=listOf(request.choice);state.chosen.intValue=0;state.target.value=request.target
  state.initialJourneySeconds.intValue=request.choice.route.preview.seconds
  state.routeBusy.value=false;state.routeError.value=null;state.routePartial.value=false
  state.routeProgress.value=null;state.progressState.value=ProgressState.WAITING;state.trackedPreview=null
  state.overview.value=false;state.arrivalNotice.value=null
  pending=request;state.routeFollowing.value=true
  try{
   context.startForegroundService(Intent(context,NavigationService::class.java).setAction(NavigationService.START))
   return true
  }catch(_:Exception){
   pending=null;state.routeFollowing.value=false
   state.routeError.value="Impossibile avviare la navigazione in background. Riprova con DriveNav visibile."
   return false
  }
 }
 fun stop(context:Context){
  pending=null
  val current=controller
  if(current!=null)current.end() else {
   state.endJourney()
   context.stopService(Intent(context,NavigationService::class.java))
  }
 }
 fun fail(){
  pending=null;state.routeFollowing.value=false;state.routeBusy.value=false;state.routeProgress.value=null
  state.progressState.value=ProgressState.WAITING;state.trackedPreview=null
  state.routeError.value="Servizio di navigazione non disponibile. Riprova da DriveNav."
 }
}

class NavigationService:Service(){
 companion object{
  internal const val START="com.archimede.drivenav.START_JOURNEY"
  private const val STOP="com.archimede.drivenav.STOP_JOURNEY"
  private const val CHANNEL="active_navigation"
  private const val ID=4103
 }
 private var owned:ActiveJourneyController?=null
 override fun onBind(intent:Intent?):IBinder?=null
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
  if(intent?.action==STOP){owned?.end()?:run{JourneyRegistry.pending=null;JourneyRegistry.state.endJourney();stopSelf()};return START_NOT_STICKY}
  if(owned!=null)return START_NOT_STICKY
  val request=JourneyRegistry.pending
  if(intent?.action!=START||request==null){stopSelf();return START_NOT_STICKY}
  JourneyRegistry.pending=null
  try{
   val manager=requireNotNull(getSystemService(NotificationManager::class.java))
   manager.createNotificationChannel(NotificationChannel(CHANNEL,"Navigazione attiva",NotificationManager.IMPORTANCE_LOW))
   val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
   val stop=PendingIntent.getService(this,1,Intent(this,NavigationService::class.java).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
   val notification=Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_drivenav)
    .setContentTitle("DriveNav · Navigazione attiva").setContentText(request.target.name)
    .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
    .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Termina",stop).build()).build()
   if(Build.VERSION.SDK_INT>=29)startForeground(ID,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
   else startForeground(ID,notification)
   val runtime=ActiveJourneyController(applicationContext,request,JourneyRegistry.state){finishJourney()}
   owned=runtime;JourneyRegistry.controller=runtime;runtime.start()
  }catch(_:Exception){owned?.close();if(JourneyRegistry.controller===owned)JourneyRegistry.controller=null;owned=null;JourneyRegistry.fail();stopSelf()}
  return START_NOT_STICKY
 }
 private fun finishJourney(){
  owned?.close()
  if(JourneyRegistry.controller===owned)JourneyRegistry.controller=null
  owned=null
  stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
 }
 override fun onDestroy(){
  val current=owned
  if(current!=null){
   current.close()
   if(JourneyRegistry.controller===current){
    JourneyRegistry.controller=null
    if(JourneyRegistry.state.routeFollowing.value){JourneyRegistry.state.endJourney();JourneyRegistry.state.routeError.value="Navigazione terminata dal sistema."}
   }
  }
  owned=null
  super.onDestroy()
 }
}
