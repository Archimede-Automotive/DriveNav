package btools.mapcreator;
import java.io.*;
import java.nio.file.*;
/** Exact-grid, negative coordinate, interpolation and no-data tests. */
public class NationalHgtTest{
 public static void main(String[] args)throws Exception{
  Path d=Files.createTempDirectory("hgt-test");
  try{
   Path f=d.resolve("N44E010.hgt");
   try(DataOutputStream s=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(f)))){
    for(int row=0;row<1201;row++)for(int col=0;col<1201;col++)
     s.writeShort(row==0&&col==0?Short.MIN_VALUE:(col==0?0:col));
   }
   NationalHgtElevation h=new NationalHgtElevation(d.toString());
   check(h.at(190000000,134000000)==0,"valid zero at southwest");
   check(h.at(190500000,134500000)==2400,"central exact point");
   check(h.at(190500417,134500000)==2402,"interpolation");
   check(h.at(191000000,134000000)==Short.MIN_VALUE,"missing tile");
   Path west=d.resolve("N44W001.hgt");
   Files.copy(f,west);
   check(h.at(179500000,134500000)==2400,"negative longitude");
   check(h.at(190000000,134999999)==Short.MIN_VALUE,"missing input sample");
   System.out.println("HGT_SAMPLER_TEST_PASS");
  }finally{try(java.util.stream.Stream<Path> files=Files.walk(d)){for(Path p:files.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new))Files.delete(p);}}
 }
 private static void check(boolean condition,String name){if(!condition)throw new AssertionError(name);}
}
