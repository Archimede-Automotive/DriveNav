package com.archimede.drivenav
/** No location storage: reject stale/future or superseded validation. */
internal object RerouteAcceptance{
 fun fresh(validated:Long,latest:Long?,now:Long):Boolean =
  validated>0 && latest!=null && latest>=validated && now>=latest &&
  now-validated<=3_000_000_000L && latest-validated<=1_500_000_000L
}
