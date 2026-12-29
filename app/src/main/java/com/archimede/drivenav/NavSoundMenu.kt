package com.archimede.drivenav

import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable internal fun NavSoundMenu(current:NavSound,camerasInstalled:Boolean,onSelect:(NavSound)->Unit,modifier:Modifier=Modifier){
 var open by remember{mutableStateOf(false)}
 Box(modifier){
  FilledTonalButton(onClick={open=true},modifier=Modifier.heightIn(min=56.dp)){Text("Audio: "+current.label+" ▾")}
  DropdownMenu(expanded=open,onDismissRequest={open=false}){
   NavSound.values().forEach{option->
    DropdownMenuItem(text={Text((if(option==current)"✓ " else "")+option.label)},onClick={open=false;onSelect(option)},modifier=Modifier.heightIn(min=56.dp))
   }
   if(!camerasInstalled)Text("Autovelox: archivio non scaricato",modifier=Modifier.padding(horizontal=12.dp,vertical=8.dp),style=MaterialTheme.typography.bodySmall)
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
