package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class JourneyFeedbackPolicyTest {
 @Test fun boundedRetries(){
  assertEquals(1500L,JourneyFeedbackPolicy.retryDelay(true,1))
  assertEquals(2500L,JourneyFeedbackPolicy.retryDelay(true,2))
  assertEquals(5000L,JourneyFeedbackPolicy.retryDelay(true,20))
  assertEquals(10000L,JourneyFeedbackPolicy.retryDelay(false,20))
 }
 @Test fun remainingTime(){
  assertEquals(1f,JourneyFeedbackPolicy.remainingFraction(120,120),0f)
  assertEquals(.5f,JourneyFeedbackPolicy.remainingFraction(60,120),0f)
  assertEquals(0f,JourneyFeedbackPolicy.remainingFraction(0,120),0f)
  assertEquals(1f,JourneyFeedbackPolicy.remainingFraction(180,120),0f)
  assertEquals(0f,JourneyFeedbackPolicy.remainingFraction(null,120),0f)
 }
 @Test fun naturalItalian(){
  assertEquals("Mantieni la sinistra",ManeuverKind.KEEP_LEFT.instruction)
  assertEquals("Mantieni la destra",ManeuverKind.KEEP_RIGHT.instruction)
  assertEquals("250 metri",VoiceGuidance.distancePhrase(250))
  assertEquals("1 chilometro",VoiceGuidance.distancePhrase(1000))
  assertEquals("2,1 chilometri",VoiceGuidance.distancePhrase(2100))
 }
 @org.junit.Test fun rawReferenceOnlyBeforeFailedAttempt(){
  org.junit.Assert.assertTrue(JourneyFeedbackPolicy.reuseReference(0))
  org.junit.Assert.assertFalse(JourneyFeedbackPolicy.reuseReference(1))
  org.junit.Assert.assertFalse(JourneyFeedbackPolicy.reuseReference(10))
 }
}
