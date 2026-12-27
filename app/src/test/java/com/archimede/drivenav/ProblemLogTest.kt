package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class ProblemLogTest{
 @Test fun disabledByDefaultBoundedAndCleared(){
  ProblemLog.setEnabled(false);ProblemLog.add("x")
  assertEquals(0,ProblemLog.size())
  ProblemLog.setEnabled(true)
  ProblemLog.add("old",1_000L);ProblemLog.add("new",1_000L+ProblemLog.MAX_AGE_MS+1)
  assertEquals(1,ProblemLog.size())
  assertTrue(ProblemLog.export("h").contains(",new"))
  ProblemLog.setEnabled(false)
  assertEquals(0,ProblemLog.size())
 }
}
