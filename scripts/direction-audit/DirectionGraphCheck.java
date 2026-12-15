package btools.router;

import java.io.File;
import java.util.Arrays;

/** Actual RoutingEngine over locally generated synthetic RD5, both objectives. */
public final class DirectionGraphCheck {
  public static void main(String[] args) {
    ProfileCache.setSize(3);
    File segments=new File(args[0]), profiles=new File(args[1]);
    String[] tags={"yes","-1","no"};
    int cases=0;
    for(boolean shortest:new boolean[]{false,true}) for(int i=0;i<tags.length;i++) for(boolean reversed:new boolean[]{false,true}) {
      double y=1.10+i*.03;
      double a=reversed?1.1055:1.1005, b=reversed?1.1005:1.1055;
      boolean forbidden=("yes".equals(tags[i])&&reversed)||("-1".equals(tags[i])&&!reversed);
      RoutingContext rc=new RoutingContext();
      rc.localFunction=new File(profiles,"route-"+shortest+"-false.brf").getAbsolutePath();
      rc.memoryclass=64;rc.setAlternativeIdx(0);
      RoutingEngine e=new RoutingEngine(null,null,segments,new RoutingParamCollector().readPositions(new double[]{a,b},new double[]{y,y}),rc);
      e.quite=true;e.doRun(15000L);
      OsmTrack t=e.foundTrack;
      if(t==null||e.getErrorMessage()!=null)throw new AssertionError("Missing route "+tags[i]+" reversed="+reversed+" "+e.getErrorMessage());
      double highest=0;
      for(OsmPathElement n:t.nodes)highest=Math.max(highest,n.ilat/1e6-90.0-y);
      boolean detour=highest>.002;
      System.out.printf("DIRECTION_GRAPH shortest=%s tag=%s reversed=%s expectedDetour=%s actualDetour=%s distance=%d%n",shortest,tags[i],reversed,forbidden,detour,t.distance);
      if(detour!=forbidden)throw new AssertionError("Wrong path direction");
      cases++;
    }
    if(cases!=12)throw new AssertionError("Missing cases");
    System.out.println("DIRECTION_GRAPH_PASS "+cases);
  }
}
