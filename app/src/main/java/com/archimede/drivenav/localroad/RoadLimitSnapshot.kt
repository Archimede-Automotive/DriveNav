package com.archimede.drivenav.localroad

/** Version-one internal response shape. No position, route, history or user identity.
 * Not a transport/authentication implementation. Revocation must be handled by the provider
 * and clients even when isFresh() is true. Do not retain across service death/reboot. */
data class RoadLimitSnapshot internal constructor(
    val limit:SpeedLimit.Known,
    val format:DatasetFormat,
    val region:String,
    val datasetTimestampMs:Long,
    val fixElapsedMs:Long,
    val issuedElapsedMs:Long,
    val issuedWallMs:Long
){
    fun isFresh(nowElapsedMs:Long,nowWallMs:Long):Boolean =
        fixElapsedMs>0 && issuedElapsedMs>=fixElapsedMs &&
        nowElapsedMs>=issuedElapsedMs && nowElapsedMs-fixElapsedMs<=3500L &&
        issuedWallMs>0 && nowWallMs>=issuedWallMs && datasetTimestampMs>0 &&
        nowWallMs>=datasetTimestampMs && nowWallMs-datasetTimestampMs<=90L*86400000L
}
