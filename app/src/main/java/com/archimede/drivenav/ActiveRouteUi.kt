package com.archimede.drivenav

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import kotlin.math.*
import androidx.compose.foundation.clickable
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
@Composable internal fun DrivingHeader(state:ProgressState,dark:Boolean,rerouting:Boolean=false,maneuver:ManeuverAhead?=null,street:String?=null){
 val c=cockpit(dark)
 Surface(color=c.panel,contentColor=c.text,modifier=Modifier.fillMaxWidth(),shadowElevation=3.dp){
  Column{
   Row(Modifier.padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
    if(maneuver!=null && state==ProgressState.ON_ROUTE && !rerouting){
     ManeuverGlyph(maneuver.hint,c.accent,Modifier.size(64.dp),26)
     Column(Modifier.weight(1f)){
      Text(if(maneuver.inside && maneuver.hint.kind==ManeuverKind.ROUNDABOUT)"Rotatoria" else distance(maneuver.metres),fontSize=30.sp,fontWeight=FontWeight.Bold)
      Text(maneuver.instruction,style=MaterialTheme.typography.titleLarge,color=c.accent,fontWeight=FontWeight.SemiBold)
      if(maneuver.hint.highway?.name==null)street?.let{Text(it,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)}
      maneuver.hint.highway?.name?.let{Text(it,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)}
     }
    }else{
     Icon(painterResource(R.drawable.ic_nav_route),contentDescription=null,tint=if(state==ProgressState.ON_ROUTE)c.accent else c.warning,modifier=Modifier.size(40.dp))
     Column(Modifier.weight(1f)){
      Text(if(rerouting)"Ricalcolo percorso…" else when(state){ProgressState.ON_ROUTE->"Segui il percorso";ProgressState.WAITING->"Ricerca posizione";ProgressState.VERIFYING->"Verifica itinerario";ProgressState.OFF_ROUTE->"Fuori percorso"},style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
      Text(when(state){ProgressState.ON_ROUTE->"Nessuna manovra disponibile";ProgressState.WAITING->"In attesa di GPS preciso";ProgressState.VERIFYING->"Posizione ricevuta · verifica percorso";ProgressState.OFF_ROUTE->"Ricerca automatica di un nuovo itinerario"},style=MaterialTheme.typography.bodySmall,color=c.secondary)
     }
    }
   }
   if(maneuver!=null && state==ProgressState.ON_ROUTE && !rerouting)maneuver.next?.let{next->
    HorizontalDivider(color=c.line)
    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
     Text("E poi",color=c.secondary,style=MaterialTheme.typography.labelLarge)
     ManeuverGlyph(next,c.text,Modifier.size(28.dp),11)
     Text(if(next.kind==ManeuverKind.ROUNDABOUT&&next.exit>0)next.exit.toString()+"ª uscita" else next.kind.instruction,style=MaterialTheme.typography.bodyMedium)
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

@Composable internal fun ActiveRoutePanel(destination:String,progress:RouteProgress?,state:ProgressState,dark:Boolean,rerouting:Boolean,error:String?,overview:Boolean,controls:Boolean,onControls:()->Unit,onRecenter:()->Unit,onOverview:()->Unit,onEnd:()->Unit,onRecalculate:()->Unit,initialSeconds:Int=0,onAddStop:()->Unit={}){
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

 Surface(color=c.panel,contentColor=c.text,shape=RoundedCornerShape(topStart=22.dp,topEnd=22.dp),shadowElevation=8.dp,modifier=Modifier.fillMaxWidth()){
  Column{
   JourneyTimeBar(progress,initialSeconds,c)
   Column(Modifier.fillMaxWidth().clickable(onClickLabel="Mostra comandi navigazione",onClick=onControls).padding(horizontal=14.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){Text(destination,modifier=Modifier.weight(1f),color=c.secondary,style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
     if(!controls)Text("⌃",color=c.secondary,fontSize=20.sp)
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
     Column(Modifier.weight(1.3f)){Text(time,fontSize=26.sp,lineHeight=29.sp,fontWeight=FontWeight.Bold,color=c.accent);Text("Tempo residuo",style=MaterialTheme.typography.labelSmall,color=c.secondary)}
     Column(Modifier.weight(1f)){Text(km,fontSize=20.sp,fontWeight=FontWeight.SemiBold);Text("Distanza",style=MaterialTheme.typography.labelSmall,color=c.secondary)}
     Column(Modifier.weight(.85f)){Text(eta,fontSize=20.sp,fontWeight=FontWeight.SemiBold);Text("Arrivo",style=MaterialTheme.typography.labelSmall,color=c.secondary)}
    }
   }
   if(controls){
    HorizontalDivider(color=c.line)
    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=6.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
     Button(onClick=onRecenter,modifier=Modifier.weight(1f).heightIn(min=56.dp),shape=RoundedCornerShape(14.dp),contentPadding=PaddingValues(4.dp),colors=ButtonDefaults.buttonColors(containerColor=c.line,contentColor=c.text)){Text("Ricentra")}
     Button(onClick=onOverview,enabled=!overview,modifier=Modifier.weight(1f).heightIn(min=56.dp),shape=RoundedCornerShape(14.dp),contentPadding=PaddingValues(4.dp),colors=ButtonDefaults.buttonColors(containerColor=c.line,contentColor=c.text)){Text("Sommario")}
     Button(onClick=onEnd,modifier=Modifier.weight(1f).heightIn(min=56.dp),shape=RoundedCornerShape(14.dp),contentPadding=PaddingValues(4.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFF06470),contentColor=Color(0xFF211015))){Text("Termina")}
    }
    val context=androidx.compose.ui.platform.LocalContext.current
    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
     TextButton(onClick=onAddStop,modifier=Modifier.weight(1f).heightIn(min=48.dp)){Text("Aggiungi tappa")}
     TextButton(enabled=valid,onClick={
      val send=android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT,"Arrivo previsto alle "+eta+" a "+destination+" (mancano "+km+").")
      runCatching{context.startActivity(android.content.Intent.createChooser(send,"Condividi arrivo"))}
     },modifier=Modifier.weight(1f).heightIn(min=48.dp)){Text("Condividi arrivo")}
    }
   }
   if(!valid&&progress!=null)Text("Ultima stima valida · non aggiornata",color=c.warning,modifier=Modifier.padding(horizontal=14.dp,vertical=4.dp),style=MaterialTheme.typography.labelSmall)
   if(rerouting)LinearProgressIndicator(Modifier.fillMaxWidth())
   if(error!=null&&!rerouting&&(state==ProgressState.OFF_ROUTE||(state==ProgressState.VERIFYING&&error==RouteAdoptionPolicy.MESSAGE))){Text(error,modifier=Modifier.padding(horizontal=14.dp),style=MaterialTheme.typography.bodySmall);TextButton(onClick=onRecalculate){Text("Riprova")}}
  }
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
   Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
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

@Composable private fun ManeuverGlyph(hint:RouteManeuver,tint:Color,modifier:Modifier,numberSize:Int){
 if(hint.kind!=ManeuverKind.ROUNDABOUT){Icon(painterResource(maneuverIcon(hint.kind)),contentDescription=null,tint=tint,modifier=modifier);return}
 Box(modifier.semantics{contentDescription=if(hint.exit>0)"Rotatoria, uscita "+hint.exit else "Rotatoria"},contentAlignment=Alignment.Center){
  Canvas(Modifier.fillMaxSize()){
   val d=size.minDimension;val c=Offset(size.width/2,size.height/2)
   val radius=d*.265f;val stroke=d*.068f
   val out=RoundaboutGlyphPolicy.angle(hint.exitAngle)
   // Muted complete ring; entry and travelled arc are shown in the accent.
   drawCircle(tint.copy(alpha=.32f),radius,c,style=Stroke(stroke))
   drawLine(tint,Offset(c.x,c.y+radius),Offset(c.x,c.y+d*.445f),stroke,StrokeCap.Round)
   if(out!=null){
    val sweep=RoundaboutGlyphPolicy.sweep(out,hint.clockwise)
    drawArc(tint,90f,sweep,false,Offset(c.x-radius,c.y-radius),Size(radius*2,radius*2),style=Stroke(stroke,cap=StrokeCap.Round))
    val a=Math.toRadians(out.toDouble());val u=Offset(cos(a).toFloat(),sin(a).toFloat());val v=Offset(-u.y,u.x)
    // Filled, clearly separated arrowhead; its extremities fit in the icon.
    val tip=c+u*(d*.455f)
    val base=c+u*(d*.335f)
    drawLine(tint,c+u*(radius*.96f),base,stroke,StrokeCap.Round)
    val arrow=Path().apply{
     moveTo(tip.x,tip.y)
     val left=base+v*(d*.082f);val right=base-v*(d*.082f)
     lineTo(left.x,left.y);lineTo(right.x,right.y);close()
    }
    drawPath(arrow,tint)
   }
  }
  if(hint.exit>0)Text(hint.exit.toString(),fontSize=(numberSize*.86f).sp,fontWeight=FontWeight.Bold,color=tint,maxLines=1)
 }
}

@Composable private fun JourneyTimeBar(progress:RouteProgress?,initialSeconds:Int,c:CockpitColors){
 val target=JourneyFeedbackPolicy.remainingFraction(progress?.seconds,initialSeconds)
 val animated by androidx.compose.animation.core.animateFloatAsState(targetValue=target,animationSpec=tween(450),label="remainingTime")
 Box(Modifier.fillMaxWidth().height(3.dp).background(c.line)){
  Box(Modifier.fillMaxWidth(animated).fillMaxHeight().background(c.accent))
 }
}

/** Native PiP controls are drawn by Android. Reserve a contrasting top
 * region for them instead of placing route text directly under the controls.
 * The system may choose different positions/sizes on different devices. */
@Composable internal fun MiniDrivingHeader(active:Boolean,state:ProgressState,rerouting:Boolean,maneuver:ManeuverAhead?,dark:Boolean){
 val c=cockpit(true)
 Surface(color=c.panel,contentColor=c.text,modifier=Modifier.fillMaxWidth()){
  BoxWithConstraints(Modifier.fillMaxWidth()){
   val layout=MiniCockpitPolicy.forWidth(maxWidth.value)
   Column(Modifier.fillMaxWidth()){
    Spacer(Modifier.fillMaxWidth().height(layout.controlBand.dp).background(Color(0xFF131D2B)))
    HorizontalDivider(color=c.line,thickness=1.dp)
    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
     if(active&&state==ProgressState.ON_ROUTE&&!rerouting&&maneuver!=null){
      ManeuverGlyph(maneuver.hint,c.accent,Modifier.size(layout.glyph.dp),layout.exitNumber)
      Column(Modifier.weight(1f)){
       Text(if(maneuver.inside&&maneuver.hint.kind==ManeuverKind.ROUNDABOUT)"Rotatoria" else if(maneuver.metres<1000)"${maneuver.metres} m" else String.format(java.util.Locale.ITALIAN,"%.1f km",maneuver.metres/1000.0),fontSize=layout.distance.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
       Text(maneuver.instruction,fontSize=layout.instruction.sp,lineHeight=(layout.instruction+2).sp,color=c.accent,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
      }
     }else{
      Icon(painterResource(R.drawable.ic_nav_route),contentDescription=null,tint=c.accent,modifier=Modifier.size(24.dp))
      Text(if(!active)"Viaggio terminato" else if(rerouting)"Ricalcolo…" else when(state){ProgressState.ON_ROUTE->"Segui il percorso";ProgressState.WAITING->"Ricerca GPS…";ProgressState.VERIFYING->"Verifica itinerario";ProgressState.OFF_ROUTE->"Fuori percorso"},fontSize=layout.instruction.sp,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
     }
    }
   }
  }
 }
}
@Composable internal fun MiniRouteFooter(progress:RouteProgress?,dark:Boolean,initialSeconds:Int=0){
 val c=cockpit(true)
 Surface(color=c.panel,contentColor=c.text,modifier=Modifier.fillMaxWidth()){
  Column{
   JourneyTimeBar(progress,initialSeconds,c)
   Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=5.dp),horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically){
   Text(progress?.let{"${(it.seconds+59)/60} min"}?:"— min",modifier=Modifier.weight(1f),fontSize=14.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
   Text(progress?.let{if(it.metres<1000)"${it.metres} m" else String.format(java.util.Locale.ITALIAN,"%.1f km",it.metres/1000.0)}?:"— km",fontSize=14.sp,color=c.secondary,maxLines=1,overflow=TextOverflow.Ellipsis)
   }
  }
 }
}
