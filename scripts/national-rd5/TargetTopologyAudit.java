package btools.router;
import btools.mapaccess.MatchedWaypoint;
import btools.mapaccess.OsmNode;
import java.io.File;
import java.nio.file.Files;
import java.util.Locale;
public class TargetTopologyAudit {
 static String node(OsmNode n){return n==null?"null":String.format(Locale.ROOT,"%.6f,%.6f",n.ilat/1e6-90,n.ilon/1e6-180);}
 public static void main(String[] args)throws Exception{
  ProfileCache.setSize(3);
  int cases=0,near=0;
  for(String row:Files.readAllLines(new File(args[2]).toPath())){
   String[] f=row.split("\\t");
   double a=Double.parseDouble(f[1]),b=Double.parseDouble(f[2]),c=Double.parseDouble(f[3]),d=Double.parseDouble(f[4]);
   for(boolean shortest:new boolean[]{false,true}){
    cases++;
    RoutingContext rc=new RoutingContext();
    rc.localFunction=new File(args[1],"route-"+shortest+"-false.brf").getAbsolutePath();rc.memoryclass=64;rc.setAlternativeIdx(0);
    RoutingEngine e=new RoutingEngine(null,null,new File(args[0]),new RoutingParamCollector().readPositions(new double[]{b,d},new double[]{a,c}),rc);
    e.quite=true;e.doRun(15000L);
    String key=f[0]+" shortest="+shortest;
    OsmTrack t=e.foundTrack;
    if(e.matchedWaypoints!=null)for(MatchedWaypoint m:e.matchedWaypoints)System.out.println("TARGET_MATCH "+key+" "+m.name+" radius="+m.radius+" cross="+node(m.crosspoint)+" edge="+node(m.node1)+" / "+node(m.node2));
    if(t==null||e.errorMessage!=null||t.nodes.size()<2){System.out.println("TARGET_ROUTE "+key+" NO_ROUTE "+e.errorMessage);continue;}
    double s=ElevationRouteAudit.dist(a,b,t.nodes.get(0)),z=ElevationRouteAudit.dist(c,d,t.nodes.get(t.nodes.size()-1));
    if(s<=8&&z<=8)near++;
    System.out.printf(Locale.ROOT,"TARGET_ROUTE %s metres=%d snap=%.2f,%.2f %s%n",key,t.distance,s,z,s<=8&&z<=8?"NEAR":"REVIEW");
    OsmPathElement last=t.nodes.get(t.nodes.size()-1);
    System.out.printf(Locale.ROOT,"TARGET_ACTUAL_END %s %.6f,%.6f%n",key,last.getILat()/1e6-90,last.getILon()/1e6-180);
    for(int i=Math.max(0,t.nodes.size()-5);i<t.nodes.size();i++){OsmPathElement n=t.nodes.get(i);if(n.message!=null)System.out.println("TARGET_END_TAG "+key+" "+n.message.wayKeyValues);}
   }
  }
  if(cases!=10)throw new AssertionError("Missing diagnostic cases");
  System.out.println("TARGET_TOPOLOGY_EVIDENCE cases="+cases+" near="+near+" RELEASE_GATE=BLOCKED");
 }
}
