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
 @Test public void missingHintsReturnEmpty(){assertTrue(DriveNavHints.read(new OsmTrack()).isEmpty());}
}
