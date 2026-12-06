package com.archimede.drivenav
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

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
