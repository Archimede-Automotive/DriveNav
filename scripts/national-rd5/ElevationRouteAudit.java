package btools.router;
import java.io.File;
import java.util.*;
/** Compare terrain-rich route evidence with the sealed flat graph.
 * Fixed public town-center pairs are diagnostics, not user journeys.
 * Cross-border cases report observed coverage, never authorize foreign routing. */
public class ElevationRouteAudit {
 static final class Sample{
  final String name;final double lat1,lon1,lat2,lon2;final boolean border;
  Sample(String n,double a,double b,double c,double d,boolean border){name=n;lat1=a;lon1=b;lat2=c;lon2=d;this.border=border;}
 }
 static final Sample[] cases={
  new Sample("Bormio-Stelvio",46.467,10.374,46.5286,10.4532,false),
  new Sample("Cortina-Dobbiaco",46.5405,12.1357,46.735,12.221,false),
  new Sample("Pisa-Lucca",43.716,10.401,43.843,10.504,false),
  new Sample("Brennero-Gries",47.003,11.507,47.039,11.489,true),
  new Sample("Ventimiglia-Menton",43.791,7.608,43.775,7.495,true),
  new Sample("Como-Chiasso",45.809,9.084,45.834,9.031,true),
  new Sample("Tarvisio-Arnoldstein",46.507,13.586,46.551,13.710,true),
  new Sample("Gorizia-NovaGorica",45.943,13.622,45.956,13.648,true)
 };
 static class Result{int nodes,known,metres;int min=99999,max=-99999;long ms;float seconds;double snap1,snap2;boolean valid;}
 static double dist(double a,double b,OsmPathElement p){
  return Math.hypot((a-(p.getILat()/1e6-90))*111195,(b-(p.getILon()/1e6-180))*111195*Math.cos(Math.toRadians(a)));
 }
 static Result run(File dir,File profile,Sample s,boolean shortest,String graph){
  Result r=new Result();long start=System.nanoTime();
  try{
   RoutingContext rc=new RoutingContext();rc.localFunction=new File(profile,"route-"+shortest+"-false.brf").getAbsolutePath();rc.memoryclass=64;rc.setAlternativeIdx(0);
   RoutingEngine e=new RoutingEngine(null,null,dir,new RoutingParamCollector().readPositions(new double[]{s.lon1,s.lon2},new double[]{s.lat1,s.lat2}),rc);
   e.quite=true;e.doRun(30000L);r.ms=(System.nanoTime()-start)/1000000L;
   OsmTrack t=e.foundTrack;
   if(t==null||e.errorMessage!=null||t.nodes.size()<2){System.out.println("ELEVATION_ROUTE "+s.name+" graph="+graph+" shortest="+shortest+" NO_ROUTE "+e.errorMessage);return r;}
   r.nodes=t.nodes.size();r.metres=t.distance;r.seconds=t.getTotalSeconds();
   r.snap1=dist(s.lat1,s.lon1,t.nodes.get(0));r.snap2=dist(s.lat2,s.lon2,t.nodes.get(t.nodes.size()-1));
   for(OsmPathElement n:t.nodes)if(n.getSElev()!=Short.MIN_VALUE){r.known++;r.min=Math.min(r.min,n.getSElev());r.max=Math.max(r.max,n.getSElev());}
   r.valid=r.snap1<=100&&r.snap2<=100&&r.seconds>0&&r.metres>0;
   System.out.printf(Locale.ROOT,"ELEVATION_ROUTE %s graph=%s shortest=%s border=%s valid=%s metres=%d seconds=%.1f nodes=%d known=%d elevationRangeM=%.2f snap=%.2f,%.2f engineMs=%d%n",s.name,graph,shortest,s.border,r.valid,r.metres,r.seconds,r.nodes,r.known,r.known==0?0:(r.max-r.min)/4.0,r.snap1,r.snap2,r.ms);
  }catch(Exception e){System.out.println("ELEVATION_ROUTE "+s.name+" graph="+graph+" EXCEPTION "+e.getClass().getSimpleName());}
  return r;
 }
 public static void main(String[] args){
  File old=new File(args[0]),newer=new File(args[1]),profiles=new File(args[2]);
  ProfileCache.setSize(3);int controls=0,passed=0,borderPassed=0,borderCases=0;
  for(Sample s:cases)for(boolean shortest:new boolean[]{false,true}){
   Result a=run(old,profiles,s,shortest,"flat"),b=run(newer,profiles,s,shortest,"terrain");
   if(s.border){borderCases++;if(b.valid)borderPassed++;continue;}
   controls++;
   boolean mountain=!s.name.equals("Pisa-Lucca");
   if(a.valid&&b.valid&&b.known*100L>=b.nodes*95L&&(!mountain||b.max-b.min>=200))passed++;
  }
  System.out.println("ELEVATION_AUDIT_SUMMARY domestic="+controls+" consistent="+passed+" border="+borderPassed+"/"+borderCases);
  if(passed!=controls)throw new AssertionError("Domestic elevation sample requires review");
 }
}
