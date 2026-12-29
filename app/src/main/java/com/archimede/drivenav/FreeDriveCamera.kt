package com.archimede.drivenav

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Downloaded camera points within about a kilometre; empty without the archive. */
internal fun camerasAround(context:Context,at:RoutePoint):List<CameraCandidate> = runCatching{
 LocalCameraArchive.viewport(LocalCameraDownload.directory(context),at.lat-.012,at.lon-.017,at.lat+.012,at.lon+.017).mapNotNull{row->
  val kind=when(row.type){"fixed"->CameraCandidateKind.FIXED;"average"->CameraCandidateKind.AVERAGE;"red_light"->CameraCandidateKind.RED_LIGHT;else->null}
  kind?.let{CameraCandidate(row.id,row.lat,row.lon,it)}
 }
}.getOrDefault(emptyList())

@Composable internal fun rememberFreeDriveCamera(gps:GpsReading,active:Boolean,voice:OfflineVoice?,sound:NavSound,volume:Float):CameraAhead?{
 val app=LocalContext.current.applicationContext
 val latest by rememberUpdatedState(gps.fix)
 val audio by rememberUpdatedState(voice)
 val choice by rememberUpdatedState(sound)
 val level by rememberUpdatedState(volume)
 var shown by remember{mutableStateOf<CameraAhead?>(null)}
 LaunchedEffect(active){
  shown=null
  if(!active)return@LaunchedEffect
  val alerted=HashSet<Long>()
  var points=emptyList<CameraCandidate>()
  var centre:RoutePoint?=null
  while(true){
   val fix=latest
   val bearing=fix?.let{MotionPolicy.measuredBearing(it)}
   if(fix==null||bearing==null||fix.accuracy>35f)shown=null else{
    val at=RoutePoint(fix.lat,fix.lon)
    if(centre?.let{ArrivalPolicy.distance(it,at)<400}!=true){points=withContext(Dispatchers.IO){camerasAround(app,at)};centre=at}
    shown=CameraAlertPolicy.aheadByHeading(at,bearing.toFloat(),fix.speed,points)
    if(choice.cameras){
     val next=CameraAlertPolicy.aheadByHeading(at,bearing.toFloat(),fix.speed,points,alerted)
     if(next!=null&&audio?.alert(CameraAlertPolicy.phrase(next),level)==true)alerted.add(next.id)
    }
   }
   delay(700)
  }
 }
 return shown.takeIf{active}
}
