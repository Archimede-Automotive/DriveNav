package com.archimede.drivenav.localroad

import java.util.Base64

/** Build-time only, excluded from consumer JAR. One input line per tag profile; output
 * four results (dry forward/backward, unknown-weather forward/backward).
 * No alternate implementation of the speed rules in the ETL. */
internal object PilotPolicyCli {
    @JvmStatic fun main(args: Array<String>) {
        require(args.size == 1 && args[0] == "IT")
        val decoder = Base64.getDecoder()
        fun decode(s: String) = String(decoder.decode(s), Charsets.UTF_8)
        fun encode(r: SpeedLimit): String = when (r) {
            is SpeedLimit.Known -> r.origin.name + ":" + r.kmh
            is SpeedLimit.Unknown -> "UNKNOWN:" + r.reason.name
        }
        System.`in`.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { line ->
                require(line.length <= 65536)
                val tags = linkedMapOf<String, String>()
                for (field in line.split('\t')) {
                    val kv = field.split(':', limit=2)
                    require(kv.size == 2 && tags.put(decode(kv[0]),decode(kv[1])) == null)
                }
                val results = listOf(Precipitation.NONE, Precipitation.UNKNOWN).flatMap { rain ->
                    Direction.entries.map { direction ->
                        encode(RoadSpeedPolicy.resolve(tags, direction, args[0], rain))
                    }
                }
                println(results.joinToString("\t"))
            }
        }
    }
}
