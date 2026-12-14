package com.archimede.drivenav.localroad

import org.junit.Assert.*
import org.junit.Test

class ExplicitSpeedParserTest {
    private fun resolve(vararg tags: Pair<String, String>, direction: Direction = Direction.FORWARD) =
        ExplicitSpeedParser.resolve(mapOf("highway" to "primary", *tags), direction)
    private fun value(result: SpeedLimit) = (result as SpeedLimit.Known).kmh
    private fun reason(result: SpeedLimit) = (result as SpeedLimit.Unknown).reason
    @Test fun explicitAndUnits() {
        assertEquals(50, value(resolve("maxspeed" to "50")))
        assertEquals(48, value(resolve("maxspeed" to "30 mph")))
        assertEquals(70, value(resolve("maxspeed" to "70 km/h")))
        assertEquals(UnknownReason.UNSUPPORTED_TAG, reason(resolve("maxspeed" to "999")))
    }
    @Test fun unrelatedModesDoNotSuppressCar() {
        assertEquals(80, value(resolve("maxspeed" to "80", "maxspeed:hgv" to "60")))
        assertEquals(80, value(resolve("maxspeed" to "80", "maxspeed:hgv:conditional" to "60 @ (wet)",
            "maxspeed:practical" to "50", "maxspeed:advisory" to "40")))
        assertEquals(UnknownReason.MISSING_TAG, reason(resolve("maxspeed:hgv" to "60")))
    }
    @Test fun directionAndVehicle() {
        assertEquals(70, value(resolve("maxspeed" to "50", "maxspeed:backward" to "70", direction=Direction.BACKWARD)))
        assertEquals(60, value(resolve("maxspeed" to "80", "maxspeed:forward:motorcar" to "60")))
        assertEquals(UnknownReason.DIRECTION, reason(resolve("maxspeed" to "50", "oneway" to "-1")))
        assertEquals(50, value(resolve("maxspeed" to "50", "oneway" to "-1", direction=Direction.BACKWARD)))
        assertEquals(UnknownReason.DIRECTION, reason(resolve("maxspeed" to "50", "access" to "private")))
    }
    @Test fun conflictsAndMalformedOverrides() {
        assertEquals(UnknownReason.CONFLICT, reason(resolve("maxspeed:motorcar:forward" to "50", "maxspeed:forward:motorcar" to "70")))
        assertEquals(UnknownReason.CONFLICT, reason(resolve("maxspeed:motorcar" to "50", "maxspeed:forward" to "70")))
        assertEquals(UnknownReason.UNSUPPORTED_TAG, reason(resolve("maxspeed" to "50", "maxspeed:forward" to "signals")))
    }
    @Test fun unresolvedConditionsFailClosed() {
        assertEquals(UnknownReason.CONDITIONAL, reason(resolve("maxspeed" to "50", "maxspeed:conditional" to "30 @ (wet)")))
        assertEquals(UnknownReason.CONDITIONAL, reason(resolve("maxspeed" to "50", "maxspeed:lanes" to "30|50")))
        assertEquals(UnknownReason.CONDITIONAL, reason(resolve("maxspeed" to "50", "maxspeed:variable" to "yes")))
        assertEquals(UnknownReason.UNSUPPORTED_TAG, reason(resolve("maxspeed" to "50", "maxspeed:future" to "30")))
    }
    @Test fun implicitIsNotInvented() {
        assertEquals(UnknownReason.UNSUPPORTED_TAG, reason(resolve("source:maxspeed" to "IT:urban")))
        assertEquals(UnknownReason.UNSUPPORTED_TAG, reason(resolve("maxspeed" to "IT:urban")))
        assertEquals(UnknownReason.MISSING_TAG, reason(resolve("highway" to "motorway")))
        val known = resolve("maxspeed" to "50", "source:maxspeed" to "IT:urban") as SpeedLimit.Known
        assertEquals(SpeedOrigin.EXPLICIT_OSM, known.origin)
        assertTrue(known.source.contains("source:maxspeed=IT:urban"))
    }
}
