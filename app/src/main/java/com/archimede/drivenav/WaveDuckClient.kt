package com.archimede.drivenav

import android.content.*
import android.content.pm.PackageManager
import android.os.*
import java.security.MessageDigest

/** Optional local peer; failure never prevents navigation/TTS or OS audio focus. */
internal class WaveDuckClient(context:Context):AutoCloseable{
 private val app=context.applicationContext
 private val component=ComponentName("com.archimede.drivewave","com.archimede.drivewave.NavigationDuckService")
 private val reply=Messenger(Handler(Looper.getMainLooper()){true})
 private var connection:ServiceConnection?=null
 private var remote:Messenger?=null
 private var token=0
 private var sequence=0
 private var closed=false
 private var nextBind=0L
 @Suppress("DEPRECATION")
 private fun verifiedUid():Int?=try{
  val pm=app.packageManager
  val p=pm.getPackageInfo(component.packageName,if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
  val uid=p.applicationInfo?.uid
  val signatures=if(Build.VERSION.SDK_INT>=28)p.signingInfo?.apkContentsSigners else p.signatures
  val hashes=signatures?.map{MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString(""){b->"%02x".format(b.toInt() and 255)}}
  val info=pm.getServiceInfo(component,0)
  if(uid!=null&&p.sharedUserId==null&&pm.getPackagesForUid(uid)?.toSet()==setOf(component.packageName)&&hashes==listOf("4e5f5b2728262093b1ab3f5105d7ca8c3c600e233e4f7f80c24a3e825cb165d8")&&info.exported&&info.enabled&&info.applicationInfo.uid==uid)uid else null
 }catch(_:Exception){null}
 private fun connect(){
  val now=SystemClock.elapsedRealtime()
  if(closed||connection!=null||now<nextBind)return
  nextBind=now+5000
  val uid=verifiedUid()?:return
  val callback=object:ServiceConnection{
   override fun onServiceConnected(name:ComponentName,binder:IBinder){
    if(closed||connection!==this)return
    if(name!=component||verifiedUid()!=uid){disconnect();return}
    remote=Messenger(binder)
    if(token!=0)send(1,token)
   }
   override fun onServiceDisconnected(name:ComponentName){if(connection===this)disconnect()}
   override fun onBindingDied(name:ComponentName){if(connection===this)disconnect()}
   override fun onNullBinding(name:ComponentName){if(connection===this)disconnect()}
  }
  connection=callback
  try{if(!app.bindService(Intent().setComponent(component),callback,Context.BIND_AUTO_CREATE))connection=null}
  catch(_:Exception){connection=null}
 }
 private fun send(op:Int,value:Int){
  try{remote?.send(Message.obtain(null,op,1,value).apply{replyTo=reply})}
  catch(_:Exception){disconnect()}
 }
 fun begin(){
  if(closed)return
  end();sequence=if(sequence==Int.MAX_VALUE)1 else sequence+1;token=sequence
  if(remote!=null)send(1,token)else connect()
 }
 fun end(){
  val old=token;token=0
  if(old!=0)send(2,old)
 }
 private fun disconnect(){
  remote=null
  connection?.let{runCatching{app.unbindService(it)}}
  connection=null
 }
 override fun close(){if(closed)return;end();closed=true;disconnect()}
}
