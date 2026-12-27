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
 @Test public void twoDegreeContinuationSuppressesFalseAggregatedLeftBeforeProcessor(){
  // Model the reported junction: a ~2 degree selected link, a distinct
  // cross street of higher priority, and a nearby geometric shape bend.
  // The unfiltered pinned processor turns that trivial junction into TSLL.
  VoiceHint old=signal();old.cmd=0;old.goodWay.turnangle=-2;
  old.goodWay.linkdist=4;old.badWays.get(0).turnangle=80;
  old.badWays.get(0).priorityclassifier=12;
  VoiceHint curve=new VoiceHint();curve.indexInTrack=3;curve.oldWay=road(0,16,10);
  curve.goodWay=road(-35,16,10);curve.goodWay.linkdist=6;
  VoiceHintProcessor processor=new VoiceHintProcessor(40,true,VoiceHintList.TRANS_MODE_CAR);
  java.util.List<VoiceHint> legacy=processor.process(java.util.Arrays.asList(curve,old));
  assertTrue(legacy.contains(old));assertEquals(VoiceHint.TSLL,old.cmd);
  VoiceHint revised=signal();revised.cmd=0;revised.goodWay.turnangle=-2;
  revised.goodWay.linkdist=4;revised.badWays.get(0).turnangle=80;
  revised.badWays.get(0).priorityclassifier=12;
  VoiceHint shape=new VoiceHint();shape.indexInTrack=3;shape.oldWay=road(0,16,10);
  shape.goodWay=road(-35,16,10);shape.goodWay.linkdist=6;
  assertTrue(DriveNavHints.rawOrdinaryContinuation(revised));
  revised.driveNavProvenContinuation=true;revised.turnAngleConsumed=true;
  assertTrue(processor.process(java.util.Arrays.asList(shape,revised)).isEmpty());
 }
 @Test public void straightThroughOnBothSidesAndClassChange(){
  for(float angle:new float[]{-2,0,2,18,-18}){
   VoiceHint h=signal();h.cmd=0;h.goodWay.turnangle=angle;
   h.badWays.get(0).turnangle=angle<0?80:-80;
   h.goodWay.priorityclassifier=12;h.goodWay.wayKeyValues="highway=tertiary";
   assertTrue(DriveNavHints.rawOrdinaryContinuation(h));
   assertTrue(DriveNavHints.continuityIndex(signalRawSameClass(angle))>=0);
  }
 }
 private VoiceHint signalRawSameClass(float angle){
  VoiceHint h=signal();h.cmd=0;h.goodWay.turnangle=angle;
  h.badWays.get(0).turnangle=angle<0?80:-80;return h;
 }
 @Test public void realChoiceAndUncertainTopologyPreserved(){
  VoiceHint h=signalRawSameClass(2);h.badWays.get(0).turnangle=-10;
  assertFalse(DriveNavHints.rawOrdinaryContinuation(h));
  h=signalRawSameClass(-75);h.badWays.get(0).turnangle=0;
  assertFalse(DriveNavHints.rawOrdinaryContinuation(h));
  VoiceHintProcessor p=new VoiceHintProcessor(40,true,VoiceHintList.TRANS_MODE_CAR);
  assertFalse(p.process(java.util.Collections.singletonList(h)).isEmpty());
  h=signalRawSameClass(2);h.goodWay.classifiermask|=8;
  assertFalse(DriveNavHints.rawOrdinaryContinuation(h));
  h=signalRawSameClass(2);h.oldWay.classifiermask|=4;
  assertFalse(DriveNavHints.rawOrdinaryContinuation(h));
  h=signalRawSameClass(2);h.badWays=null;
  assertFalse(DriveNavHints.rawOrdinaryContinuation(h));
  h=signalRawSameClass(2);h.badWays.get(0).wayKeyValues=null;
  assertFalse(DriveNavHints.rawOrdinaryContinuation(h));
  h=signalRawSameClass(2);h.goodWay.wayKeyValues="highway=motorway";
  assertFalse(DriveNavHints.rawOrdinaryContinuation(h));
 }
 @Test public void finalAdapterNeutralizesMislabelledLeftRightWithoutErasingTrueDecisions(){
  for(int cmd:new int[]{VoiceHint.TL,VoiceHint.TSLL,VoiceHint.TR,VoiceHint.TSLR,VoiceHint.KL,VoiceHint.KR}){
   VoiceHint h=signalRawSameClass(2);h.cmd=cmd;h.angle=2;
   OsmTrack t=new OsmTrack();t.voiceHints=new VoiceHintList();t.voiceHints.list.add(h);
   for(int i=0;i<5;i++)t.nodes.add(OsmPathElement.create(191000000+i,134000000,(short)0,null));
   assertEquals("STRAIGHT",DriveNavHints.read(t).get(0).kind);
  }
  VoiceHint h=signalRawSameClass(2);h.cmd=VoiceHint.TL;h.angle=-75;
  assertFalse(DriveNavHints.straightFinalTurn(h));
  h=signalRawSameClass(2);h.cmd=VoiceHint.EL;h.angle=2;
  assertFalse(DriveNavHints.straightFinalTurn(h));
  h=signalRawSameClass(2);h.cmd=VoiceHint.TU;h.angle=2;
  assertFalse(DriveNavHints.straightFinalTurn(h));
 }
 private MessageData classed(String highway,float angle){
  MessageData m=road(angle,16,10);m.wayKeyValues="highway="+highway;return m;
 }
 private VoiceHint mainBend(float angle,String other){
  VoiceHint h=new VoiceHint();h.indexInTrack=2;h.cmd=VoiceHint.TSLL;h.angle=angle;
  h.oldWay=classed("secondary",0);h.goodWay=classed("secondary",angle);h.addBadWay(classed(other,8));return h;
 }
 private String kind(VoiceHint h){
  OsmTrack t=new OsmTrack();t.voiceHints=new VoiceHintList();t.voiceHints.list.add(h);
  for(int i=0;i<5;i++)t.nodes.add(OsmPathElement.create(191000000+i,134000000,(short)0,null));
  return DriveNavHints.read(t).get(0).kind;
 }
 @Test public void mainRoadBendPastMinorRoadIsNotATurn(){
  assertEquals("STRAIGHT",kind(mainBend(-40,"tertiary")));
  assertEquals("STRAIGHT",kind(mainBend(45,"residential")));
  VoiceHint raw=mainBend(-40,"unclassified");raw.cmd=0;raw.angle=Float.MAX_VALUE;
  assertTrue(DriveNavHints.rawOrdinaryContinuation(raw));
 }
 @Test public void equalOrHigherBranchSharpCornerAndRoadChangeKeepTheTurn(){
  assertEquals("SLIGHT_LEFT",kind(mainBend(-40,"secondary")));
  assertEquals("SLIGHT_LEFT",kind(mainBend(-40,"primary")));
  assertEquals("SLIGHT_LEFT",kind(mainBend(-40,"primary_link")));
  assertEquals("SLIGHT_LEFT",kind(mainBend(-80,"residential")));
  VoiceHint h=mainBend(-40,"residential");h.oldWay=classed("tertiary",0);
  assertEquals("SLIGHT_LEFT",kind(h));
  h=mainBend(-40,"residential");h.oldWay=classed("residential",0);h.goodWay=classed("residential",-40);
  assertEquals("SLIGHT_LEFT",kind(h));
 }
}
