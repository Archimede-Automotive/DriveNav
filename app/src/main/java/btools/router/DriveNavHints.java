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
  /** Raw hint, before angle aggregation. Return an index only for a normal,
   * well-described road bend, never a roundabout, link, exit or U-turn.
   * Class and priority alone are not road identity. */
  public static int continuityIndex(VoiceHint h) {
    if (h == null || h.cmd != 0 || h.indexInTrack <= 0 ||
        h.oldWay == null || h.goodWay == null || h.oldWay == h.goodWay ||
        h.oldWay.wayKeyValues == null || h.goodWay.wayKeyValues == null ||
        h.oldWay.isRoundabout() || h.goodWay.isRoundabout() ||
        h.oldWay.isLinktType() || h.goodWay.isLinktType() ||
        !h.oldWay.isGoodForCars() || !h.goodWay.isGoodForCars() ||
        h.oldWay.getPrio() != h.goodWay.getPrio() ||
        h.goodWay.isBadOneway() || h.badWays == null || h.badWays.isEmpty()) return -1;
    float angle=h.goodWay.turnangle;
    if (!Float.isFinite(angle) || Math.abs(angle)>=135f) return -1;
    String in=tag(h.oldWay.wayKeyValues,"highway"),out=tag(h.goodWay.wayKeyValues,"highway");
    if (in==null || !in.equals(out) || in.endsWith("_link")) return -1;
    for (MessageData other:h.badWays) {
      if (other==null) return -1;
      if (other.isBadOneway()) continue;
      // A real fork or ramp can require a choice even with the same street name.
      if (other.isLinktType() || other.isRoundabout() ||
          !Float.isFinite(other.turnangle) || Math.abs(other.turnangle-angle)<25f)
        return -1;
    }
    return h.indexInTrack;
  }
  private static String tag(String raw,String key) {
    if (raw==null) return null;
    String prefix=key+"=";
    for(String t:raw.split(" ")) if(t.startsWith(prefix)&&t.length()>prefix.length())
      return t.substring(prefix.length());
    return null;
  }
  /** An independently useful fallback: the engine reports only wrong-way
   * alternatives, so there is no drivable choice. Never infer identity from class. */
  public static boolean noDrivableChoice(VoiceHint h) {
    if (continuityIndex(h)<0) return false;
    for(MessageData other:h.badWays) if(!other.isBadOneway()) return false;
    return true;
  }
  /** A keep instruction is not lane guidance. At a proven ordinary signalised
   * intersection, downgrade it to straight only if the selected link and the
   * aggregate hint are straight and every competing drivable link is a distinct
   * turn. Preserve genuine forks, ramps, roundabouts and uncertain evidence. */
  static boolean straightAtSignal(VoiceHint h) {
    if(h==null || (h.cmd!=VoiceHint.KL && h.cmd!=VoiceHint.KR) ||
        h.oldWay==null || h.goodWay==null || h.oldWay.wayKeyValues==null ||
        h.goodWay.wayKeyValues==null || h.badWays==null || h.badWays.isEmpty() ||
        h.oldWay.isRoundabout() || h.goodWay.isRoundabout() ||
        h.oldWay.isLinktType() || h.goodWay.isLinktType() ||
        !h.oldWay.isGoodForCars() || !h.goodWay.isGoodForCars() ||
        h.goodWay.isBadOneway()) return false;
    String in=tag(h.oldWay.wayKeyValues,"highway"),out=tag(h.goodWay.wayKeyValues,"highway");
    if(in==null || !in.equals(out) || in.endsWith("_link") ||
        in.equals("motorway") || in.equals("trunk")) return false;
    return straightAtOrdinaryJunction(h) && "traffic_signals".equals(tag(h.oldWay.nodeKeyValues,"highway"));
  }
  /** Strict geometry fallback when a signal node is absent from the graph.
   * Does not infer lane assignments and never erases a genuine fork. */
  static boolean straightAtOrdinaryJunction(VoiceHint h) {
    if(h==null || (h.cmd!=VoiceHint.KL && h.cmd!=VoiceHint.KR) ||
        h.oldWay==null || h.goodWay==null || h.oldWay.wayKeyValues==null || h.goodWay.wayKeyValues==null ||
        h.badWays==null || h.badWays.isEmpty() || h.oldWay.isRoundabout() || h.goodWay.isRoundabout() ||
        h.oldWay.isLinktType() || h.goodWay.isLinktType() || !h.oldWay.isGoodForCars() ||
        !h.goodWay.isGoodForCars() || h.goodWay.isBadOneway())return false;
    String in=tag(h.oldWay.wayKeyValues,"highway"),out=tag(h.goodWay.wayKeyValues,"highway");
    if(in==null || !in.equals(out) || !(in.equals("residential")||in.equals("living_street")||in.equals("unclassified")||in.equals("tertiary")||in.equals("secondary")||in.equals("primary")))return false;
    if(h.oldWay.getPrio()!=h.goodWay.getPrio())return false;
    float selected=h.goodWay.turnangle;
    if(!Float.isFinite(selected)||Math.abs(selected)>12f||
        (h.angle!=Float.MAX_VALUE&&(!Float.isFinite(h.angle)||Math.abs(h.angle)>15f)))return false;
    boolean actualTurn=false;
    for(MessageData alternative:h.badWays) {
      if(alternative==null || alternative.wayKeyValues==null) return false;
      if(alternative.isBadOneway())continue;
      if(!alternative.isGoodForCars() || alternative.isRoundabout() ||
          alternative.isLinktType() || !Float.isFinite(alternative.turnangle) ||
          Math.abs(alternative.turnangle)<30f ||
          Math.abs(alternative.turnangle-selected)<25f) return false;
      actualTurn=true;
    }
    return actualTurn;
  }
  private static boolean ordinary(String highway) {
    return "residential".equals(highway)||"living_street".equals(highway)||
      "unclassified".equals(highway)||"tertiary".equals(highway)||
      "secondary".equals(highway)||"primary".equals(highway);
  }
  /** An ordinary junction with exactly one near-forward drivable continuation.
   * Raw topology, not the command's aggregated angle or class/priority alone.
   * A changing class/priority (e.g. crossing a major road) does not make
   * driving straight a turn. Never erase a competing near-forward branch. */
  private static boolean ordinaryThroughGeometry(VoiceHint h) {
    if(h==null || h.indexInTrack<=0 || h.roundaboutExit!=0 ||
        h.oldWay==null || h.goodWay==null || h.oldWay==h.goodWay ||
        h.oldWay.isRoundabout() || h.goodWay.isRoundabout() ||
        h.oldWay.isLinktType() || h.goodWay.isLinktType() ||
        !h.oldWay.isGoodForCars() || !h.goodWay.isGoodForCars() ||
        h.goodWay.isBadOneway() || h.badWays==null || h.badWays.isEmpty() ||
        !ordinary(tag(h.oldWay.wayKeyValues,"highway")) ||
        !ordinary(tag(h.goodWay.wayKeyValues,"highway"))) return false;
    float selected=h.goodWay.turnangle;
    if(!Float.isFinite(selected)||Math.abs(selected)>20f)return false;
    for(MessageData alternative:h.badWays) {
      if(alternative==null || alternative.wayKeyValues==null)return false;
      if(alternative.isBadOneway())continue;
      if(!alternative.isGoodForCars() || alternative.isRoundabout() ||
          alternative.isLinktType() || !Float.isFinite(alternative.turnangle) ||
          Math.abs(alternative.turnangle)<35f ||
          Math.abs(alternative.turnangle-selected)<30f)return false;
    }
    return true;
  }
  private static int mainRank(String highway) {
    if("primary".equals(highway))return 3;
    if("secondary".equals(highway))return 2;
    if("tertiary".equals(highway))return 1;
    return 0;
  }
  /** Following the main road round a bend is not a turn, even where a minor road
   * carries on straighter. Requires the same main class in and out and every
   * other drivable branch strictly minor; equal or higher branches, links,
   * roundabouts and sharp corners keep the instruction. */
  static boolean followsMainRoad(VoiceHint h) {
    if(h==null || h.indexInTrack<=0 || h.roundaboutExit!=0 ||
        h.oldWay==null || h.goodWay==null || h.oldWay==h.goodWay ||
        h.oldWay.isRoundabout() || h.goodWay.isRoundabout() ||
        h.oldWay.isLinktType() || h.goodWay.isLinktType() ||
        !h.oldWay.isGoodForCars() || !h.goodWay.isGoodForCars() ||
        h.goodWay.isBadOneway() || h.badWays==null || h.badWays.isEmpty())return false;
    String in=tag(h.oldWay.wayKeyValues,"highway"),out=tag(h.goodWay.wayKeyValues,"highway");
    int main=mainRank(out);
    if(main==0 || !out.equals(in))return false;
    float selected=h.goodWay.turnangle;
    if(!Float.isFinite(selected)||Math.abs(selected)>50f||
        (h.angle!=Float.MAX_VALUE&&(!Float.isFinite(h.angle)||Math.abs(h.angle)>50f)))return false;
    for(MessageData other:h.badWays) {
      if(other==null || other.wayKeyValues==null)return false;
      if(other.isBadOneway())continue;
      String highway=tag(other.wayKeyValues,"highway");
      if(highway==null || highway.endsWith("_link") || highway.equals("motorway") ||
          highway.equals("trunk") || other.isRoundabout() || other.isLinktType() ||
          mainRank(highway)>=main)return false;
    }
    return true;
  }
  /** Use before BRouter collects angles from neighboring shape segments. */
  public static boolean rawOrdinaryContinuation(VoiceHint h) {
    return h!=null && h.cmd==0 && (ordinaryThroughGeometry(h) || followsMainRoad(h));
  }
  private static boolean ordinaryTurnCommand(int cmd) {
    return cmd==VoiceHint.TL||cmd==VoiceHint.TR||
      cmd==VoiceHint.TSLL||cmd==VoiceHint.TSLR||
      cmd==VoiceHint.TSHL||cmd==VoiceHint.TSHR||
      cmd==VoiceHint.KL||cmd==VoiceHint.KR;
  }
  /** Defense in depth for non-aggregated turn commands. A substantial
   * collective angle may represent another nearby real decision; keep it.
   * The raw hook is responsible for preventing false aggregation. */
  static boolean straightFinalTurn(VoiceHint h) {
    return h!=null && ordinaryTurnCommand(h.cmd) && ordinaryThroughGeometry(h) &&
      (h.angle==Float.MAX_VALUE || (Float.isFinite(h.angle)&&Math.abs(h.angle)<=20f));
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
        case VoiceHint.KL: kind=straightAtOrdinaryJunction(h)?"STRAIGHT":"KEEP_LEFT"; break;
        case VoiceHint.KR: kind=straightAtOrdinaryJunction(h)?"STRAIGHT":"KEEP_RIGHT"; break;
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
      if(straightFinalTurn(h) || (ordinaryTurnCommand(h.cmd) && followsMainRoad(h)))kind="STRAIGHT";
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
