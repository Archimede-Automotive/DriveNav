#!/usr/bin/env python3
"""Small, reviewed objective change to the pinned BRouter source. No external scripts."""
import pathlib,sys
root=pathlib.Path(sys.argv[1])
p=root/"brouter-core/src/main/java/btools/router/KinematicPath.java"
s=p.read_text()
def replace_once(s,old,new):
    if s.count(old)!=1: raise ValueError("Pinned source changed: "+old)
    return s.replace(old,new,1)
s=replace_once(s,"double cost = 0.;","double cost = 0.;\n    double before = totalTime;")
s=replace_once(s,"    return cost;\n  }","    // DriveNav: preserve physical ETA, but select a distance or time objective.\n    if (rc.expctxWay.getCostfactor() > 9998. || distanceCost < 0.) return -1.;\n    if (rc.expctxWay.getVariableValue(\"drivenav_shortest\", 0.f) != 0.f) return dist + 0.5;\n    double wrongWay = isStartpoint && rc.startDirectionValid && cosangle < 0. ? -cosangle * rc.driveNavWrongWayPenalty : 0.;\n    return Math.max(dist, (totalTime - before) * 40.) + wrongWay + 0.5;\n  }")
p.write_text(s)
# The modified model still uses upstream access, one-way, turn and node restrictions.

# DriveNav: process-local reference track, never serialize GPS/route to disk.
# Same endpoint/profile/nogo checks as upstream, stricter exact match and clean track only.
p=root/"brouter-core/src/main/java/btools/router/RoutingContext.java"
s=p.read_text()
s=replace_once(s,"  public String rawTrackPath;","  public String rawTrackPath;\n  public OsmTrack driveNavRawTrack;\n  public boolean driveNavReferenceUsed;\n  public int driveNavWrongWayPenalty;")
p.write_text(s)
p=root/"brouter-core/src/main/java/btools/router/RoutingEngine.java"
s=p.read_text()
old="      nearbyTrack = OsmTrack.readBinary(routingContext.rawTrackPath, waypoints.get(waypoints.size() - 1), routingContext.getNogoChecksums(), routingContext.profileTimestamp, debugInfo);"
new="""      OsmTrack memory = routingContext.driveNavRawTrack;
      OsmNodeNamed target = waypoints.get(waypoints.size() - 1);
      if (memory != null && !memory.isDirty && memory.endPoint != null && memory.endPoint.waypoint != null
          && memory.endPoint.waypoint.ilon == target.ilon && memory.endPoint.waypoint.ilat == target.ilat
          && memory.profileTimestamp == routingContext.profileTimestamp
          && java.util.Arrays.equals(memory.nogoChecksums, routingContext.getNogoChecksums())) {
        nearbyTrack = memory;
        routingContext.driveNavReferenceUsed = true;
      } else {
        nearbyTrack = OsmTrack.readBinary(routingContext.rawTrackPath, target, routingContext.getNogoChecksums(), routingContext.profileTimestamp, debugInfo);
      }"""
s=replace_once(s,old,new)
p.write_text(s)
