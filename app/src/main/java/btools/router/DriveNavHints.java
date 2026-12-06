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
    public final boolean clockwise;
    Hint(int index, int endIndex, int exit, String kind, boolean clockwise) {
      this.index=index; this.endIndex=endIndex; this.exit=exit; this.kind=kind; this.clockwise=clockwise;
    }
  }
  /** Incoming link metadata; keep segment indices aligned with route points. */
  public static List<String> linkTags(OsmTrack track){
    List<String> result=new ArrayList<>();
    if(track==null || track.nodes==null)return result;
    for(int i=1;i<track.nodes.size();i++){
      MessageData m=track.nodes.get(i).message;
      result.add(m==null?null:m.wayKeyValues);
    }
    return result;
  }
  public static List<Hint> read(OsmTrack track) {
    List<Hint> result=new ArrayList<>();
    if(track==null || track.nodes==null) return result;
    if(track.voiceHints!=null) for(VoiceHint h:track.voiceHints.list) {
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
      result.add(new Hint(i,end,exit,kind,h.cmd==VoiceHint.RNLB));
    }
    // Tagged roundabout with no explicit exit: do not invent a number.
    for(int n=1;n<track.nodes.size();n++){
      MessageData msg=track.nodes.get(n).message;
      if(msg==null || !msg.isRoundabout())continue;
      int start=n-1,end=n;
      while(end+1<track.nodes.size()){
        MessageData next=track.nodes.get(end+1).message;
        if(next==null||!next.isRoundabout())break;
        end++;
      }
      final int a=start,b=end;
      boolean explicit=result.stream().anyMatch(h->h.kind.equals("ROUNDABOUT")&&h.index<=b&&h.endIndex>=a);
      result.removeIf(h->!h.kind.equals("ROUNDABOUT")&&h.index>=a&&h.index<b);
      if(!explicit)result.add(new Hint(a,b,0,"ROUNDABOUT",false));
      n=end;
    }
    result.sort(Comparator.comparingInt(h->h.index));
    return result;
  }
}
