package com.archimede.drivenav
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.archimede.roadshared.SharedRoadFix
import com.archimede.roadshared.SharedRoadProbe
import kotlinx.coroutines.delay
/** Foreground only; use existing GPS lease and own exact authenticated response. */
@Composable internal fun rememberFreeDriveLimit(
 gps:GpsReading,enabled:Boolean,voice:OfflineVoice?,mode:SpeedAlertMode,volume:Float,allowApproximate:Boolean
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
 LaunchedEffect(enabled,foreground){
  shown=null
  if(!enabled||!foreground)return@LaunchedEffect
  val probe=SharedRoadProbe(app){_,_,_,_->}
  val recent=linkedMapOf<Long,GpsFix>()
  var sample:FreeDriveLimitSample?=null
  var warning=SpeedWarning()
  var lastWarnFix=0L
  probe.onOwnLimit={kmh,elapsed,origin->
   val f=elapsed?.let{recent[it]}
   val limit=kmh?.let{FreeDriveLimitPolicy.fromOrigin(it,origin)}
   sample=if(f!=null&&limit!=null)FreeDriveLimitSample(f,limit)else null
   if(sample==null){shown=null;warning=SpeedWarning();lastWarnFix=0L}
  }
  try{
   while(true){
    val now=SystemClock.elapsedRealtimeNanos()
    val fix=FreeDriveLimitPolicy.eligible(latest,now)
    if(fix==null){
     sample=null;shown=null;warning=SpeedWarning();lastWarnFix=0L;recent.clear();probe.offer(null,null)
    }else{
     val elapsed=fix.elapsedNanos/1_000_000L
     recent[elapsed]=fix
     while(recent.size>8)recent.remove(recent.keys.first())
     probe.offer(SharedRoadFix(fix.lat,fix.lon,fix.accuracy.toDouble(),elapsed,fix.bearing?.toDouble(),fix.speed?.toDouble()),null)
     val accepted=FreeDriveLimitPolicy.current(sample,fix,now)
     shown=accepted?.limit
     // A brief pending IPC reply is not an explicit unknown-road response.
     // No warning is emitted without a fresh accepted sample; SpeedWarning resets on >3s gap.
     if(accepted!=null&&accepted.fix.elapsedNanos>lastWarnFix){
      lastWarnFix=accepted.fix.elapsedNanos
      val firstSpeed=SpeedAdvisoryPolicy.freshSpeed(accepted.fix,now)
      val currentSpeed=SpeedAdvisoryPolicy.freshSpeed(fix,now)
      val speed=if(firstSpeed!=null&&currentSpeed!=null)minOf(firstSpeed,currentSpeed)else null
      val player=audio
      val choice=alertMode
      if(warning.observe(accepted.limit,speed,lastWarnFix,approximate,player?.canWarn(choice,alertVolume)==true)){
       if(player?.warn(choice,accepted.limit.approximate,alertVolume)!=true)warning.retryUnspoken()
      }
     }
    }
    delay(150L)
   }
  }finally{probe.onOwnLimit=null;probe.close();shown=null;recent.clear()}
 }
 return shown.takeIf{enabled&&foreground}
}
