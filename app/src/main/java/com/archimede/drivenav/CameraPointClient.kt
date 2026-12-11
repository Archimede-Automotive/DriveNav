package com.archimede.drivenav

import android.content.*
import android.content.pm.PackageManager
import android.os.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.security.MessageDigest
import kotlinx.coroutines.delay

/** Only foreground map, read-only points. No warning, no second location listener. */
@Composable internal fun rememberCameraCandidates(viewport:MapViewport?,enabled:Boolean):List<CameraCandidate>{
 val app=LocalContext.current.applicationContext
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 var foreground by remember(lifecycle){mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))}
 DisposableEffect(lifecycle){
  val observer=LifecycleEventObserver{_,_->foreground=lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)}
  lifecycle.addObserver(observer)
  onDispose{lifecycle.removeObserver(observer)}
 }
 val latest by rememberUpdatedState(viewport)
 var result by remember{mutableStateOf<List<CameraCandidate>>(emptyList())}
 LaunchedEffect(enabled,foreground){
  result=emptyList()
  if(!enabled||!foreground)return@LaunchedEffect
  var published: MapViewport?=null
  var receivedAt=0L
  val client=CameraPointClient(app){fix,points->
   if(fix==null){published=null;receivedAt=0L;result=emptyList()}
   else if(fix.covers(latest)){
    published=fix;receivedAt=SystemClock.elapsedRealtime();result=points
   }
   // A delayed reply for an old viewport must not erase a still-valid publication.
  }
  try{
   while(true){
    val area=latest?.takeIf{it.valid()}
    if(published?.covers(area)!=true||SystemClock.elapsedRealtime()-receivedAt>8000L){published=null;result=emptyList()}
    if(area!=null)client.offer(area.expanded())else client.disconnect()
    delay(250)
   }
  }finally{client.close();result=emptyList()}
 }
 return if(enabled&&foreground&&viewport?.valid()==true)result.filter{viewport.contains(it)} else emptyList()
}
private class CameraPointClient(context:Context,private val report:(MapViewport?,List<CameraCandidate>)->Unit):AutoCloseable{
 private val app=context.applicationContext
 private val handler=Handler(Looper.getMainLooper())
 private val component=ComponentName("com.archimede.driveroad","com.archimede.driveroad.manager.CameraCandidateService")
 private val pin="0f7daad9a95d79d39996d4b9764f83d43a06aea0ab29066c0314436041ca25b5"
 private var peer=-1
 private var conn:ServiceConnection?=null
 private var remote:Messenger?=null
 private var back:Messenger?=null
 private var pending:MapViewport?=null
 private var serial=0
 private var nextBind=0L
 private var nextQuery=0L
 private var closed=false
 private val timeout=Runnable{disconnect()}
 @Suppress("DEPRECATION")
 private fun verifiedUid():Int?=try{
  val pm=app.packageManager
  val p=pm.getPackageInfo(component.packageName,if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
  val uid=p.applicationInfo?.uid
  val signatures=if(Build.VERSION.SDK_INT>=28)p.signingInfo?.apkContentsSigners else p.signatures
  val hashes=signatures?.map{MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString(""){b->"%02x".format(b.toInt() and 255)}}
  val info=pm.getServiceInfo(component,PackageManager.MATCH_DISABLED_COMPONENTS)
  uid?.takeIf{p.sharedUserId==null&&pm.getPackagesForUid(uid)?.toSet()==setOf(component.packageName)&&hashes==listOf(pin)&&info.exported&&info.applicationInfo.uid==uid&&pm.getComponentEnabledSetting(component)==PackageManager.COMPONENT_ENABLED_STATE_ENABLED}
 }catch(_:Exception){null}
 private fun connect(now:Long){
  if(closed||conn!=null||now<nextBind)return
  nextBind=now+10000
  val uid=verifiedUid()?:return
  peer=uid
  val callback=object:ServiceConnection{
   override fun onServiceConnected(name:ComponentName,binder:IBinder){
    if(conn!==this||closed)return
    if(name!=component||verifiedUid()!=uid){disconnect();return}
    remote=Messenger(binder);handler.removeCallbacks(timeout)
   }
   override fun onServiceDisconnected(name:ComponentName){if(conn===this)disconnect()}
   override fun onBindingDied(name:ComponentName){if(conn===this)disconnect()}
   override fun onNullBinding(name:ComponentName){if(conn===this)disconnect()}
  }
  conn=callback
  back=Messenger(Handler(Looper.getMainLooper()){m->
   if(conn===callback&&!closed)receive(m)
   true
  })
  try{
   if(!app.bindService(Intent().setComponent(component),callback,Context.BIND_AUTO_CREATE)){conn=null;back=null}
   else handler.postDelayed(timeout,10000)
  }catch(_:Exception){conn=null;back=null}
 }
 private fun receive(m:Message){
  val fix=pending?:return
  if(m.sendingUid!=peer||m.what!=100||m.arg1!=1||m.arg2!=serial)return
  pending=null;handler.removeCallbacks(timeout)
  val data=m.data
  if(!data.getBoolean("ok")||data.containsKey("fixElapsed")){report(null,emptyList());return}
  val points=CameraCandidatePolicy.decode(data.getLongArray("ids"),data.getDoubleArray("lats"),data.getDoubleArray("lons"),data.getStringArray("types"),512).filter{fix.contains(it)}
  report(fix,points)
 }
 fun offer(fix:MapViewport){
  if(closed)return
  val now=SystemClock.elapsedRealtime()
  if(remote==null){connect(now);return}
  if(pending!=null||now<nextQuery)return
  nextQuery=now+2500L
  pending=fix
  try{
   remote?.send(Message.obtain(null,3,1,++serial).apply{
    replyTo=back
    data=Bundle().apply{putDouble("south",fix.south);putDouble("west",fix.west);putDouble("north",fix.north);putDouble("east",fix.east)}
   })
   handler.postDelayed(timeout,3000)
  }catch(_:Exception){disconnect()}
 }
 fun disconnect(){
  report(null,emptyList())
  if(conn==null)return
  handler.removeCallbacks(timeout)
  conn?.let{runCatching{app.unbindService(it)}}
  conn=null;remote=null;back=null;pending=null;peer=-1
  nextBind=SystemClock.elapsedRealtime()+3000L
 }
 override fun close(){closed=true;disconnect()}
}
