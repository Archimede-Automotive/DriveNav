package com.archimede.drivenav
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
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
 fun speak(message:String,volume:Float,interrupt:Boolean=false,onCompleted:(()->Unit)?=null):Boolean{
  val t=engine?:return false
  if(!ready||closed||volume<=0f||(!interrupt&&busy))return false
  if(audio.mode==AudioManager.MODE_IN_CALL||audio.mode==AudioManager.MODE_IN_COMMUNICATION)return false
  if(busy)stop()
  val requestSerial=serial+1
  val request=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).setOnAudioFocusChangeListener({change->if(change<0&&serial==requestSerial)stop()},handler).build()
  if(audio.requestAudioFocus(request)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){android.util.Log.d("DriveNavAudio","focus denied");return false}
  focus=request
  waveDuck.begin()
  val id="drivenav-"+(++serial);active=id;busy=true;completion=onCompleted
  val args=Bundle().apply{putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,volume.coerceIn(0f,1f))}
  if(t.speak(message,TextToSpeech.QUEUE_FLUSH,args,id)!=TextToSpeech.SUCCESS){finish(id);return false}
  handler.postDelayed(timeout,20000)
  return true
 }
 private fun finish(id:String?,completed:Boolean=false){if(id!=null&&active==id){val done=completion;completion=null;active=null;busy=false;handler.removeCallbacks(timeout);waveDuck.end();focus?.let{audio.abandonAudioFocusRequest(it)};focus=null;if(completed)done?.invoke() else android.util.Log.d("DriveNavAudio","utterance interrupted")}}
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
