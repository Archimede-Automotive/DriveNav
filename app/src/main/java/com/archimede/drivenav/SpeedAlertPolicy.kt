package com.archimede.drivenav
internal enum class SpeedAlertMode(val label:String,val beep:Boolean,val voice:Boolean){
 BEEP("Doppio bip",true,false), VOICE("Voce",false,true),
 BOTH("Doppio bip + voce",true,true), OFF("Disattivato",false,false)
}
internal object SpeedAlertPolicy{
 fun phrase(approximate:Boolean)=if(approximate)"Verifica il limite di velocità." else "Limite di velocità superato."
 fun mode(saved:String?,legacy:Boolean?):SpeedAlertMode=
  SpeedAlertMode.entries.firstOrNull{it.name==saved}?:if(legacy==false)SpeedAlertMode.OFF else SpeedAlertMode.BEEP
}
