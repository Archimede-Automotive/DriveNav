package com.archimede.drivenav.localroad

/** Host must provide reliable conditions; UNKNOWN is the default, never inferred from GPS speed. */
enum class Precipitation { UNKNOWN, NONE, PRESENT }

/** Numeric OSM values remain cartographic, not a personalized statutory driving limit.
 * Country must come from verified dataset/road context, not a GPS locality name. */
object RoadSpeedPolicy {
    const val VERSION = "it-art142-2026-12-06-v1"
    fun resolve(tags: Map<String, String>, direction: Direction, country: String?,
                precipitation: Precipitation = Precipitation.UNKNOWN): SpeedLimit =
        ExplicitSpeedParser.resolveInternal(tags, direction, country, precipitation)
}

internal object ItalianImplicitPolicy {
    private val values = mapOf("IT:urban" to 50, "IT:rural" to 90,
        "IT:trunk" to 110, "IT:motorway" to 130)
    private val normalRoads = setOf("primary", "secondary", "tertiary", "unclassified", "residential")
    private val metadataKeys = listOf("source:maxspeed", "maxspeed:type", "maxspeed:source")
    private val overrideKeys = setOf("maxspeed:forward", "maxspeed:backward", "maxspeed:motorcar",
        "maxspeed:motorcar:forward", "maxspeed:motorcar:backward", "maxspeed:forward:motorcar",
        "maxspeed:backward:motorcar")
    private fun unknown(reason: UnknownReason) = SpeedLimit.Unknown(reason)

    /** Called only after the explicit parser's access, direction and conditional gates.
     * A failed numeric parse may only be recovered if the selected token is an exact supported code.
     * No inference from class alone, no fallback after malformed overrides, no mixed country. */
    fun resolve(tags: Map<String, String>, key: String?, raw: String?, country: String,
                precipitation: Precipitation): SpeedLimit {
        val meta = metadataKeys.mapNotNull { tags[it] }
        val evidence = key != null || meta.isNotEmpty()
        if (!evidence) return unknown(UnknownReason.MISSING_TAG)
        if (country != "IT") return unknown(UnknownReason.UNSUPPORTED_TAG)
        if (tags.keys.any { it.startsWith("source:maxspeed:") || it == "zone:maxspeed" ||
                it.startsWith("zone:maxspeed:") || it == "zone:traffic" })
            return unknown(UnknownReason.UNSUPPORTED_TAG)
        val code = if (key != null) {
            // Accept only exact encoded values, never 'none', 'signals', malformed numeric etc.
            raw?.takeIf { it in values } ?: return unknown(UnknownReason.UNSUPPORTED_TAG)
        } else {
            // Metadata-only context is valid only when no potentially competing directional/car value exists.
            if (tags.keys.any { it in overrideKeys }) return unknown(UnknownReason.CONFLICT)
            val a = tags["source:maxspeed"]
            val b = tags["maxspeed:type"]
            if (a == null && b == null) return unknown(UnknownReason.UNSUPPORTED_TAG)
            (a ?: b)?.takeIf { it in values } ?: return unknown(UnknownReason.UNSUPPORTED_TAG)
        }
        if (meta.any { it != code }) return unknown(UnknownReason.CONFLICT)
        val highway = tags["highway"]
        val compatible = when (code) {
            "IT:motorway" -> highway == "motorway"
            "IT:trunk" -> highway == "trunk"
            else -> highway in normalRoads
        }
        if (!compatible) return unknown(UnknownReason.CONFLICT)
        val weatherDependent = code == "IT:motorway" || code == "IT:trunk"
        if (weatherDependent && precipitation == Precipitation.UNKNOWN)
            return unknown(UnknownReason.CONDITIONAL)
        val kmh = when {
            precipitation == Precipitation.PRESENT && code == "IT:motorway" -> 110
            precipitation == Precipitation.PRESENT && code == "IT:trunk" -> 90
            else -> values.getValue(code)
        }
        val provenance = buildString {
            if (key != null) append(key).append('=').append(code)
            for (k in metadataKeys) tags[k]?.let {
                if (isNotEmpty()) append("; ")
                append(k).append('=').append(it)
            }
            append("; rule=").append(RoadSpeedPolicy.VERSION)
            if (weatherDependent) append("; precipitation=").append(precipitation.name)
        }
        return SpeedLimit.Known(kmh, SpeedOrigin.ENCODED_IMPLICIT, provenance)
    }
}
