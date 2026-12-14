package com.archimede.drivenav

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Only downloaded cartographic candidates; not a verified enforcement alert feed. */
@Composable internal fun rememberLocalCameraPoints(viewport:MapViewport?,enabled:Boolean,revision:Int):List<CameraCandidate>{
 val app=LocalContext.current.applicationContext
 val latest by rememberUpdatedState(viewport)
 var points by remember{mutableStateOf<List<CameraCandidate>>(emptyList())}
 LaunchedEffect(enabled,revision){
  points=emptyList()
  if(!enabled)return@LaunchedEffect
  var covered:MapViewport?=null
  while(true){
   val area=latest?.takeIf{it.valid()}
   if(area==null){covered=null;points=emptyList()}
   else if(covered?.covers(area)!=true){
    val query=area.expanded()
    val found=withContext(Dispatchers.IO){
     try{
      LocalCameraArchive.viewport(LocalCameraDownload.directory(app),query.south,query.west,query.north,query.east).take(256).mapNotNull{row->
       val kind=when(row.type){"fixed"->CameraCandidateKind.FIXED;"average"->CameraCandidateKind.AVERAGE;"red_light"->CameraCandidateKind.RED_LIGHT;else->null}
       kind?.let{CameraCandidate(row.id,row.lat,row.lon,it)}
      }
     }catch(e:CancellationException){throw e}catch(_:Exception){emptyList()}
    }
    if(query.covers(latest)){points=found;covered=query}else{points=emptyList();covered=null}
   }
   delay(350)
  }
 }
 return if(enabled&&viewport?.valid()==true)points.filter{viewport.contains(it)}else emptyList()
}
