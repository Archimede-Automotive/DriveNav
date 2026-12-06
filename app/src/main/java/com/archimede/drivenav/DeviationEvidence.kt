package com.archimede.drivenav
/** Require several distinct, reasonably accurate fixes before declaring a deviation. */
internal data class DeviationEvidence(val first:Long=0,val last:Long=0,val count:Int=0,val fast:Boolean=false){
 val confirmed:Boolean get()=count>=3 && last-first>=(if(fast)2_500_000_000L else 5_000_000_000L)
 fun observe(nanos:Long,accuracy:Float,clearDeviation:Boolean=false):DeviationEvidence{
  if(!accuracy.isFinite()||accuracy !in 0.1f..25f||nanos<=0)return DeviationEvidence()
  if(nanos<=last)return this
  if(count==0||nanos-last>10_000_000_000L)return DeviationEvidence(nanos,nanos,1,clearDeviation)
  return copy(last=nanos,count=count+1,fast=fast&&clearDeviation)
 }
}
