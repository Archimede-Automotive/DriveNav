package com.archimede.drivenav.localroad

/** Monotonic time is supplied by the host; no location collection or persistence here. */
data class GpsFix(val latitude: Double, val longitude: Double, val accuracyM: Double,
                  val elapsedMs: Long, val bearingDeg: Double? = null, val speedMps: Double? = null) {
    fun isValid(): Boolean = latitude.isFinite() && latitude in -90.0..90.0 &&
        longitude.isFinite() && longitude in -180.0..180.0 &&
        accuracyM.isFinite() && accuracyM > 0 && elapsedMs > 0 &&
        (bearingDeg == null || bearingDeg.isFinite() && bearingDeg >= 0 && bearingDeg < 360) &&
        (speedMps == null || speedMps.isFinite() && speedMps >= 0)
}
enum class Direction { FORWARD, BACKWARD }
enum class SpeedOrigin { EXPLICIT_OSM, ENCODED_IMPLICIT, LEGACY_NUMERIC }
enum class UnknownReason { NO_DATA, NO_CANDIDATES, DISTANCE, DIRECTION, AMBIGUOUS, STALE, OVERFLOW,
    INVALID_FIX, MISSING_TAG, UNSUPPORTED_TAG, CONDITIONAL, CONFLICT, NOT_IMPLEMENTED }
sealed class SpeedLimit {
    data class Known(val kmh: Int, val origin: SpeedOrigin, val source: String) : SpeedLimit() {
        init { require(kmh > 0 && source.isNotBlank()) }
    }
    data class Unknown(val reason: UnknownReason) : SpeedLimit()
}
data class EdgeId(val osmWayId: Long, val segmentIndex: Int, val direction: Direction) {
    init { require(osmWayId > 0 && segmentIndex >= 0) }
}
data class RoadIdentity(val edge: EdgeId, val name: String? = null, val ref: String? = null)
sealed class RoadMatch {
    data class Matched(val road: RoadIdentity, val limit: SpeedLimit) : RoadMatch()
    data class Unknown(val reason: UnknownReason) : RoadMatch()
}
/** Contract only. Implementations must not claim calibrated confidence before evaluation. */
interface RoadMatcher {
    fun observe(fix: GpsFix, nowElapsedMs: Long): RoadMatch
    fun reset()
}
