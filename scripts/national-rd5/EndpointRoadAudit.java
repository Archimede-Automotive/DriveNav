package btools.router;
import java.io.File;
import java.nio.file.Files;
import java.util.Locale;
public class EndpointRoadAudit {
 public static void main(String[] args)throws Exception{
  ProfileCache.setSize(3);
  int original=0,controls=0,pass=0;
  for(String row:Files.readAllLines(new File(args[3]).toPath())){
   String[] f=row.split("\\t");
   ElevationRouteAudit.Sample s=new ElevationRouteAudit.Sample(f[0],Double.parseDouble(f[1]),Double.parseDouble(f[2]),Double.parseDouble(f[3]),Double.parseDouble(f[4]),false);
   for(boolean shortest:new boolean[]{false,true}){
    ElevationRouteAudit.Result a=ElevationRouteAudit.run(new File(args[0]),new File(args[2]),s,shortest,"flat");
    ElevationRouteAudit.Result b=ElevationRouteAudit.run(new File(args[1]),new File(args[2]),s,shortest,"terrain");
    boolean ok=a.valid&&b.valid;
    if(f[0].equals("original-Pisa-Lucca")){original++;System.out.printf(Locale.ROOT,"ORIGINAL_ENDPOINT_OBSERVATION shortest=%s flat=%s terrain=%s%n",shortest,a.valid,b.valid);}
    else{controls++;if(ok)pass++;}
   }
  }
  System.out.printf("ENDPOINT_AUDIT_SUMMARY original=%d controls=%d consistent=%d%n",original,controls,pass);
  if(original!=2||controls<2||pass!=controls)throw new AssertionError("Accessible endpoint controls require review");
 }
}
