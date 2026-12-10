package com.archimede.roadreport

internal enum class PersonalReportKind(val wire:Int) { SPEED_LIMIT(1), FIXED_CAMERA(2), TUTOR(3), ROADWORK(4), CLOSURE(5), HAZARD(6) }

/** Final, deliberately armed local utterance only. No fuzzy matching or audio retention. */
internal data class VoiceRoadCommand(val kind: PersonalReportKind, val limitKmh: Int? = null) {
    companion object {
        private val numbers = mapOf("venti" to 20, "trenta" to 30, "quaranta" to 40,
            "cinquanta" to 50, "sessanta" to 60, "settanta" to 70, "ottanta" to 80,
            "novanta" to 90, "cento" to 100, "centodieci" to 110,
            "centoventi" to 120, "centotrenta" to 130)
        fun parseItalian(finalText: String): VoiceRoadCommand? {
            if (finalText.length > 80) return null
            val normalized = finalText.trim().lowercase(java.util.Locale.ITALIAN)
                .replace(Regex("\\s+"), " ")
            val prefix = "segnala limite "
            if (normalized.startsWith(prefix)) {
                val value = normalized.removePrefix(prefix)
                val limit = numbers[value] ?: value.toIntOrNull()?.takeIf { it.toString() == value }
                return limit?.takeIf { it in 5..200 }?.let {
                    VoiceRoadCommand(PersonalReportKind.SPEED_LIMIT, it)
                }
            }
            return when (normalized) {
                "segnala autovelox" -> VoiceRoadCommand(PersonalReportKind.FIXED_CAMERA)
                "segnala tutor" -> VoiceRoadCommand(PersonalReportKind.TUTOR)
                "segnala lavori" -> VoiceRoadCommand(PersonalReportKind.ROADWORK)
                "segnala strada chiusa" -> VoiceRoadCommand(PersonalReportKind.CLOSURE)
                "segnala pericolo" -> VoiceRoadCommand(PersonalReportKind.HAZARD)
                else -> null
            }
        }
    }
}

