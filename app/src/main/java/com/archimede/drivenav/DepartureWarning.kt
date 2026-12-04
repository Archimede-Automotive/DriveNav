package com.archimede.drivenav
import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.Locale

@Composable internal fun rememberDepartureVoice(context:Context): (()->Unit)?{
 var tts by remember{mutableStateOf<TextToSpeech?>(null)}
 var ready by remember{mutableStateOf(false)}
 DisposableEffect(context){
  val engine=TextToSpeech(context.applicationContext){status->ready=status==TextToSpeech.SUCCESS}
  tts=engine
  onDispose{ready=false;tts=null;engine.stop();engine.shutdown()}
 }
 val engine=tts
 return if(ready&&engine!=null){{ 
  // Only an already-installed Italian offline voice. No download/network request.
  runCatching{
   val local=engine.voices?.firstOrNull{it.locale.language==Locale.ITALIAN.language&&!it.isNetworkConnectionRequired}
   if(local!=null && engine.setVoice(local)==TextToSpeech.SUCCESS)engine.speak("Controlla i fari e allaccia le cinture.",TextToSpeech.QUEUE_FLUSH,null,"departure")
  }
  Unit
 }} else null
}
@Composable internal fun DepartureWarning(pulse:Int,modifier:Modifier=Modifier){
 var visible by remember(pulse){mutableStateOf(true)}
 var bright by remember(pulse){mutableStateOf(true)}
 LaunchedEffect(pulse){repeat(10){delay(500);bright=!bright};visible=false}
 if(visible)Surface(modifier,shape=MaterialTheme.shapes.medium,color=Color(0xFF131D2B)){
  Row(Modifier.padding(10.dp),horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.CenterVertically){
   Icon(painterResource(R.drawable.ic_nav_lights),contentDescription="Controlla i fari",tint=if(bright)Color(0xFF80E4A5)else Color(0xFF639B78),modifier=Modifier.size(32.dp))
   Icon(painterResource(R.drawable.ic_nav_belt),contentDescription="Allaccia la cintura",tint=if(bright)Color(0xFFFFCF85)else Color(0xFFB88C56),modifier=Modifier.size(32.dp))
  }
 }
}
