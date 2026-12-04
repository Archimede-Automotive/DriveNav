package com.archimede.drivehome

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

data class RadioState(
 val verified:Boolean=false,val connected:Boolean=false,
 val title:String?=null,val subtitle:String?=null,val artwork:Bitmap?=null,
 val playing:Boolean=false,val canPlay:Boolean=false,val canPause:Boolean=false,
 val canStop:Boolean=false,val canPrevious:Boolean=false,val canNext:Boolean=false
)
class DriveWaveSession(private val context:Context) {
 private val pkg="com.archimede.drivewave"
 private val digest="4e5f5b2728262093b1ab3f5105d7ca8c3c600e233e4f7f80c24a3e825cb165d8"
 private var future:ListenableFuture<MediaController>?=null
 private var controller:MediaController?=null
 private var active=false
 var state by mutableStateOf(RadioState())
  private set
 private val playerListener=object:Player.Listener {
  override fun onEvents(player:Player,events:Player.Events) { refresh() }
 }
 fun start() {
  if(active) return
  active=true
  val verified=hasExactSigner(context,pkg,digest)
  state=RadioState(verified=verified)
  if(!verified) return
  try {
   val token=SessionToken(context,ComponentName(pkg,"com.archimede.drivewave.RadioService"))
   val pending=MediaController.Builder(context,token).setListener(object:MediaController.Listener {
    override fun onDisconnected(c:MediaController) {
     if(controller===c) {
      controller=null
      state=RadioState(verified=true)
     }
    }
   }).buildAsync()
   future=pending
   pending.addListener({
    if(active && future===pending) {
     val c=runCatching{pending.get()}.getOrNull()
     if(c!=null && hasExactSigner(context,pkg,digest)) {
      controller=c
      c.addListener(playerListener)
      refresh()
     } else {
      state=RadioState(verified=hasExactSigner(context,pkg,digest))
     }
    }
   },ContextCompat.getMainExecutor(context))
  } catch (_:Exception) { state=RadioState(verified=true) }
 }
 fun close() {
  active=false
  controller?.removeListener(playerListener)
  controller=null
  future?.let{MediaController.releaseFuture(it)}
  future=null
  state=RadioState()
 }
 private var lastArtwork:ByteArray?=null
 private var lastBitmap:Bitmap?=null
 private fun refresh() {
  val c=controller ?: return
  val metadata=c.mediaMetadata
  val bytes=metadata.artworkData
  if(!java.util.Arrays.equals(lastArtwork,bytes)) {
   lastArtwork=bytes
   lastBitmap=if(bytes!=null && bytes.size<=2_000_000) runCatching {
    val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
    var sample=1
    while(maxOf(opts.outWidth,opts.outHeight)/sample>256) sample*=2
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})
   }.getOrNull() else null
  }
  val title=(metadata.title ?: metadata.displayTitle)?.toString()?.takeIf{it.isNotBlank()}
  val subtitle=(metadata.artist ?: metadata.subtitle)?.toString()?.takeIf{it.isNotBlank() && it!=title}
  val hasItem=c.currentMediaItem!=null
  val playPause=c.isCommandAvailable(Player.COMMAND_PLAY_PAUSE) && hasItem
  state=RadioState(verified=true,connected=true,title=title,subtitle=subtitle,artwork=lastBitmap,
   playing=c.playWhenReady && c.playbackState!=Player.STATE_IDLE && c.playbackState!=Player.STATE_ENDED,
   canPlay=playPause && (c.playbackState!=Player.STATE_IDLE || c.isCommandAvailable(Player.COMMAND_PREPARE)),canPause=playPause,
   canStop=hasItem && c.isCommandAvailable(Player.COMMAND_STOP),
   canPrevious=c.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) && c.hasPreviousMediaItem(),
   canNext=c.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) && c.hasNextMediaItem())
 }
 fun toggle() {
  val c=controller ?: return
  if(state.playing && state.canPause) c.pause()
  else if(state.canPlay) { if(c.playbackState==Player.STATE_IDLE) c.prepare(); c.play() }
 }
 fun stop() { val c=controller ?: return; if(state.canStop) { if(state.canPause)c.pause();c.stop() } }
 fun previous() { if(state.canPrevious)controller?.seekToPreviousMediaItem() }
 fun next() { if(state.canNext)controller?.seekToNextMediaItem() }
}
