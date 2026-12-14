package com.archimede.drivenav.localroad

import java.util.Locale
import kotlin.math.roundToInt

/** Passenger-car cartographic limit only. Call after independent road/direction matching.
 * No implied national rule, vehicle speed, or geographic inference. */
object ExplicitSpeedParser {
    private val numeric = Regex("([0-9]{1,3})(?:\\s*(km/h|kph|mph))?")
    private val supported = setOf("maxspeed", "maxspeed:forward", "maxspeed:backward",
        "maxspeed:motorcar", "maxspeed:motorcar:forward", "maxspeed:motorcar:backward",
        "maxspeed:forward:motorcar", "maxspeed:backward:motorcar", "maxspeed:type", "maxspeed:source")
    private val otherModes = setOf("hgv", "bus", "tourist_bus", "bicycle", "agricultural", "goods")
    private val irrelevant = setOf("advisory", "practical")
    private fun irrelevantKey(key: String): Boolean {
        val suffix = key.removePrefix("maxspeed:").split(':')
        // Only understood qualifiers on specifically irrelevant modes.
        val head = suffix.first()
        return (head in otherModes || head in irrelevant) &&
            suffix.drop(1).all { it in setOf("forward", "backward", "conditional", "advisory") }
    }
    private fun unknown(r: UnknownReason) = SpeedLimit.Unknown(r)
    private fun parse(raw: String): Int? {
        val m = numeric.matchEntire(raw.trim().lowercase(Locale.ROOT)) ?: return null
        val n = m.groupValues[1].toInt()
        val kmh = if (m.groupValues[2] == "mph") (n * 1.609344).roundToInt() else n
        return kmh.takeIf { it in 5..150 }
    }
    fun resolve(tags: Map<String, String>, direction: Direction): SpeedLimit =
        resolveInternal(tags, direction, null, Precipitation.UNKNOWN)

    internal fun resolveInternal(tags: Map<String, String>, direction: Direction,
                                 country: String?, precipitation: Precipitation): SpeedLimit {
        val d = if (direction == Direction.FORWARD) "forward" else "backward"
        if (tags.keys.any { it.startsWith("oneway:") ||
                (it.substringBefore(':') in setOf("access", "vehicle", "motor_vehicle", "motorcar") &&
                    it.split(':').contains("conditional")) })
            return unknown(UnknownReason.CONDITIONAL)
        val restricted = setOf("no", "private", "destination", "customers", "permit")
        if (listOf("access", "vehicle", "motor_vehicle", "motorcar").any { tags[it] in restricted } ||
            listOf("access", "vehicle", "motor_vehicle", "motorcar").any { tags["$it:$d"] in restricted })
            return unknown(UnknownReason.DIRECTION)
        val oneway = tags["oneway"] ?: if (tags["junction"] in setOf("roundabout", "circular") ||
            tags["highway"] == "motorway") "yes" else "no"
        when (oneway) {
            "yes", "1", "true" -> if (direction == Direction.BACKWARD) return unknown(UnknownReason.DIRECTION)
            "-1" -> if (direction == Direction.FORWARD) return unknown(UnknownReason.DIRECTION)
            "no", "0", "false" -> Unit
            else -> return unknown(UnknownReason.DIRECTION)
        }
        for (key in tags.keys) {
            if (!key.startsWith("maxspeed:") || key in supported || irrelevantKey(key)) continue
            if (key.split(':').any { it in setOf("conditional", "lanes", "variable") })
                return unknown(UnknownReason.CONDITIONAL)
            return unknown(UnknownReason.UNSUPPORTED_TAG)
        }
        val vehicleDir = "maxspeed:motorcar:$d"
        val dirVehicle = "maxspeed:$d:motorcar"
        val genericDir = "maxspeed:$d"
        val motorcar = "maxspeed:motorcar"
        if (vehicleDir in tags && dirVehicle in tags && tags[vehicleDir] != tags[dirVehicle])
            return unknown(UnknownReason.CONFLICT)
        if (motorcar in tags && genericDir in tags && vehicleDir !in tags && dirVehicle !in tags)
            return unknown(UnknownReason.CONFLICT)
        val key = listOf(vehicleDir, dirVehicle, motorcar, genericDir, "maxspeed").firstOrNull { it in tags }
        val raw = key?.let { tags.getValue(it) }
        val value = raw?.let { parse(it) }
        if (value == null || key == null) {
            if (country != null) return ItalianImplicitPolicy.resolve(tags, key, raw, country, precipitation)
            return unknown(if (key != null || listOf("maxspeed:type", "source:maxspeed", "maxspeed:source").any { it in tags })
                UnknownReason.UNSUPPORTED_TAG else UnknownReason.MISSING_TAG)
        }
        val source = buildString {
            append(key).append('=').append(raw)
            for (context in listOf("source:maxspeed", "maxspeed:type", "maxspeed:source"))
                tags[context]?.let { append("; ").append(context).append('=').append(it) }
        }
        return SpeedLimit.Known(value, SpeedOrigin.EXPLICIT_OSM, source)
    }
}
