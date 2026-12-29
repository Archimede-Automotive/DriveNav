package com.archimede.drivenav
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Locale
internal class OfflineVoice(context:Context){
 private val app=context.applicationContext
 private var beepPlayer:MediaPlayer?=null
 private val handler=Handler(Looper.getMainLooper())
 private val waveDuck=WaveDuckClient(context.applicationContext)
 private val audio=context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
 private val attrs=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
 private var engine:TextToSpeech?=null
 private var focus:AudioFocusRequest?=null
 private var serial=0
 private var active:String?=null
 private var closed=false
 private var completion:(()->Unit)?=null
 private var warningFailure:(()->Unit)?=null
 var ready by mutableStateOf(false)
  private set
 var busy by mutableStateOf(false)
  private set
 private val timeout=Runnable{stop()}
 init{
  engine=TextToSpeech(context.applicationContext){status->handler.post{
   if(!closed&&status==TextToSpeech.SUCCESS){
    val t=engine
    val local=t?.voices?.filter{it.locale.language==Locale.ITALIAN.language&&!it.isNetworkConnectionRequired&&!it.features.orEmpty().contains("notInstalled")}?.maxByOrNull{it.quality}
    ready=local!=null&&t?.setVoice(local)==TextToSpeech.SUCCESS
    if(ready)t?.setAudioAttributes(attrs)
   }
  }}
  engine?.setOnUtteranceProgressListener(object:UtteranceProgressListener(){
   override fun onStart(utteranceId:String?){}
   override fun onDone(utteranceId:String?){handler.post{finish(utteranceId,true)}}
   override fun onStop(utteranceId:String?,interrupted:Boolean){handler.post{finish(utteranceId)}}
   @Deprecated("Android legacy callback") override fun onError(utteranceId:String?){handler.post{finish(utteranceId)}}
   override fun onError(utteranceId:String?,errorCode:Int){handler.post{finish(utteranceId)}}
  })
 }
 private fun begin(volume:Float,interrupt:Boolean,onCompleted:(()->Unit)?):String?{
  if(closed||!volume.isFinite()||volume<=0f||(!interrupt&&busy))return null
  if(audio.mode==AudioManager.MODE_IN_CALL||audio.mode==AudioManager.MODE_IN_COMMUNICATION||audio.mode==AudioManager.MODE_RINGTONE)return null
  if(busy)stop()
  val requestSerial=serial+1
  val request=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).setOnAudioFocusChangeListener({change->if(change<0&&serial==requestSerial)stop()},handler).build()
  if(audio.requestAudioFocus(request)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){android.util.Log.d("DriveNavAudio","focus denied");return null}
  focus=request
  waveDuck.begin()
  val id="drivenav-"+(++serial);active=id;busy=true;completion=onCompleted
  handler.postDelayed(timeout,20000)
  return id
 }
 private fun submit(message:String,volume:Float,id:String):Boolean{
  val args=Bundle().apply{putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,volume.coerceIn(0f,1f))}
  if(!ready||engine?.speak(message,TextToSpeech.QUEUE_FLUSH,args,id)!=TextToSpeech.SUCCESS){finish(id);return false}
  return true
 }
 fun speak(message:String,volume:Float,interrupt:Boolean=false,onCompleted:(()->Unit)?=null):Boolean{
  if(!ready)return false
  val id=begin(volume,interrupt,onCompleted)?:return false
  return submit(message,volume,id)
 }
 fun canWarn(mode:SpeedAlertMode,volume:Float)=!closed&&!busy&&volume>0f&&mode!=SpeedAlertMode.OFF&&(!mode.voice||mode.beep||ready)&&
  audio.mode!=AudioManager.MODE_IN_CALL&&audio.mode!=AudioManager.MODE_IN_COMMUNICATION&&audio.mode!=AudioManager.MODE_RINGTONE
 fun warn(mode:SpeedAlertMode,approximate:Boolean,volume:Float,onFailed:(()->Unit)?=null):Boolean{
  if(!canWarn(mode,volume))return false
  return play(SpeedAlertPolicy.phrase(approximate),mode.beep,mode.voice,volume,onFailed)
 }
 /** Beep first, so the alert is heard even without an installed Italian voice. */
 fun alert(message:String,volume:Float)=canWarn(SpeedAlertMode.BEEP,volume)&&play(message,true,true,volume,null)
 private fun play(message:String,beep:Boolean,speech:Boolean,volume:Float,onFailed:(()->Unit)?):Boolean{
  val id=begin(volume,false,null)?:return false
  warningFailure=onFailed
  if(!beep)return submit(message,volume,id)
  val requestedAt=android.os.SystemClock.elapsedRealtime()
  try{
   val player=MediaPlayer.create(app,R.raw.drive_speed_double_beep,attrs,0)?:error("beep unavailable")
   beepPlayer=player
   val level=volume.coerceIn(0f,1f)
   player.setVolume(level,level)
   player.setOnErrorListener{_,_,_->finish(id);true}
   player.setOnCompletionListener{
    if(active==id&&beepPlayer===player){
     beepPlayer=null;runCatching{player.release()}
     warningFailure=null // Do not repeat a completed beep if optional TTS fails.
     android.util.Log.d("DriveNavAudio","speed beep completed in ${android.os.SystemClock.elapsedRealtime()-requestedAt} ms")
     if(speech&&ready&&audio.mode==AudioManager.MODE_NORMAL)submit(message,volume,id)else finish(id,true)
    }
   }
   player.start()
   android.util.Log.d("DriveNavAudio","speed beep start submitted in ${android.os.SystemClock.elapsedRealtime()-requestedAt} ms")
   return true
  }catch(_:Exception){finish(id);return false}
 }
 private fun finish(id:String?,completed:Boolean=false){if(id!=null&&active==id){val done=completion;val failed=warningFailure;completion=null;warningFailure=null;active=null;busy=false;handler.removeCallbacks(timeout);beepPlayer?.let{runCatching{it.release()}};beepPlayer=null;waveDuck.end();focus?.let{audio.abandonAudioFocusRequest(it)};focus=null;if(completed)done?.invoke() else {android.util.Log.d("DriveNavAudio","utterance interrupted");failed?.invoke()}}}
 fun stop(){val id=active;engine?.stop();finish(id)}
 fun close(){closed=true;stop();waveDuck.close();ready=false;engine?.shutdown();engine=null}
}
@Composable internal fun rememberOfflineVoice(context:Context):OfflineVoice{
 val voice=remember(context){OfflineVoice(context)}
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 DisposableEffect(voice,lifecycle){
  val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_PAUSE)voice.stop()}
  lifecycle.addObserver(observer)
  onDispose{lifecycle.removeObserver(observer);voice.close()}
 }
 return voice
}
