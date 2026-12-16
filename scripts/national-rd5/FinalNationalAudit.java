package btools.router;
import java.io.File;
import java.nio.file.Files;
import java.util.Locale;
/** Actual engine and pinned profiles. A research audit, not a clearance of legal status. */
public final class FinalNationalAudit {
 public static void main(String[] args)throws Exception{
  ProfileCache.setSize(3);
  File segments=new File(args[0]),profiles=new File(args[1]);
  AlignedDirectionCheck.Way restricted=new AlignedDirectionCheck.Way(Files.readString(new File(args[3]).toPath()).trim());
  int cases=0,review=0,consistent=0;
  for(String row:Files.readAllLines(new File(args[2]).toPath())){
   String[] f=row.split("\\t");
   String key=f[0],kind=f[5];
   double ay=Double.parseDouble(f[1]),ax=Double.parseDouble(f[2]),by=Double.parseDouble(f[3]),bx=Double.parseDouble(f[4]);
   for(boolean shortest:new boolean[]{false,true}){
    cases++;
    RoutingContext rc=new RoutingContext();
    rc.localFunction=new File(profiles,"route-"+shortest+"-false.brf").getAbsolutePath();
    rc.memoryclass=64;rc.setAlternativeIdx(0);
    long start=System.nanoTime();
    RoutingEngine e=new RoutingEngine(null,null,segments,new RoutingParamCollector().readPositions(new double[]{ax,bx},new double[]{ay,by}),rc);
    e.quite=true;e.doRun(15000L);
    long ms=(System.nanoTime()-start)/1000000;
    OsmTrack t=e.foundTrack;
    if(t==null||e.errorMessage!=null||t.nodes.size()<2){
     // A refused through route may be legitimate; do not assume why.
     review++;System.out.println("FINAL_ROUTE "+key+" shortest="+shortest+" NO_ROUTE_REVIEW ms="+ms+" error="+e.errorMessage);continue;
    }
    OsmPathElement first=t.nodes.get(0),last=t.nodes.get(t.nodes.size()-1);
    double snap1=restricted.xy(ay,ax).dist(restricted.xy(first.getILat()/1e6-90,first.getILon()/1e6-180));
    double snap2=restricted.xy(by,bx).dist(restricted.xy(last.getILat()/1e6-90,last.getILon()/1e6-180));
    double progress=restricted.directed(t,false)+restricted.directed(t,true);
    int restrictedTagLinks=0;
    for(OsmPathElement n:t.nodes)if(n.message!=null&&n.message.wayKeyValues!=null&&(n.message.classifiermask&64)!=0)restrictedTagLinks++;
    boolean ok=snap1<=8&&snap2<=8&&(!"through".equals(kind)||progress<=2)&&(!"destination".equals(kind)||progress>2);
    if(ok)consistent++;else review++;
    System.out.printf(Locale.ROOT,"FINAL_ROUTE %s kind=%s shortest=%s %s metres=%d snap=%.2f,%.2f restrictedProgress=%.2f restrictedTaggedLinks=%d engineMs=%d%n",key,kind,shortest,ok?"CONSISTENT_SAMPLE":"REVIEW",t.distance,snap1,snap2,progress,restrictedTagLinks,ms);
   }
  }
  System.out.printf("FINAL_ROUTE_SUMMARY cases=%d consistent=%d review=%d%n",cases,consistent,review);
  if(cases==0)throw new AssertionError("No executed tests");
  // A red diagnostic case must not be hidden behind a green workflow.
  if(review>0)throw new AssertionError("Review needed: real route samples not all consistent");
 }
}
