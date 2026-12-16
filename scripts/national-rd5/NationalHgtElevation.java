package btools.mapcreator;

import java.io.*;
import java.util.*;

/** Research-only 3-arc-second HGT sampler, using the original OSM coordinates.
 * Zero is a valid height. Missing tiles/samples remain Short.MIN_VALUE.
 * Cache is bounded (36*1201*1201*2 bytes). No network in the map creator. */
final class NationalHgtElevation {
 private static final int SIZE=1201, STEP=1200;
 private final File dir;
 private final Set<String> missing=new HashSet<>();
 private final LinkedHashMap<String,short[]> cache=new LinkedHashMap<String,short[]>(48,.75f,true){
  @Override protected boolean removeEldestEntry(Map.Entry<String,short[]> e){return size()>36;}
 };
 NationalHgtElevation(String dir){this.dir=new File(dir);}
 static String key(int y,int x){return String.format(Locale.ROOT,"%s%02d%s%03d",y>=0?"N":"S",Math.abs(y),x>=0?"E":"W",Math.abs(x));}
 private String lastKey;
 private int lastX=Integer.MIN_VALUE,lastY=Integer.MIN_VALUE;
 private short[] last;
 private short[] load(int y,int x)throws IOException{
  if(lastX==x&&lastY==y)return last;
  String k=key(y,x);short[] a=cache.get(k);
  if(a==null&&!missing.contains(k)){
   File f=new File(dir,k+".hgt");
   if(!f.isFile())missing.add(k);
   else{
    if(f.length()!=2L*SIZE*SIZE)throw new IOException("Wrong HGT length: "+k);
    a=new short[SIZE*SIZE];
    try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(f)))){
     for(int i=0;i<a.length;i++)a[i]=in.readShort();
    }
    cache.put(k,a);
   }
  }
  lastKey=k;lastX=x;lastY=y;last=a;return a;
 }
 short at(int ilon,int ilat)throws IOException{
  int x=Math.floorDiv(ilon-180000000,1000000),y=Math.floorDiv(ilat-90000000,1000000);
  short[] a=load(y,x);if(a==null)return Short.MIN_VALUE;
  double col=Math.floorMod(ilon-180000000,1000000)*STEP/1000000.0;
  double row=STEP-Math.floorMod(ilat-90000000,1000000)*STEP/1000000.0;
  int i=Math.min(STEP-1,(int)row),j=Math.min(STEP-1,(int)col);
  double dy=row-i,dx=col-j;
  double[] weights={(1-dy)*(1-dx),(1-dy)*dx,dy*(1-dx),dy*dx};
  int[] offsets={i*SIZE+j,i*SIZE+j+1,(i+1)*SIZE+j,(i+1)*SIZE+j+1};
  double result=0;
  for(int n=0;n<4;n++){
   if(weights[n]<=1e-12)continue;
   short v=a[offsets[n]];if(v==Short.MIN_VALUE||v==-32767)return Short.MIN_VALUE;
   result+=v*weights[n];
  }
  long q=Math.round(result*4);
  return q>Short.MIN_VALUE&&q<=Short.MAX_VALUE?(short)q:Short.MIN_VALUE;
 }
}
