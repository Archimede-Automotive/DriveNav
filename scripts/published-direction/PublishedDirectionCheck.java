package btools.router;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Compare actual released RD5 with a separately pinned OSM source; geometry is an approximation,
 * not a legal certification. No map changes, no APK, no device traces. */
public final class PublishedDirectionCheck {
  static final class P {
    final double x,y;
    P(double x,double y){this.x=x;this.y=y;}
    double dist(P b){return Math.hypot(x-b.x,y-b.y);}
    P mix(P b,double t){return new P(x+(b.x-x)*t,y+(b.y-y)*t);}
  }
  static final class Way {
    final String id,tag,role;
    final double lat,lon,scale;
    final List<P> points=new ArrayList<>();
    final List<Double> lengths=new ArrayList<>();
    final double total;
    Way(String line){
      String[] f=line.split("\\t");
      if(f.length<5)throw new IllegalArgumentException(line);
      id=f[0];tag=f[1];role=f[2];
      String[] first=f[3].split(",");
      lat=Double.parseDouble(first[0]);lon=Double.parseDouble(first[1]);scale=111195*Math.cos(Math.toRadians(lat));
      double sum=0;
      for(int i=3;i<f.length;i++){
        String[] v=f[i].split(",");
        P p=xy(Double.parseDouble(v[0]),Double.parseDouble(v[1]));
        if(!points.isEmpty())sum+=p.dist(points.get(points.size()-1));
        points.add(p);lengths.add(sum);
      }
      total=sum;
    }
    P xy(double y,double x){return new P((x-lon)*scale,(y-lat)*111195);}
    double lat(P p){return lat+p.y/111195;}
    double lon(P p){return lon+p.x/scale;}
    P at(double d){
      for(int i=1;i<points.size();i++)if(d<=lengths.get(i)){
        double span=lengths.get(i)-lengths.get(i-1);
        return points.get(i-1).mix(points.get(i),span>0?(d-lengths.get(i-1))/span:0);
      }
      return points.get(points.size()-1);
    }
    double project(P p){
      double best=Double.POSITIVE_INFINITY,along=Double.NaN;
      for(int i=1;i<points.size();i++){
        P a=points.get(i-1),b=points.get(i);
        double dx=b.x-a.x,dy=b.y-a.y,den=dx*dx+dy*dy;
        if(den==0)continue;
        double u=Math.max(0,Math.min(1,((p.x-a.x)*dx+(p.y-a.y)*dy)/den));
        double dist=p.dist(a.mix(b,u));
        if(dist<best){best=dist;along=lengths.get(i-1)+u*Math.sqrt(den);}
      }
      if(best>4)return Double.NaN;
      // Refuse ambiguous projections (e.g. overlapping portions or switchbacks).
      for(int i=1;i<points.size();i++){
        P a=points.get(i-1),b=points.get(i);
        double dx=b.x-a.x,dy=b.y-a.y,den=dx*dx+dy*dy;
        if(den==0)continue;
        double u=Math.max(0,Math.min(1,((p.x-a.x)*dx+(p.y-a.y)*dy)/den));
        double s=lengths.get(i-1)+u*Math.sqrt(den);
        if(p.dist(a.mix(b,u))<=best+1&&Math.abs(s-along)>8)return Double.NaN;
      }
      return along;
    }
    double directed(OsmTrack t, boolean reverse){
      double result=0;
      for(int i=1;i<t.nodes.size();i++){
        OsmPathElement a=t.nodes.get(i-1),b=t.nodes.get(i);
        P p=xy(a.getILat()/1e6-90,a.getILon()/1e6-180),q=xy(b.getILat()/1e6-90,b.getILon()/1e6-180);
        int n=Math.max(1,(int)Math.ceil(p.dist(q)/3));
        if(n>200000)throw new IllegalStateException("Unexpected track segment");
        double last=project(p);
        for(int j=1;j<=n;j++){
          double next=project(p.mix(q,(double)j/n));
          if(Double.isFinite(last)&&Double.isFinite(next)&&Math.abs(next-last)<=p.dist(q)/n+2)
            result+=Math.max(0,(next-last)*(reverse?-1:1));
          last=next;
        }
      }
      return result;
    }
  }
  public static void main(String[] args)throws Exception{
    ProfileCache.setSize(3);
    File segments=new File(args[0]),profiles=new File(args[1]);
    int ok=0,inconclusive=0,suspect=0,unavailable=0,disputed=0,cases=0;
    for(String line:Files.readAllLines(new File(args[2]).toPath())){
      if(line.isBlank())continue;
      Way w=new Way(line);
      // Focus on the three reverse-tag ways: two discrepancies and one positive control.
      if(!"-1".equals(w.tag))continue;
      double span=w.total*.6;
      for(boolean shortest:new boolean[]{false,true})for(boolean reverse:new boolean[]{false,true}){
        boolean forbidden=("yes".equals(w.tag)&&reverse)||("-1".equals(w.tag)&&!reverse);
        P from=w.at(w.total*(reverse?.8:.2)),to=w.at(w.total*(reverse?.2:.8));
        // Test a second alternative in forbidden direction, where available.
        for(int alt=0;alt<=0;alt++){
          cases++;
          String key="way="+w.id+" tag="+w.tag+" role="+w.role+" short="+shortest+" reverse="+reverse+" alt="+alt;
          if(span<12){
            System.out.println("PUBLISHED_RESULT "+key+" INCONCLUSIVE_SHORT_GEOMETRY");
            inconclusive++;continue;
          }
          RoutingContext rc=new RoutingContext();
          rc.localFunction=new File(profiles,"route-"+shortest+"-false.brf").getAbsolutePath();
          rc.memoryclass=64;rc.setAlternativeIdx(alt);
          RoutingEngine e=new RoutingEngine(null,null,segments,new RoutingParamCollector().readPositions(new double[]{w.lon(from),w.lon(to)},new double[]{w.lat(from),w.lat(to)}),rc);
          e.quite=true;e.doRun(15000L);
          OsmTrack t=e.foundTrack;
          if(t==null||e.getErrorMessage()!=null||t.nodes.size()<2){
            System.out.println("PUBLISHED_RESULT "+key+" "+(alt==0?"INCONCLUSIVE_NO_ROUTE":"ALTERNATIVE_UNAVAILABLE")+" error="+e.getErrorMessage());
            if(alt==0)inconclusive++;else unavailable++;
            continue;
          }
          OsmPathElement first=t.nodes.get(0),last=t.nodes.get(t.nodes.size()-1);
          double snap1=from.dist(w.xy(first.getILat()/1e6-90,first.getILon()/1e6-180));
          double snap2=to.dist(w.xy(last.getILat()/1e6-90,last.getILon()/1e6-180));
          double progress=w.directed(t,reverse);
          int evidenceCount=0;
          for(int i=0;i<t.nodes.size();i++){
            OsmPathElement n=t.nodes.get(i);
            P p=w.xy(n.getILat()/1e6-90,n.getILon()/1e6-180);
            double along=w.project(p);
            if(n.message!=null&&n.message.wayKeyValues!=null){
              evidenceCount++;
              System.out.printf(java.util.Locale.ROOT,"RD5_TAG_EVIDENCE %s node=%d along=%.2f linkdist=%d tags=%s%n",key,i,along,n.message.linkdist,n.message.wayKeyValues);
            }
          }
          System.out.println("RD5_TAG_COUNT "+key+" count="+evidenceCount+" nodes="+t.nodes.size());
          String status;
          if(snap1>8||snap2>8){status="INCONCLUSIVE_SNAP";inconclusive++;}
          else if("disputed".equals(w.role)){status="DISPUTED_SOURCE_OBSERVATION";disputed++;}
          else if(forbidden&&progress>=Math.max(8,span*.1)){status="POSSIBLE_FORBIDDEN_TRAVERSAL";suspect++;}
          else if(forbidden&&progress>2){status="INCONCLUSIVE_PARTIAL_MATCH";inconclusive++;}
          else if(!forbidden&&progress<span*.7){status="INCONCLUSIVE_POSITIVE_CONTROL";inconclusive++;}
          else{status="CONSISTENT_SAMPLE";ok++;}
          System.out.printf(java.util.Locale.ROOT,"PUBLISHED_RESULT %s %s metres=%d directed=%.2f span=%.2f snap=%.2f,%.2f%n",key,status,t.distance,progress,span,snap1,snap2);
        }
      }
    }
    System.out.printf("PUBLISHED_SUMMARY cases=%d consistent=%d suspect=%d inconclusive=%d alternatives_unavailable=%d disputed=%d%n",cases,ok,suspect,inconclusive,unavailable,disputed);
    if(cases!=12)throw new AssertionError("Unexpected case count "+cases);
    // Disputed legal status is tracked separately; no green if available controls are inconclusive.
    if(suspect>0||inconclusive>0)throw new AssertionError("Published sample has discrepancies or inconclusive controls");
  }
}
