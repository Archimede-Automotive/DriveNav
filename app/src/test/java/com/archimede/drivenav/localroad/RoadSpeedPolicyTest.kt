package com.archimede.drivenav.localroad

import org.junit.Assert.*
import org.junit.Test

class RoadSpeedPolicyTest {
    private fun resolve(vararg t: Pair<String, String>, country: String? = "IT",
                        direction: Direction = Direction.FORWARD,
                        rain: Precipitation = Precipitation.UNKNOWN) =
        RoadSpeedPolicy.resolve(mapOf("highway" to "primary", *t), direction, country, rain)
    private fun known(r: SpeedLimit, expected: Int, origin: SpeedOrigin = SpeedOrigin.ENCODED_IMPLICIT) {
        assertTrue(r is SpeedLimit.Known)
        r as SpeedLimit.Known
        assertEquals(expected, r.kmh)
        assertEquals(origin, r.origin)
    }
    private fun unknown(r: SpeedLimit, reason: UnknownReason) {
        assertEquals(SpeedLimit.Unknown(reason), r)
    }
    @Test fun exactTokensAndProvenance() {
        known(resolve("maxspeed" to "IT:urban"), 50)
        known(resolve("source:maxspeed" to "IT:rural"), 90)
        known(resolve("maxspeed:type" to "IT:urban"), 50)
        known(resolve("maxspeed" to "50", "source:maxspeed" to "IT:urban"), 50, SpeedOrigin.EXPLICIT_OSM)
        val r = resolve("maxspeed" to "IT:urban") as SpeedLimit.Known
        assertTrue(r.source.contains(RoadSpeedPolicy.VERSION))
    }
    @Test fun noGuessingOrUnsafeFallback() {
        unknown(resolve("highway" to "residential"), UnknownReason.MISSING_TAG)
        unknown(resolve("maxspeed" to "IT:urban", country="MA"), UnknownReason.UNSUPPORTED_TAG)
        unknown(resolve("maxspeed" to "IT:urban", country=null), UnknownReason.UNSUPPORTED_TAG)
        unknown(resolve("maxspeed" to "none", "source:maxspeed" to "IT:urban"), UnknownReason.UNSUPPORTED_TAG)
        unknown(resolve("maxspeed" to "999", "source:maxspeed" to "IT:urban"), UnknownReason.UNSUPPORTED_TAG)
        unknown(resolve("maxspeed:type" to "IT:urban", "maxspeed:forward" to "signals"), UnknownReason.UNSUPPORTED_TAG)
        unknown(resolve("maxspeed:type" to "IT:urban", "maxspeed:backward" to "30"), UnknownReason.CONFLICT)
        unknown(resolve("maxspeed:source" to "IT:urban"), UnknownReason.UNSUPPORTED_TAG)
        unknown(resolve("maxspeed" to "IT:zone30"), UnknownReason.UNSUPPORTED_TAG)
        unknown(resolve("highway" to "living_street", "source:maxspeed" to "IT:urban"), UnknownReason.CONFLICT)
    }
    @Test fun conflictAndRestrictions() {
        unknown(resolve("maxspeed" to "IT:urban", "source:maxspeed" to "IT:rural"), UnknownReason.CONFLICT)
        unknown(resolve("maxspeed" to "IT:urban", "maxspeed:type" to "sign"), UnknownReason.CONFLICT)
        unknown(resolve("maxspeed" to "IT:urban", "zone:maxspeed" to "IT:30"), UnknownReason.UNSUPPORTED_TAG)
        unknown(resolve("maxspeed" to "IT:urban", "maxspeed:conditional" to "30 @ (wet)"), UnknownReason.CONDITIONAL)
        unknown(resolve("maxspeed" to "IT:urban", "motorcar:forward:conditional" to "no @ (wet)"), UnknownReason.CONDITIONAL)
        unknown(resolve("maxspeed" to "IT:urban", "access" to "private"), UnknownReason.DIRECTION)
        unknown(resolve("maxspeed" to "IT:urban", "oneway" to "-1"), UnknownReason.DIRECTION)
        known(resolve("maxspeed" to "IT:urban", "oneway" to "-1", direction=Direction.BACKWARD), 50)
    }
    @Test fun weatherDependsOnVerifiedContext() {
        unknown(resolve("highway" to "motorway", "maxspeed" to "IT:motorway"), UnknownReason.CONDITIONAL)
        known(resolve("highway" to "motorway", "maxspeed" to "IT:motorway", rain=Precipitation.NONE),130)
        known(resolve("highway" to "motorway", "maxspeed" to "IT:motorway", rain=Precipitation.PRESENT),110)
        known(resolve("highway" to "trunk", "maxspeed:type" to "IT:trunk", rain=Precipitation.NONE),110)
        known(resolve("highway" to "trunk", "maxspeed:type" to "IT:trunk", rain=Precipitation.PRESENT),90)
        unknown(resolve("highway" to "primary", "maxspeed" to "IT:trunk", rain=Precipitation.NONE), UnknownReason.CONFLICT)
        unknown(resolve("highway" to "motorway_link", "maxspeed" to "IT:motorway", rain=Precipitation.NONE), UnknownReason.CONFLICT)
    }
}
