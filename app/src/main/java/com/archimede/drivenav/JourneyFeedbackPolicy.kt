package com.archimede.drivenav

/** Conservative bounded retries; never weaken route match acceptance. */
internal object JourneyFeedbackPolicy {
 /** A computed but unattached route must not be retried against the same raw reference. */
 fun reuseReference(failures:Int):Boolean=failures==0
 fun retryDelay(hasCandidate:Boolean,failures:Int):Long =
  if(hasCandidate) when(failures.coerceAtLeast(1)){1->1500L;2->2500L;else->5000L}
  else when(failures.coerceAtLeast(1)){1->3000L;2->5000L;else->10000L}
 fun remainingFraction(seconds:Int?,initial:Int):Float =
  if(initial<=0||seconds==null) 0f else (seconds.toFloat()/initial.toFloat()).coerceIn(0f,1f)
}
