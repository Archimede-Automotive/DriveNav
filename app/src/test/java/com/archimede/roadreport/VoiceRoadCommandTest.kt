package com.archimede.roadreport
import org.junit.Assert.*
import org.junit.Test
class VoiceRoadCommandTest {
    @Test fun exactFinalCommands(){
        assertEquals(VoiceRoadCommand(PersonalReportKind.SPEED_LIMIT,70),VoiceRoadCommand.parseItalian("Segnala limite settanta"))
        assertEquals(VoiceRoadCommand(PersonalReportKind.SPEED_LIMIT,70),VoiceRoadCommand.parseItalian("segnala limite 70"))
        assertEquals(PersonalReportKind.FIXED_CAMERA,VoiceRoadCommand.parseItalian("segnala autovelox")?.kind)
        assertNull(VoiceRoadCommand.parseItalian("non segnalare limite 70"))
        assertNull(VoiceRoadCommand.parseItalian("segnala limite 70 forse"))
        assertNull(VoiceRoadCommand.parseItalian("segnala limite 999"))
    }
}
