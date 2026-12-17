package com.archimede.drivenav
/** No location storage: reject stale/future or superseded validation. */
internal object RerouteAcceptance{
 fun fresh(validated:Long,latest:Long?,now:Long):Boolean =
  validated>0 && latest!=null && latest>=validated && now>=latest &&
  now-validated<=3_000_000_000L && latest-validated<=1_500_000_000L
 const val MAX_ATTACH_ATTEMPTS=3
 const val MAX_RETRY_WINDOW_MS=900L
 /** Retry matching against a newer fresh fix only; no waiting, no wider tolerance. */
 fun retry(attempts:Int,elapsedMs:Long,used:Long?,latest:Long?,now:Long,validated:Long?):Boolean =
  attempts<MAX_ATTACH_ATTEMPTS&&elapsedMs in 0..MAX_RETRY_WINDOW_MS&&latest!=null&&
  latest>(used?:0L)&&now>=latest&&now-latest<=3_000_000_000L&&
  (validated==null||!fresh(validated,latest,now))
}
