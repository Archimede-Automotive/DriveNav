package btools.router;
import java.io.File;
import java.nio.file.Files;
import java.util.Locale;
/** Diagnostic on named public-road fixtures. Actual router, no driver location. */
public final class NamedRoadCheck {
 public static void main(String[] args)throws Exception{
  ProfileCache.setSize(3);
  int cases=0,failures=0;
  for(String line:Files.readAllLines(new File(args[2]).toPath())){
   if(line.isBlank())continue;
   AlignedDirectionCheck.Way w=new AlignedDirectionCheck.Way(line);
   for(boolean shortest:new boolean[]{false,true})for(boolean reverse:new boolean[]{false,true}){
    boolean forbidden=("yes".equals(w.tag)&&reverse)||("-1".equals(w.tag)&&!reverse);
    AlignedDirectionCheck.P a=w.at(w.total*(reverse?.8:.2)),b=w.at(w.total*(reverse?.2:.8));
    RoutingContext rc=new RoutingContext();
    rc.localFunction=new File(args[1],"route-"+shortest+"-false.brf").getAbsolutePath();
    rc.memoryclass=64;rc.setAlternativeIdx(0);
    long start=System.nanoTime();
    RoutingEngine e=new RoutingEngine(null,null,new File(args[0]),new RoutingParamCollector().readPositions(new double[]{w.lon(a),w.lon(b)},new double[]{w.lat(a),w.lat(b)}),rc);
    e.quite=true;e.doRun(15000L);
    long ms=(System.nanoTime()-start)/1000000;
    OsmTrack t=e.foundTrack;cases++;
    String key="dataset="+args[3]+" way="+w.id+" short="+shortest+" reverse="+reverse+" forbidden="+forbidden;
    if(t==null||e.getErrorMessage()!=null||t.nodes.size()<2){
     failures++;System.out.println("STOFFI_RESULT "+key+" INCONCLUSIVE_NO_ROUTE ms="+ms+" error="+e.getErrorMessage());continue;
    }
    OsmPathElement first=t.nodes.get(0),last=t.nodes.get(t.nodes.size()-1);
    double snap1=a.dist(w.xy(first.getILat()/1e6-90,first.getILon()/1e6-180));
    double snap2=b.dist(w.xy(last.getILat()/1e6-90,last.getILon()/1e6-180));
    double progress=w.directed(t,reverse),span=w.total*.6;
    boolean ok=snap1<=8&&snap2<=8&&(forbidden?progress<=2:progress>=span*.7);
    if(!ok)failures++;
    System.out.printf(Locale.ROOT,"STOFFI_RESULT %s %s metres=%d directed=%.2f span=%.2f snap=%.2f,%.2f engineMs=%d%n",key,ok?"CONSISTENT_SAMPLE":"REVIEW",t.distance,progress,span,snap1,snap2,ms);
    for(OsmPathElement n:t.nodes)if(n.message!=null&&n.message.wayKeyValues!=null&&Double.isFinite(w.project(w.xy(n.getILat()/1e6-90,n.getILon()/1e6-180))))System.out.println("STOFFI_GRAPH_TAG "+key+" "+n.message.wayKeyValues);
   }
  }
  System.out.printf("STOFFI_SUMMARY dataset=%s cases=%d review=%d%n",args[3],cases,failures);
  if(cases==0||failures>0)throw new AssertionError("Named-road evidence requires review");
 }
}
