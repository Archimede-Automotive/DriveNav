package btools.router;
import java.io.File;
import java.util.Locale;
/** Research gate: reachable endpoints and previously evidenced distant matches
 * are separate contracts. A rejected match is not a successful route.
 * No permissions, thresholds, or source geometry are changed here. */
public final class TerrainSafetyAudit {
 static final double MAX_SNAP=100.0;
 static ElevationRouteAudit.Sample s(String name,double a,double b,double c,double d){
  return new ElevationRouteAudit.Sample(name,a,b,c,d,false);
 }
 static final ElevationRouteAudit.Sample[] reachable={
  s("Bormio-Stelvio",46.467,10.374,46.5286,10.4532),
  s("Cortina-Dobbiaco",46.5405,12.1357,46.735,12.221),
  s("Pisa-centre-Lucca-264943752",43.716,10.401,43.83964036,10.5031994),
  s("Pisa-road-Lucca-264943752",43.71573314308344,10.401800836105263,43.83964036,10.5031994),
  s("Pisa-centre-Lucca-932652390",43.716,10.401,43.84207407,10.4992868),
  s("Pisa-road-Lucca-932652390",43.71573314308344,10.401800836105263,43.84207407,10.4992868)
 };
 static final ElevationRouteAudit.Sample[] distant={
  s("Original-Pisa-Lucca",43.716,10.401,43.843,10.504),
  s("Pisa-centre-Via-della-Caserma",43.716,10.401,43.840143839999996,10.50080919),
  s("Pisa-road-Via-della-Caserma",43.71573314308344,10.401800836105263,43.840143839999996,10.50080919)
 };
 static boolean rejected(ElevationRouteAudit.Result r){
  // Require a real observed distant match, not a crash, timeout or missing data.
  return r.nodes>=2&&r.metres>0&&r.seconds>0&&Double.isFinite(r.snap1)&&Double.isFinite(r.snap2)
    &&(r.snap1>MAX_SNAP||r.snap2>MAX_SNAP)&&!r.valid;
 }
 public static void main(String[] args){
  File old=new File(args[0]),terrain=new File(args[1]),profiles=new File(args[2]);
  ProfileCache.setSize(3);int pos=0,ok=0,neg=0,rejected=0,border=0,borderOk=0;
  for(ElevationRouteAudit.Sample s:reachable)for(boolean shortest:new boolean[]{false,true}){
   pos++;
   ElevationRouteAudit.Result a=ElevationRouteAudit.run(old,profiles,s,shortest,"flat"),b=ElevationRouteAudit.run(terrain,profiles,s,shortest,"terrain");
   boolean mountain=s.name.equals("Bormio-Stelvio")||s.name.equals("Cortina-Dobbiaco");
   boolean pass=a.valid&&b.valid&&b.known*100L>=b.nodes*95L&&(!mountain||b.max-b.min>=200);
   if(pass)ok++;
   System.out.println("TERRAIN_REACHABLE "+s.name+" shortest="+shortest+" "+(pass?"PASS":"REVIEW"));
  }
  for(ElevationRouteAudit.Sample s:distant)for(boolean shortest:new boolean[]{false,true}){
   neg++;
   ElevationRouteAudit.Result a=ElevationRouteAudit.run(old,profiles,s,shortest,"flat"),b=ElevationRouteAudit.run(terrain,profiles,s,shortest,"terrain");
   boolean pass=rejected(a)&&rejected(b);
   if(pass)rejected++;
   System.out.println("TERRAIN_DISTANT_MATCH "+s.name+" shortest="+shortest+" "+(pass?"EXPECTED_REJECTION_NOT_ROUTE":"REVIEW"));
  }
  for(ElevationRouteAudit.Sample s:ElevationRouteAudit.cases)if(s.border)for(boolean shortest:new boolean[]{false,true}){
   border++;ElevationRouteAudit.run(old,profiles,s,shortest,"flat");
   if(ElevationRouteAudit.run(terrain,profiles,s,shortest,"terrain").valid)borderOk++;
  }
  System.out.printf(Locale.ROOT,"TERRAIN_SAFETY_SUMMARY reachable=%d/%d distant_rejected=%d/%d border=%d/%d RELEASE_GATE=BLOCKED%n",ok,pos,rejected,neg,borderOk,border);
  if(pos!=12||neg!=6||border!=10||ok!=pos||rejected!=neg)throw new AssertionError("Research safety contract requires review");
 }
}
