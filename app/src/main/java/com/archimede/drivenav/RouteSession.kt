package com.archimede.drivenav
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Job

/** Retains an already-started CPU calculation across activity recreation.
 * No background GPS, no guarantee after OS process death. */
internal class RouteSession:ViewModel(){
 val target=mutableStateOf<CityResult?>(null)
 val routeGeneration=mutableIntStateOf(0)
 val routes=mutableStateOf<List<RouteChoice>>(emptyList())
 val chosen=mutableIntStateOf(0)
 val routeBusy=mutableStateOf(false)
 val routeError=mutableStateOf<String?>(null)
 val routePartial=mutableStateOf(false)
 val routeJob=mutableStateOf<Job?>(null)
 val routeFollowing=mutableStateOf(false)
 var libraryKey:String?=null
 override fun onCleared(){routeJob.value?.cancel();super.onCleared()}
}
