package com.archimede.drivenav

/** Pure layout and geometry policies, with no change to routing or gestures. */
internal data class MiniCockpitLayout(val controlBand:Float,val glyph:Float,val distance:Int,val instruction:Int,val exitNumber:Int)
internal object MiniCockpitPolicy{
 fun forWidth(width:Float):MiniCockpitLayout{
  val w=width.takeIf{it.isFinite()&&it>0f}?:160f
  return MiniCockpitLayout((w*.20f).coerceIn(34f,76f),(w*.23f).coerceIn(28f,50f),
   if(w<145f)17 else if(w<200f)20 else 22,if(w<145f)11 else 13,if(w<145f)13 else 18)
 }
}
internal object RoundaboutGlyphPolicy{
 fun angle(exitAngle:Float):Float?=exitAngle.takeIf{it.isFinite()}?.let{((it-90f)%360f+360f)%360f}
 fun sweep(out:Float,clockwise:Boolean):Float{
  val degrees=if(clockwise)((out-90f+720f)%360f) else ((90f-out+720f)%360f)
  val travel=if(degrees<20f)340f else degrees
  return if(clockwise)travel else -travel
 }
}
