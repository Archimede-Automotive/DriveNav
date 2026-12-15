#!/usr/bin/env python3
"""Small, reviewed hook for the pinned BRouter: remove proven continuations
before the engine aggregates angles. Disabled unless the caller provides proof."""
from pathlib import Path
import sys

root=Path(sys.argv[1])/"brouter-core/src/main/java/btools/router"

def replace(file,old,new):
    p=root/file
    s=p.read_text()
    if s.count(old)!=1:
        raise SystemExit("Unexpected pinned source: "+file+" / "+old[:80])
    p.write_text(s.replace(old,new,1))

replace("RoutingContext.java","public final class RoutingContext {",
"""public final class RoutingContext {
  public java.util.function.BiPredicate<OsmTrack, VoiceHint> driveNavContinuation;""")
replace("VoiceHint.java","  boolean turnAngleConsumed;",
"""  boolean turnAngleConsumed;
  boolean driveNavProvenContinuation;""")
replace("OsmTrack.java","    List<VoiceHint> results = vproc.process(inputs);",
"""    if (rc.carMode && rc.driveNavContinuation != null) {
      for (VoiceHint input : inputs) {
        if (input.cmd != 0 || input.indexInTrack <= 0 ||
            input.indexInTrack >= nodes.size() - 1) continue;
        boolean proven = false;
        try {
          proven = rc.driveNavContinuation.test(this, input);
        } catch (RuntimeException ignored) {
          // Unavailable/ambiguous evidence must keep the original instruction.
        }
        if (proven) {
          input.driveNavProvenContinuation = true;
          input.turnAngleConsumed = true;
        }
      }
    }
    List<VoiceHint> results = vproc.process(inputs);""")
replace("VoiceHintProcessor.java",
"      if (hintIdx != 0) distance += input.goodWay.linkdist;",
"""      if (hintIdx != 0) distance += input.goodWay.linkdist;
      // Preserve travel distance, but do not trigger or aggregate a proven bend.
      if (input.driveNavProvenContinuation) continue;""")
