package com.archimede.drivenav

/** Interpret only canonical BRouter MessageData fields. A booth alone is not
 * evidence of a paid road for this vehicle: a free ramp, inactive booth or
 * special access may be present. Never turn ambiguous evidence into zero.
 * RD5 lookup 11 does not preserve all original OSM toll qualifiers. */
internal data class RouteTollEvidence(val paid:Boolean,val complete:Boolean,val unresolvedCharge:Boolean){
 companion object{
  private fun parse(s:String)=s.trim().split(Regex("\\s+")).mapNotNull{token->
   val i=token.indexOf('=');if(i<=0||i==token.lastIndex)null else token.substring(0,i) to token.substring(i+1)
  }.groupBy({it.first},{it.second})
  fun evaluate(rows:List<String>,distance:Int):RouteTollEvidence{
   var covered=0L;var paid=false;var uncertain=false
   if(distance<=0||rows.isEmpty())return RouteTollEvidence(false,false,false)
   for(row in rows){
    val f=row.split('\t')
    if(f.size<11)continue
    val metres=f[3].toLongOrNull()?:continue
    if(metres<0||metres>distance.toLong()+1000L)continue
    val way=parse(f[9]);val node=parse(f[10])
    val highway=way["highway"]?.singleOrNull()
    val toll=way["toll:motorcar"]?:way["toll:motor_vehicle"]?:way["toll"]
    val explicit=when(toll?.singleOrNull()){"yes","true"->true;"no","false"->false;else->null}
    val validRoad=highway!=null&&highway!="unknown"&&highway!="construction"&&highway!="proposed"
    val ferry=way["route"]?.singleOrNull()=="ferry"
    if(metres>0&&validRoad&&"direct_segment" !in way)covered+=metres
    if(metres>0&&validRoad&&!ferry&&explicit==true)paid=true
    if(toll!=null&&(explicit==null||!validRoad||ferry||metres==0L)&&explicit!=false)uncertain=true
    val booth=node["barrier"]?.contains("toll_booth")==true||node["highway"]?.any{it=="toll_gantry"||it=="toll_bridge"}==true
    if(booth&&!(metres>0&&validRoad&&!ferry&&explicit==true))uncertain=true
   }
   val enough=covered>=distance*0.95&&covered<=distance*1.10+100.0
   return RouteTollEvidence(paid,enough&&!uncertain,uncertain)
  }
 }
}
