package com.archimede.drivenav
import org.junit.Test
import org.junit.Assert.*
class CityDedupTest {
 private fun city(kind:String,key:String,name:String="Mirandola",context:String="Modena",id:Long=1)=CityResult(name,context,44.88,11.06,kind,key,id)
 @Test fun hidesOnlyMatchingMunicipality(){val seat=city("PPLA3","08.036.023");val admin=city("ADM3","08.036.023",id=2);assertEquals(listOf(seat),CityDedup.distinct(listOf(seat,admin)))}
 @Test fun preservesHomonymsAndUnknowns(){val seat=city("PPLA3","08.036.023");val other=city("ADM3","08.037.001",id=2);val unknown=city("ADM3","",id=3);val village=city("PPL","08.036.023",id=4);val all=listOf(seat,other,unknown,village);assertEquals(all,CityDedup.distinct(all))}
 @Test fun distinguishesSameDisplayedName(){val a=city("PPLA3","a");val b=city("ADM3","b",id=2);assertNotEquals(CityDedup.label(a,listOf(a,b)),CityDedup.label(b,listOf(a,b)))}
}
