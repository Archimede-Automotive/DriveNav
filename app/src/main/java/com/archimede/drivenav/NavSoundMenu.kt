package com.archimede.drivenav

import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private fun soundIcon(sound:NavSound)=when(sound){
 NavSound.MUTE->R.drawable.ic_sound_off
 NavSound.CAMERAS->R.drawable.ic_sound_alerts
 NavSound.ALL->R.drawable.ic_sound_on
}

/** One round speaker button that opens into the three familiar choices:
 * muted, alerts only, everything. */
@Composable internal fun NavSoundMenu(current:NavSound,camerasInstalled:Boolean,onSelect:(NavSound)->Unit,modifier:Modifier=Modifier){
 var open by remember{mutableStateOf(false)}
 LaunchedEffect(open){if(open){delay(6000);open=false}}
 Column(modifier,horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(6.dp)){
  Surface(shape=CircleShape,color=MaterialTheme.colorScheme.surface,contentColor=MaterialTheme.colorScheme.onSurface,shadowElevation=6.dp){
   Row{
    val shown=if(open)listOf(NavSound.MUTE,NavSound.CAMERAS,NavSound.ALL) else listOf(current)
    shown.forEach{option->
     IconButton(onClick={if(open){open=false;onSelect(option)}else open=true},modifier=Modifier.size(56.dp)){
      Icon(painterResource(soundIcon(option)),contentDescription="Audio: "+option.label,modifier=Modifier.size(30.dp),
       tint=if(option==current)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
     }
    }
   }
  }
  if(open){
   Surface(shape=MaterialTheme.shapes.small,color=MaterialTheme.colorScheme.surface,contentColor=MaterialTheme.colorScheme.onSurface){
    Text(if(camerasInstalled)"Silenzioso · Solo autovelox · Tutto" else "Autovelox: archivio non scaricato",modifier=Modifier.padding(horizontal=10.dp,vertical=4.dp),style=MaterialTheme.typography.labelMedium)
   }
  }
 }
}

@Composable internal fun CameraNotice(camera:CameraAhead,modifier:Modifier=Modifier){
 Surface(modifier,color=Color(0xFFFFCF85),contentColor=Color(0xFF231600),shape=MaterialTheme.shapes.large,shadowElevation=6.dp){
  Text(CameraAlertPolicy.label(camera.kind)+" · "+CameraAlertPolicy.rounded(camera.metres)+" m",modifier=Modifier.padding(horizontal=16.dp,vertical=10.dp),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
 }
}

/** Opens the system screen that installs the offline voice; some head units
 * have no such screen, and the user is then told so. */
@Composable internal fun VoiceInstallButton(){
 val context=LocalContext.current
 var failed by remember{mutableStateOf(false)}
 Column{
  OutlinedButton(onClick={
   failed=listOf(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA,"com.android.settings.TTS_SETTINGS").none{action->
    runCatching{context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}.isSuccess
   }
  }){Text("Installa voce italiana")}
  Text(if(failed)"Nessuna schermata disponibile: installa dal Play Store i servizi vocali di Google." else "Dopo l’installazione chiudi e riapri DriveNav.",style=MaterialTheme.typography.bodySmall)
 }
}
