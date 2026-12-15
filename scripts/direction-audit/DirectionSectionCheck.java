package btools.router;

import java.io.File;
import btools.expressions.BExpressionContextWay;

/** Exercise the actual pinned profile and patched KinematicPath, not a duplicate policy. */
public final class DirectionSectionCheck {
  public static void main(String[] args) {
    ProfileCache.setSize(3);
    int cases=0;
    for(boolean shortest : new boolean[]{false,true}) {
      RoutingContext rc=new RoutingContext();
      rc.localFunction=new File(args[0],"route-"+shortest+"-false.brf").getAbsolutePath();
      rc.memoryclass=64;
      ProfileCache.parseProfile(rc);
      try {
        BExpressionContextWay ctx=rc.expctxWay;
        for(String tag : new String[]{"yes","-1","no"}) {
          for(boolean reversed : new boolean[]{false,true}) {
            boolean forbidden=("yes".equals(tag)&&reversed)||("-1".equals(tag)&&!reversed);
            int[] data=ctx.createNewLookupData();
            ctx.addLookupValue("highway","residential",data);
            ctx.addLookupValue("oneway",tag,data);
            ctx.addLookupValue("maxspeed","50",data);
            byte[] encoded=ctx.encode(data);
            ctx.evaluate(reversed,encoded);
            float cf=ctx.getCostfactor();
            KinematicPath path=new KinematicPath();
            path.resetState();
            double cost=path.processWaySection(rc,100.0,0.0,100.0,0.0,1.0,true,0,0);
            System.out.printf("DIRECTION_SECTION shortest=%s tag=%s reversed=%s forbidden=%s costfactor=%f cost=%f%n",shortest,tag,reversed,forbidden,cf,cost);
            if(!Float.isFinite(cf)||!Double.isFinite(cost)||(forbidden?(cf<9999||cost>=0):(cf>=9999||cost<=0)))
              throw new AssertionError("Directional rejection mismatch");
            cases++;
          }
        }
      } finally {ProfileCache.releaseProfile(rc);}
    }
    if(cases!=12) throw new AssertionError("Missing cases");
    System.out.println("DIRECTION_SECTION_PASS "+cases);
  }
}
