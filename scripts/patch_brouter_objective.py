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
s=replace_once(s,"    return cost;\n  }","    // DriveNav: preserve physical ETA, but select a distance or time objective.\n    if (rc.expctxWay.getCostfactor() > 9998. || distanceCost < 0.) return -1.;\n    if (rc.expctxWay.getVariableValue(\"drivenav_shortest\", 0.f) != 0.f) return dist + 0.5;\n    return Math.max(dist, (totalTime - before) * 40.) + 0.5;\n  }")
p.write_text(s)
# The modified model still uses upstream access, one-way, turn and node restrictions.
