package com.archimede.drivenav

/** Comma-delimited addresses copied from maps. CAP and province are not required FTS tokens. */
internal data class ItalianAddressQuery(val street:String,val civic:String,val locality:String,val postcode:String?){
 companion object{
  private val number=Regex("[0-9]{1,6}(?:[a-z]|/[a-z0-9]{1,6})?")
  private val road=Regex("^(via|viale|piazza|piazzale|corso|strada|vicolo|largo|lungomare|borgo)\\b")
  fun parse(raw:String):ItalianAddressQuery?{
   val parts=raw.split(',').map{it.trim()}.filter{it.isNotBlank()}.toMutableList()
   if(parts.size<2)return null
   val first=parts.removeAt(0)
   val civic:String
   val street:String
   if(parts.firstOrNull()?.lowercase(java.util.Locale.ROOT)?.matches(number)==true){
    street=first;civic=parts.removeAt(0).lowercase(java.util.Locale.ROOT)
   }else{
    val m=Regex("^(.+?)\\s+([0-9]{1,6}(?:[a-zA-Z]|/[a-zA-Z0-9]{1,6})?)$").matchEntire(first)?:return null
    street=m.groupValues[1];civic=m.groupValues[2].lowercase(java.util.Locale.ROOT)
   }
   if(!road.containsMatchIn(SearchPolicy.normalize(street)))return null
   var town=parts.joinToString(" ").replace(Regex("\\s+(Italia|Italy)$",RegexOption.IGNORE_CASE),"").trim()
   val cap=Regex("^(\\d{5})\\s+").find(town)?.groupValues?.get(1)
   if(cap!=null)town=town.removePrefix(cap).trim()
   town=town.replace(Regex("\\s+[A-Z]{2}$"),"").trim()
   if(town.length !in 2..80||!town.any{it.isLetter()})return null
   return ItalianAddressQuery(street,civic,town,cap)
  }
  private fun canonicalStreet(raw:String):String{
   val n=SearchPolicy.normalize(raw)
   // Common explicit variants of the same commemorative street name.
   return n.replace(Regex("\\b(?:j f|jf|john f|john fitzgerald) kennedy\\b"),"kennedy")
  }
 }
 val streetTerm get()=canonicalStreet(street)
 fun expressions(includeCivic:Boolean):List<String>{
  val base=streetTerm+(if(includeCivic)" "+civic else "")
  return listOfNotNull(base+" "+locality,postcode?.let{base+" "+it},base).distinct()
 }
 fun matchName(candidate:CityResult,includeCivic:Boolean):Boolean{
  val raw=candidate.name.trim()
  if(includeCivic){
   if(candidate.kind!="ADDRESS")return false
   val m=Regex("^(.+?)\\s+([0-9]{1,6}(?:[a-zA-Z]|/[a-zA-Z0-9]{1,6})?)$").matchEntire(raw)?:return false
   return m.groupValues[2].equals(civic,true)&&canonicalStreet(m.groupValues[1])==streetTerm
  }
  return candidate.kind=="STREET"&&canonicalStreet(raw)==streetTerm
 }
 fun qualify(candidate:CityResult,anchor:RoutePoint?,includeCivic:Boolean):CityResult?{
  if(!matchName(candidate,includeCivic))return null
  val ctx=SearchPolicy.normalize(candidate.context)
  val town=SearchPolicy.normalize(locality)
  val contextTokens=ctx.split(" ")
  val townPresent=(" "+ctx+" ").contains(" "+town+" ")
  val postcodePresent=postcode!=null&&postcode in contextTokens
  val conflictingPostcode=postcode!=null&&contextTokens.any{it.matches(Regex("[0-9]{5}"))&&it!=postcode}
  if(conflictingPostcode)return null
  val hasTown=ctx.any{it.isLetter()}
  if(hasTown&&!townPresent)return null
  val near=anchor?.let{ArrivalPolicy.distance(it,RoutePoint(candidate.lat,candidate.lon))<=5_000.0}==true
  if(!townPresent&&!postcodePresent&&!near)return null
  val qualifier=if(!townPresent)"Località da verificare" else null
  val suffix=listOfNotNull(candidate.context.takeIf{it.isNotBlank()},qualifier,if(!includeCivic)"Civico $civic non trovato · punto indicativo della via" else null)
  return candidate.copy(context=suffix.joinToString(" · "))
 }
}
