package com.archimede.drivenav

import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException
import java.util.concurrent.Executors

/** Foreground only; reuse the existing GPS lease. No Binder, network or location persistence. */
@Composable internal fun rememberLocalFreeDriveLimit(
 gps:GpsReading,enabled:Boolean,revision:Int,voice:OfflineVoice?,mode:SpeedAlertMode,volume:Float,allowApproximate:Boolean
):RoadLimit?{
 val app=LocalContext.current.applicationContext
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 var foreground by remember(lifecycle){mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))}
 DisposableEffect(lifecycle){
  val observer=LifecycleEventObserver{_,_->foreground=lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)}
  lifecycle.addObserver(observer)
  onDispose{lifecycle.removeObserver(observer)}
 }
 val latest by rememberUpdatedState(gps.fix)
 val audio by rememberUpdatedState(voice)
 val alertMode by rememberUpdatedState(mode)
 val alertVolume by rememberUpdatedState(volume)
 val approximate by rememberUpdatedState(allowApproximate)
 var shown by remember{mutableStateOf<RoadLimit?>(null)}
 LaunchedEffect(enabled,foreground,revision){
  shown=null
  if(!enabled||!foreground)return@LaunchedEffect
  val worker=Executors.newSingleThreadExecutor().asCoroutineDispatcher()
  var session:LocalRoadLimits.Session?=null
  var sample:FreeDriveLimitSample?=null
  var warning=SpeedWarning()
  var lastFix=0L
  var lastWarnFix=0L
  try{
   withContext(worker){session=LocalRoadLimits.open(app)}
   val local=session?:return@LaunchedEffect
   while(true){
    val now=SystemClock.elapsedRealtimeNanos()
    val fix=FreeDriveLimitPolicy.eligible(latest,now)
    if(fix==null){
     if(lastFix!=0L)withContext(worker){local.reset()}
     sample=null;shown=null;lastFix=0L;lastWarnFix=0L;warning=SpeedWarning()
    }else if(fix.elapsedNanos>lastFix){
     lastFix=fix.elapsedNanos
     shown=null
     val limit=withContext(worker){local.observe(fix,SystemClock.elapsedRealtime(),System.currentTimeMillis())}
     sample=limit?.let{FreeDriveLimitSample(fix,it)}
     if(sample==null){warning=SpeedWarning();lastWarnFix=0L}
    }
    val freshNow=SystemClock.elapsedRealtimeNanos()
    val current=FreeDriveLimitPolicy.eligible(latest,freshNow)
    val accepted=FreeDriveLimitPolicy.current(sample,current,freshNow)
    shown=accepted?.limit
    if(accepted!=null&&current!=null&&accepted.fix.elapsedNanos>lastWarnFix){
     lastWarnFix=accepted.fix.elapsedNanos
     val a=SpeedAdvisoryPolicy.freshSpeed(accepted.fix,freshNow)
     val b=SpeedAdvisoryPolicy.freshSpeed(current,freshNow)
     val speed=if(a!=null&&b!=null)minOf(a,b)else null
     val player=audio;val choice=alertMode
     if(warning.observe(accepted.limit,speed,lastWarnFix,approximate,player?.canWarn(choice,alertVolume)==true)){
      if(player?.warn(choice,accepted.limit.approximate,alertVolume)!=true)warning.retryUnspoken()
     }
    }
    delay(150L)
   }
  }catch(e:CancellationException){throw e}
  catch(_:Exception){shown=null}
  finally{
   try{withContext(NonCancellable+worker){session?.close()}}finally{worker.close();shown=null}
  }
 }
 return shown.takeIf{enabled&&foreground}
}
