package com.archimede.drivehome

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LastLocationRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

/** Used only after explicit consent, during the resumed Home lifecycle. */
internal class GooglePositionSession(private val context:Context,private val onFix:(Location,Boolean)->Unit) {
 private var client:FusedLocationProviderClient?=null
 private var token:CancellationTokenSource?=null
 private var active=false
 private val callback=object:LocationCallback(){
  override fun onLocationResult(result:LocationResult){result.lastLocation?.let{deliver(it,false)}}
 }
 private fun deliver(fix:Location,cached:Boolean) {
  if(!active)return
  val age=(SystemClock.elapsedRealtimeNanos()-fix.elapsedRealtimeNanos)/1_000_000L
  onFix(fix,cached || age>3000L)
 }
 @SuppressLint("MissingPermission")
 fun start():Boolean {
  if(active)return true
  if(ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return false
  if(runCatching{GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)}.getOrDefault(ConnectionResult.SERVICE_MISSING)!=ConnectionResult.SUCCESS)return false
  return try {
   val api=LocationServices.getFusedLocationProviderClient(context)
   client=api;active=true
   val cancellation=CancellationTokenSource();token=cancellation
   api.getLastLocation(LastLocationRequest.Builder().setMaxUpdateAgeMillis(30_000L).build())
    .addOnSuccessListener{fix->if(fix!=null)deliver(fix,true)}
   api.getCurrentLocation(CurrentLocationRequest.Builder().setPriority(Priority.PRIORITY_HIGH_ACCURACY).setMaxUpdateAgeMillis(10_000L).setDurationMillis(20_000L).build(),cancellation.token)
    .addOnSuccessListener{fix->if(fix!=null)deliver(fix,false)}
   api.requestLocationUpdates(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY,1000L).setMinUpdateIntervalMillis(1000L).setMaxUpdateAgeMillis(10_000L).setWaitForAccurateLocation(false).build(),callback,Looper.getMainLooper())
    .addOnSuccessListener{if(!active)api.removeLocationUpdates(callback)}
    .addOnFailureListener{if(active)stop()}
   true
  } catch(_:Exception){stop();false}
 }
 fun stop() {
  active=false;token?.cancel();token=null
  client?.let{runCatching{it.removeLocationUpdates(callback)}};client=null
 }
}
