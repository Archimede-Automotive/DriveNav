package com.archimede.drivenav
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Job

/** Process-local route state. The active journey outlives its Activity;
 * no location or route is persisted and no automatic restart after process death. */
internal class RouteState{
 val target=mutableStateOf<CityResult?>(null)
 val routeGeneration=mutableIntStateOf(0)
 val routes=mutableStateOf<List<RouteChoice>>(emptyList())
 val chosen=mutableIntStateOf(0)
 val routeBusy=mutableStateOf(false)
 val routeError=mutableStateOf<String?>(null)
 val routePartial=mutableStateOf(false)
 val routeJob=mutableStateOf<Job?>(null)
 val routeFollowing=mutableStateOf(false)
 val nationalUpdating=mutableStateOf(false)
 val overview=mutableStateOf(false)
 val arrivalNotice=mutableStateOf<ArrivalNotice?>(null)
 val initialJourneySeconds=mutableIntStateOf(0)
 val rerouteTiming=mutableStateOf<RerouteTiming?>(null)
 val cameraAhead=mutableStateOf<CameraAhead?>(null)
 /** Destination to resume after an intermediate stop; survives the end of the first leg. */
 val finalTarget=mutableStateOf<CityResult?>(null)
 val sharedRoadStats=mutableStateOf(com.archimede.roadshared.SharedRoadStats())
 val centralLimit=mutableStateOf<RoadLimit?>(null)
 val routeProgress=mutableStateOf<RouteProgress?>(null)
 val progressState=mutableStateOf(ProgressState.WAITING)
 var trackedPreview:RoutePreview?=null
 var libraryKey:String?=null
 fun endJourney(){
  routeGeneration.intValue++;routeJob.value?.cancel();routeJob.value=null
  target.value=null;routes.value=emptyList();chosen.intValue=0;routeBusy.value=false
  routeError.value=null;routePartial.value=false;cameraAhead.value=null;routeProgress.value=null;progressState.value=ProgressState.WAITING
  initialJourneySeconds.intValue=0;centralLimit.value=null;trackedPreview=null;overview.value=false;routeFollowing.value=false
 }
}
internal class RouteSession:ViewModel(){
 val state=JourneyRegistry.state
 override fun onCleared(){
  if(!state.routeFollowing.value){state.routeGeneration.intValue++;state.routeJob.value?.cancel();state.routeBusy.value=false}
  super.onCleared()
 }
}
