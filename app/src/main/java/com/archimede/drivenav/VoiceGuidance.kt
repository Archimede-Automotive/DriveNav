package com.archimede.drivenav
/** Speed-dependent approach prompts, deduplicated by route maneuver. */
internal class VoiceGuidance{
 private val spoken=mutableMapOf<Int,Int>()
 data class Prompt(val index:Int,val stage:Int,val text:String)
 fun candidate(ahead:ManeuverAhead?,speed:Float?):Prompt?{
  val a=ahead?:return null
  if(a.hint.kind==ManeuverKind.STRAIGHT||a.inside)return null
  val v=speed?.takeIf{it.isFinite()&&it>=0}?:0f
  val near=(v*4+12).coerceIn(25f,140f);val far=if(a.hint.motorwayExit)(v*22+80).coerceIn(250f,900f)else (v*14+45).coerceIn(100f,600f)
  val stage=when{a.metres<=near->2;a.metres<=far->1;else->0}
  if(stage<=(spoken[a.hint.index]?:0))return null
  val text=if(stage==1)"Tra ${distancePhrase(a.metres)}, "+phrase(a.hint).replaceFirstChar{it.lowercase()}else phrase(a.hint)
  return Prompt(a.hint.index,stage,text+if(stage==2&&a.next!=null&&a.next.kind!=ManeuverKind.STRAIGHT)". Poi "+phrase(a.next).replaceFirstChar{it.lowercase()}else "")
 }
 fun mark(p:Prompt){spoken[p.index]=p.stage}
 companion object{
   fun distancePhrase(metres:Int):String {
   val rounded=((metres.coerceIn(0,1000000)+25)/50*50).coerceAtLeast(50)
   return if(rounded<1000) "$rounded metri" else if(rounded==1000) "1 chilometro" else
    java.text.DecimalFormat("0.#",java.text.DecimalFormatSymbols(java.util.Locale.ITALIAN)).format(rounded/1000.0)+" chilometri"
  }
  private val ordinals=listOf("prima","seconda","terza","quarta","quinta","sesta","settima","ottava","nona","decima")
  fun phrase(h:RouteManeuver)=if(h.kind==ManeuverKind.ROUNDABOUT){if(h.exit in 1..10)"Alla rotatoria, prendi la "+ordinals[h.exit-1]+" uscita" else if(h.exit>0)"Alla rotatoria, prendi l'uscita numero "+h.exit else "Segui la rotatoria"}else h.highway?.let{val number=it.ref?.let{r->" numero "+r}.orEmpty();val name=it.name?.let{n->", "+n}.orEmpty();"Prendi l'uscita"+number+name} ?: h.kind.instruction}
}
