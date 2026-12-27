package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test

class NationalUseGateTest{
 private fun reject(f:()->Unit){try{f();fail("Expected busy gate")}catch(_:IllegalStateException){}}
 @Test fun allReadersMustCloseBeforeSwitch(){
  val gate=NationalUseGate()
  val a=gate.acquire();val b=gate.acquire()
  reject{gate.exclusive{}}
  a.close();a.close();reject{gate.exclusive{}}
  b.close()
  assertEquals(7,gate.exclusive{reject{gate.acquire()};7})
  gate.acquire().close()
 }
 @Test fun failureReleasesExclusiveGate(){
  val gate=NationalUseGate()
  reject{gate.exclusive{error("validation failed")}}
  gate.acquire().close()
  gate.exclusive{}
 }
}
