package btools.router;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Read-only adapter for the pinned BRouter 1.7.10 engine, no turn inference. */
public final class DriveNavHints {
  private DriveNavHints() {}
  public static final class Hint {
    public final int index, endIndex, exit;
    public final String kind;
    Hint(int index, int endIndex, int exit, String kind) {
      this.index=index; this.endIndex=endIndex; this.exit=exit; this.kind=kind;
    }
  }
  public static List<Hint> read(OsmTrack track) {
    List<Hint> result=new ArrayList<>();
    if(track==null || track.voiceHints==null || track.nodes==null) return result;
    for(VoiceHint h:track.voiceHints.list) {
      int i=h.indexInTrack;
      if(i<0 || i>=track.nodes.size()-1) continue;
      String kind;
      int exit=0, end=i;
      switch(h.cmd) {
        case VoiceHint.C: kind="STRAIGHT"; break;
        case VoiceHint.TL: kind="LEFT"; break;
        case VoiceHint.TSLL: kind="SLIGHT_LEFT"; break;
        case VoiceHint.TSHL: kind="SHARP_LEFT"; break;
        case VoiceHint.TR: kind="RIGHT"; break;
        case VoiceHint.TSLR: kind="SLIGHT_RIGHT"; break;
        case VoiceHint.TSHR: kind="SHARP_RIGHT"; break;
        case VoiceHint.KL: kind="KEEP_LEFT"; break;
        case VoiceHint.KR: kind="KEEP_RIGHT"; break;
        case VoiceHint.TLU: case VoiceHint.TRU: case VoiceHint.TU: kind="UTURN"; break;
        case VoiceHint.EL: kind="EXIT_LEFT"; break;
        case VoiceHint.ER: kind="EXIT_RIGHT"; break;
        case VoiceHint.RNDB: case VoiceHint.RNLB:
          exit=Math.abs(h.getExitNumber());
          if(exit<1 || exit>30) continue;
          kind="ROUNDABOUT";
          // Each node's message describes the incoming link. Extend only through
          // contiguous links explicitly tagged roundabout by the engine.
          while(end+1<track.nodes.size()) {
            MessageData msg=track.nodes.get(end+1).message;
            if(msg==null || !msg.isRoundabout()) break;
            end++;
          }
          break;
        default: continue; // direct, off-route, end, or unsupported command
      }
      result.add(new Hint(i,end,exit,kind));
    }
    result.sort(Comparator.comparingInt(h->h.index));
    return result;
  }
}
