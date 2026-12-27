package com.archimede.drivenav

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Local cartographic points, independent of GPS and DriveRoad. */
@Composable internal fun rememberLocalSignalPoints(viewport:MapViewport?,enabled:Boolean,revision:Int):List<CameraCandidate>{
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
     try{LocalSignalDownload.viewport(app,query)}
     catch(e:CancellationException){throw e}
     catch(_:Exception){emptyList()}
    }
    if(query.covers(latest)){points=found;covered=query}else{points=emptyList();covered=null}
   }
   delay(350)
  }
 }
 return if(enabled&&viewport?.valid()==true)points.filter{viewport.contains(it)}else emptyList()
}
