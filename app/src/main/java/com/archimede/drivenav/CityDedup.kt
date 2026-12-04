package com.archimede.drivenav
import java.text.Normalizer
import java.util.Locale
internal data class CityResult(val name:String,val context:String,val lat:Double,val lon:Double,val kind:String="",val adminKey:String="",val id:Long=0)
internal object CityDedup {
 private fun normalize(s:String)=Normalizer.normalize(s,Normalizer.Form.NFKD).lowercase(Locale.ROOT).replace(Regex("\\p{M}+"),"").replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
 private val seats=setOf("PPLC","PPLA","PPLA2","PPLA3","PPLA4")
 fun distinct(items:List<CityResult>):List<CityResult>{
  val candidates=items.filter{it.adminKey.isNotBlank()&&it.kind in seats}
  return items.filterNot{item->
   item.kind=="ADM3" && item.adminKey.isNotBlank() && candidates.any{seat->seat.adminKey==item.adminKey&&normalize(seat.name)==normalize(item.name)}
  }
 }
 fun label(item:CityResult,items:List<CityResult>):String{
  val base=item.name+" · "+item.context
  if(items.count{it.name==item.name&&it.context==item.context}<=1)return base
  val kind=if(item.kind=="ADM3")"Comune" else "Località"
  return base+" · "+kind+" ("+String.format(Locale.ROOT,"%.4f, %.4f",item.lat,item.lon)+")"
 }
}
