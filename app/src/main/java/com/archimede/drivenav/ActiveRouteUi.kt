package com.archimede.drivenav

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import android.os.SystemClock
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

private data class CockpitColors(val panel:Color,val line:Color,val text:Color,val secondary:Color,val accent:Color,val warning:Color)
private fun cockpit(dark:Boolean)=if(dark)CockpitColors(Color(0xFF131D2B),Color(0xFF344458),Color(0xFFF5F8FC),Color(0xFFB7C7DA),Color(0xFF80C0FF),Color(0xFFFFCF85))
 else CockpitColors(Color(0xFFF7FAFE),Color(0xFFCED9E6),Color(0xFF152438),Color(0xFF42556C),Color(0xFF135EA8),Color(0xFF805000))

/** Replaced by a real maneuver card only when the routing engine exposes verified hints. */
@Composable internal fun DrivingHeader(state:ProgressState,dark:Boolean,rerouting:Boolean=false,maneuver:ManeuverAhead?=null){
 val c=cockpit(dark)
 Surface(color=c.panel,contentColor=c.text,modifier=Modifier.fillMaxWidth(),shadowElevation=3.dp){
  Column{
   Row(Modifier.padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
    if(maneuver!=null && state==ProgressState.ON_ROUTE && !rerouting){
     Icon(painterResource(maneuverIcon(maneuver.hint.kind)),contentDescription=null,tint=c.accent,modifier=Modifier.size(56.dp))
     Column(Modifier.weight(1f)){
      Text(if(maneuver.inside && maneuver.hint.kind==ManeuverKind.ROUNDABOUT)"Rotatoria" else distance(maneuver.metres),fontSize=30.sp,fontWeight=FontWeight.Bold)
      Text(maneuver.instruction,style=MaterialTheme.typography.titleLarge,color=c.accent,fontWeight=FontWeight.SemiBold)
     }
    }else{
     Icon(painterResource(R.drawable.ic_nav_route),contentDescription=null,tint=if(state==ProgressState.ON_ROUTE)c.accent else c.warning,modifier=Modifier.size(40.dp))
     Column(Modifier.weight(1f)){
      Text(if(rerouting)"Ricalcolo percorso…" else when(state){ProgressState.ON_ROUTE->"Segui il percorso";ProgressState.WAITING->"Ricerca posizione";ProgressState.OFF_ROUTE->"Fuori percorso"},style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
      Text(when(state){ProgressState.ON_ROUTE->"Nessuna manovra disponibile";ProgressState.WAITING->"In attesa di GPS preciso";ProgressState.OFF_ROUTE->"Ricerca automatica di un nuovo itinerario"},style=MaterialTheme.typography.bodySmall,color=c.secondary)
     }
    }
   }
   if(maneuver!=null && state==ProgressState.ON_ROUTE && !rerouting)maneuver.next?.let{next->
    HorizontalDivider(color=c.line)
    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
     Text("E poi",color=c.secondary,style=MaterialTheme.typography.labelLarge)
     Icon(painterResource(maneuverIcon(next.kind)),contentDescription=null,tint=c.text,modifier=Modifier.size(24.dp))
     Text(if(next.kind==ManeuverKind.ROUNDABOUT)next.exit.toString()+"ª uscita" else next.kind.instruction,style=MaterialTheme.typography.bodyMedium)
    }
   }
  }
 }
}

@Composable private fun Metric(value:String,label:String,c:CockpitColors,modifier:Modifier=Modifier){
 Column(modifier,verticalArrangement=Arrangement.spacedBy(2.dp)){
  Text(value,color=c.text,fontSize=22.sp,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Clip)
  Text(label,color=c.secondary,style=MaterialTheme.typography.labelMedium)
 }
}

@Composable internal fun ActiveRoutePanel(destination:String,progress:RouteProgress?,state:ProgressState,dark:Boolean,rerouting:Boolean,error:String?,overview:Boolean,onOverview:()->Unit,onEnd:()->Unit,onRecalculate:()->Unit){
 val c=cockpit(dark)
 val valid=state==ProgressState.ON_ROUTE&&progress!=null
 // Even with a stationary fix, the wall clock advances. Never subtract elapsed wall time
 // from the engine's remaining travel time. Invalid/off-route fixes hide all estimates.
 var clock by remember{mutableStateOf(LocalTime.now())}
 LaunchedEffect(Unit){while(true){clock=LocalTime.now();delay(1000)}}
 var lastValidClock by remember{mutableStateOf(clock)}
 SideEffect{if(valid)lastValidClock=clock}
 val eta=progress?.let{(if(valid)clock else lastValidClock).plusSeconds(it.seconds.toLong()).format(DateTimeFormatter.ofPattern("HH:mm"))} ?: "—"
 val time=progress?.let{duration(it.seconds)} ?: "—"
 val km=progress?.let{distance(it.metres)} ?: "—"
 Surface(color=c.panel,contentColor=c.text,shape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp),shadowElevation=8.dp,modifier=Modifier.fillMaxWidth()){
  Column{
   Box(Modifier.fillMaxWidth().height(3.dp).background(c.accent))
   BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp)){
    val wide=maxWidth>=600.dp
    val narrow=maxWidth<320.dp
    if(wide){
     Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(20.dp)){
      Column(Modifier.weight(1.2f)){
       Text(time,fontSize=36.sp,fontWeight=FontWeight.Bold,color=c.accent)
       Text("Tempo residuo",style=MaterialTheme.typography.labelMedium,color=c.secondary)
      }
      Metric(km,"Distanza residua",c,Modifier.weight(1f))
      Metric(eta,"Arrivo stimato",c,Modifier.weight(1f))
      Text(destination,modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
      StopButton(c,onEnd)
     }
    }else{
     Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
      Row(verticalAlignment=Alignment.CenterVertically){
       Icon(painterResource(R.drawable.ic_nav_route),contentDescription=null,tint=c.secondary,modifier=Modifier.size(18.dp))
       Spacer(Modifier.width(6.dp))
       Text(destination,modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,color=c.secondary,maxLines=1,overflow=TextOverflow.Ellipsis)
       StopButton(c,onEnd)
      }
      Text(time,fontSize=if(narrow)32.sp else 40.sp,lineHeight=if(narrow)38.sp else 46.sp,fontWeight=FontWeight.Bold,color=c.accent)
      Text("Tempo residuo",color=c.secondary,style=MaterialTheme.typography.labelMedium)
      HorizontalDivider(color=c.line)
      Row(Modifier.fillMaxWidth().padding(top=3.dp,bottom=3.dp),horizontalArrangement=Arrangement.spacedBy(16.dp)){
       Metric(km,"Distanza residua",c,Modifier.weight(1f))
       Metric(eta,"Arrivo stimato",c,Modifier.weight(1f))
      }
     }
    }
   }
   if(!overview)OutlinedButton(onClick=onOverview,modifier=Modifier.padding(horizontal=16.dp).fillMaxWidth().heightIn(min=48.dp),border=BorderStroke(1.dp,c.line),colors=ButtonDefaults.outlinedButtonColors(contentColor=c.accent)){
    Icon(painterResource(R.drawable.ic_nav_route),contentDescription=null,modifier=Modifier.size(20.dp));Spacer(Modifier.width(8.dp));Text("Sommario")
   }else Text("Panoramica itinerario",color=c.accent,style=MaterialTheme.typography.labelLarge,modifier=Modifier.padding(horizontal=16.dp,vertical=8.dp))
   Spacer(Modifier.height(6.dp))
   if(!valid&&progress!=null)Text("Ultima stima valida · non aggiornata",color=c.warning,modifier=Modifier.padding(horizontal=16.dp,vertical=4.dp),style=MaterialTheme.typography.labelMedium)
   if(rerouting)LinearProgressIndicator(Modifier.fillMaxWidth())
   if(error!=null&&!rerouting&&state==ProgressState.OFF_ROUTE){Text(error,modifier=Modifier.padding(horizontal=16.dp),style=MaterialTheme.typography.bodySmall);TextButton(onClick=onRecalculate){Text("Riprova")}}
  }
 }
}

@Composable private fun StopButton(c:CockpitColors,onEnd:()->Unit){
 OutlinedIconButton(onClick=onEnd,modifier=Modifier.size(48.dp),border=BorderStroke(1.dp,c.line),colors=IconButtonDefaults.outlinedIconButtonColors(contentColor=c.text)){
  Icon(painterResource(R.drawable.ic_nav_close),contentDescription="Termina percorso",modifier=Modifier.size(24.dp))
 }
}

@Composable internal fun EndRouteDialog(destination:String,progress:RouteProgress?,dark:Boolean,onCancel:()->Unit,onEnd:()->Unit){
 val c=cockpit(dark)
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 val cancel by rememberUpdatedState(onCancel)
 val end by rememberUpdatedState(onEnd)
 var finished by remember{mutableStateOf(false)}
 val deadline=remember{SystemClock.elapsedRealtime()+EndCountdown.DURATION}
 var remaining by remember{mutableLongStateOf(EndCountdown.DURATION)}
 fun close(terminate:Boolean){if(!finished){finished=true;if(terminate)end() else cancel()}}
 DisposableEffect(lifecycle){
  val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_PAUSE)close(false)}
  lifecycle.addObserver(observer)
  onDispose{lifecycle.removeObserver(observer)}
 }
 LaunchedEffect(deadline){
  while(!finished){
   remaining=EndCountdown.remaining(deadline,SystemClock.elapsedRealtime())
   if(remaining==0L){close(true);break}
   withFrameNanos{}
  }
 }
 Dialog(onDismissRequest={close(false)}){
  Surface(color=c.panel,contentColor=c.text,shape=RoundedCornerShape(28.dp),shadowElevation=12.dp,modifier=Modifier.fillMaxWidth()){
   Column(Modifier.padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
    Box(Modifier.size(96.dp),contentAlignment=Alignment.Center){
     CircularProgressIndicator(progress={remaining.toFloat()/EndCountdown.DURATION.toFloat()},modifier=Modifier.fillMaxSize(),color=Color(0xFFF06470),trackColor=c.line,strokeWidth=4.dp)
     Column(horizontalAlignment=Alignment.CenterHorizontally){
      Text(EndCountdown.seconds(remaining).toString(),fontSize=34.sp,fontWeight=FontWeight.Bold)
      Text("secondi",color=c.secondary,style=MaterialTheme.typography.labelMedium)
     }
    }
    Text("Termina navigazione?",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
    Text(listOfNotNull(destination.takeIf{it.isNotBlank()},progress?.let{distance(it.metres)+" rimanenti"}).joinToString(" · "),color=c.secondary,style=MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
     Button(onClick={close(false)},modifier=Modifier.weight(1f).heightIn(min=56.dp),shape=RoundedCornerShape(16.dp),colors=ButtonDefaults.buttonColors(containerColor=c.line,contentColor=c.text),contentPadding=PaddingValues(horizontal=8.dp,vertical=8.dp)){Text("Annulla")}
     Button(onClick={close(true)},modifier=Modifier.weight(1f).heightIn(min=56.dp),shape=RoundedCornerShape(16.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFF06470),contentColor=Color(0xFF211015)),contentPadding=PaddingValues(horizontal=8.dp,vertical=8.dp)){Text("Termina")}
    }
   }
  }
 }
}

@Composable internal fun ArrivalBanner(notice:ArrivalNotice,dark:Boolean,modifier:Modifier=Modifier){
 val c=cockpit(dark)
 val reveal=remember(notice){Animatable(0f)}
 LaunchedEffect(notice){reveal.animateTo(1f,tween(260))}
 Surface(modifier.graphicsLayer{alpha=reveal.value;scaleX=0.96f+0.04f*reveal.value;scaleY=scaleX},color=c.panel,contentColor=c.text,shape=RoundedCornerShape(22.dp),shadowElevation=8.dp){
  Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
   Box(Modifier.size(48.dp).background(Color(0xFF20483A),CircleShape),contentAlignment=Alignment.Center){
    Icon(painterResource(R.drawable.ic_nav_arrived),contentDescription=null,tint=Color(0xFF86E7B5),modifier=Modifier.size(28.dp))
   }
   Column{Text(notice.title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold);Text(notice.destination,color=c.secondary,style=MaterialTheme.typography.bodyMedium)}
  }
 }
}

private fun maneuverIcon(kind:ManeuverKind):Int=when(kind){
 ManeuverKind.LEFT,ManeuverKind.SHARP_LEFT->R.drawable.ic_turn_left
 ManeuverKind.RIGHT,ManeuverKind.SHARP_RIGHT->R.drawable.ic_turn_right
 ManeuverKind.KEEP_LEFT,ManeuverKind.SLIGHT_LEFT,ManeuverKind.EXIT_LEFT->R.drawable.ic_turn_fork_left
 ManeuverKind.KEEP_RIGHT,ManeuverKind.SLIGHT_RIGHT,ManeuverKind.EXIT_RIGHT->R.drawable.ic_turn_fork_right
 ManeuverKind.UTURN->R.drawable.ic_turn_uturn
 ManeuverKind.ROUNDABOUT->R.drawable.ic_turn_roundabout
 ManeuverKind.STRAIGHT->R.drawable.ic_turn_straight
}
