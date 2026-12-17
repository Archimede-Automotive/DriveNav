package btools.router;
import org.junit.Test;
import static org.junit.Assert.*;
public class DriveNavHintsTest {
 @Test public void extractsSignedExitAndContiguousRoundabout() {
  OsmTrack t=new OsmTrack();t.voiceHints=new VoiceHintList();
  for(int i=0;i<6;i++){OsmPathElement p=OsmPathElement.create(191000000+i,134000000,(short)0,null);p.message=new MessageData();if(i==2||i==3)p.message.classifiermask=4;t.nodes.add(p);}
  VoiceHint h=new VoiceHint();h.indexInTrack=1;h.cmd=VoiceHint.RNLB;h.roundaboutExit=-3;t.voiceHints.list.add(h);
  VoiceHint unsupported=new VoiceHint();unsupported.indexInTrack=4;unsupported.cmd=VoiceHint.BL;t.voiceHints.list.add(unsupported);
  assertEquals(1,DriveNavHints.read(t).size());DriveNavHints.Hint result=DriveNavHints.read(t).get(0);
  assertEquals("ROUNDABOUT",result.kind);assertEquals(3,result.exit);assertEquals(1,result.index);assertEquals(3,result.endIndex);
 }
 @Test public void taggedCircleWithoutNumberReplacesSlightTurn(){
  OsmTrack t=new OsmTrack();t.voiceHints=new VoiceHintList();
  for(int i=0;i<5;i++){OsmPathElement p=OsmPathElement.create(191000000+i,134000000,(short)0,null);p.message=new MessageData();if(i==2||i==3)p.message.classifiermask=4;t.nodes.add(p);}
  VoiceHint h=new VoiceHint();h.indexInTrack=1;h.cmd=VoiceHint.TSLR;t.voiceHints.list.add(h);
  assertEquals(1,DriveNavHints.read(t).size());DriveNavHints.Hint result=DriveNavHints.read(t).get(0);
  assertEquals("ROUNDABOUT",result.kind);assertEquals(0,result.exit);assertEquals(1,result.index);assertEquals(3,result.endIndex);
 }
 private MessageData road(float angle,int mask,int prio){
  MessageData m=new MessageData();m.wayKeyValues="highway=residential";m.turnangle=angle;m.classifiermask=mask;m.priorityclassifier=prio;return m;
 }
 private VoiceHint bend(){
  VoiceHint h=new VoiceHint();h.indexInTrack=2;h.oldWay=road(0,16,10);h.goodWay=road(70,16,10);h.addBadWay(road(0,16,10));return h;
 }
 @Test public void onlyKnownWrongWayAlternativesProveNoChoice(){
  VoiceHint h=bend();assertEquals(2,DriveNavHints.continuityIndex(h));assertFalse(DriveNavHints.noDrivableChoice(h));
  h.badWays.get(0).classifiermask|=1;assertTrue(DriveNavHints.noDrivableChoice(h));
 }
 @Test public void realForkOrRampOrUturnNeverSuppressed(){
  VoiceHint h=bend();h.badWays.get(0).turnangle=60;assertEquals(-1,DriveNavHints.continuityIndex(h));
  h=bend();h.goodWay.classifiermask|=8;assertEquals(-1,DriveNavHints.continuityIndex(h));
  h=bend();h.goodWay.turnangle=175;assertEquals(-1,DriveNavHints.continuityIndex(h));
  h=bend();h.oldWay.classifiermask|=4;assertEquals(-1,DriveNavHints.continuityIndex(h));
  h=bend();h.goodWay.wayKeyValues=null;assertEquals(-1,DriveNavHints.continuityIndex(h));
 }
 @Test public void provenBendIsSkippedBeforeAngleAggregation(){
  VoiceHint original=bend();
  VoiceHintProcessor processor=new VoiceHintProcessor(40,true,VoiceHintList.TRANS_MODE_CAR);
  assertFalse(processor.process(java.util.Collections.singletonList(original)).isEmpty());
  VoiceHint proven=bend();proven.driveNavProvenContinuation=true;proven.turnAngleConsumed=true;
  assertTrue(processor.process(java.util.Collections.singletonList(proven)).isEmpty());
  VoiceHint actual=bend();actual.indexInTrack=1;
  proven=bend();proven.driveNavProvenContinuation=true;proven.turnAngleConsumed=true;
  assertTrue(processor.process(java.util.Arrays.asList(proven,actual)).contains(actual));
 }
 private VoiceHint signal(){
  VoiceHint h=bend();h.cmd=VoiceHint.KL;h.oldWay.nodeKeyValues="highway=traffic_signals";h.goodWay.turnangle=2;
  h.badWays.get(0).turnangle=-65;return h;
 }
 @Test public void straightSignalDoesNotInventLaneChoice(){
  VoiceHint h=signal();assertTrue(DriveNavHints.straightAtSignal(h));
  h.cmd=VoiceHint.KR;assertTrue(DriveNavHints.straightAtSignal(h));
  OsmTrack t=new OsmTrack();t.voiceHints=new VoiceHintList();t.voiceHints.list.add(h);
  for(int i=0;i<5;i++)t.nodes.add(OsmPathElement.create(191000000+i,134000000,(short)0,null));
  assertEquals("STRAIGHT",DriveNavHints.read(t).get(0).kind);
 }
 @Test public void ambiguousForkAndMissingSignalRetainInstruction(){
  VoiceHint h=signal();h.badWays.get(0).turnangle=15;assertFalse(DriveNavHints.straightAtSignal(h));
  h=signal();h.oldWay.nodeKeyValues=null;assertFalse(DriveNavHints.straightAtSignal(h));
  h=signal();h.goodWay.classifiermask|=8;assertFalse(DriveNavHints.straightAtSignal(h));
  h=signal();h.goodWay.turnangle=40;assertFalse(DriveNavHints.straightAtSignal(h));
 }
 @Test public void missingHintsReturnEmpty(){assertTrue(DriveNavHints.read(new OsmTrack()).isEmpty());}
 @Test public void ordinaryStraightWithDistinctTurnDoesNotRequireSignalTag(){
  VoiceHint h=signal();h.oldWay.nodeKeyValues=null;
  assertFalse(DriveNavHints.straightAtSignal(h));assertTrue(DriveNavHints.straightAtOrdinaryJunction(h));
  OsmTrack t=new OsmTrack();t.voiceHints=new VoiceHintList();t.voiceHints.list.add(h);
  for(int i=0;i<5;i++)t.nodes.add(OsmPathElement.create(191000000+i,134000000,(short)0,null));
  assertEquals("STRAIGHT",DriveNavHints.read(t).get(0).kind);
 }
 @Test public void ambiguousOrdinaryJunctionStillKeepsInstruction(){
  VoiceHint h=signal();h.oldWay.nodeKeyValues=null;h.badWays.get(0).turnangle=15;
  assertFalse(DriveNavHints.straightAtOrdinaryJunction(h));
  h=signal();h.goodWay.priorityclassifier=12;assertFalse(DriveNavHints.straightAtOrdinaryJunction(h));
  h=signal();h.oldWay.wayKeyValues="highway=trunk";h.goodWay.wayKeyValues="highway=trunk";
  assertFalse(DriveNavHints.straightAtOrdinaryJunction(h));
 }
}
