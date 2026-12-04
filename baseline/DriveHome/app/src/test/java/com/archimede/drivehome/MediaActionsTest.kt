package com.archimede.drivehome
import org.junit.Test
import org.junit.Assert.*
class MediaActionsTest {
 @Test fun initialStateDoesNotAllowCommands() {
  val s=RadioState()
  assertFalse(s.verified || s.connected || s.canPlay || s.canStop || s.canNext || s.canPrevious || s.canPause)
 }
}
