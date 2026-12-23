package com.archimede.drivenav
/** Normal confirmation still requires three distinct fixes over four seconds.
 * A separate consecutive clear-evidence window may qualify for the fast path
 * even if the first fix was ambiguous. Never carry clear evidence across a gap. */
internal data class DeviationEvidence(
 val first:Long=0,val last:Long=0,val count:Int=0,
 val clearFirst:Long=0,val clearCount:Int=0
){
 val fast:Boolean get()=clearCount>=3&&last-clearFirst>=2_000_000_000L
 val confirmed:Boolean get()=fast||(count>=3&&last-first>=4_000_000_000L)
 fun observe(nanos:Long,accuracy:Float,clearDeviation:Boolean=false):DeviationEvidence{
  if(!accuracy.isFinite()||accuracy !in 0.1f..25f||nanos<=0)return DeviationEvidence()
  if(nanos<=last)return this
  if(count==0||nanos-last>10_000_000_000L)return DeviationEvidence(nanos,nanos,1,if(clearDeviation)nanos else 0,if(clearDeviation)1 else 0)
  val continues=clearDeviation&&clearCount>0&&nanos-last<=3_500_000_000L
  return copy(last=nanos,count=count+1,clearFirst=if(!clearDeviation)0 else if(continues)clearFirst else nanos,
   clearCount=if(!clearDeviation)0 else if(continues)clearCount+1 else 1)
 }
}
