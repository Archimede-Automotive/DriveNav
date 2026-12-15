package com.archimede.drivenav

import java.util.Locale

/** Offline Italian address parsing. Date-street aliases are scoped to a month,
 * never applied to house numbers or arbitrary Roman numerals in personal names. */
internal data class ItalianAddressQuery(val street:String,val civic:String?,val locality:String,val postcode:String?){
 companion object{
  private val number=Regex("[0-9]{1,6}(?:[a-z]|/[a-z0-9]{1,6})?",RegexOption.IGNORE_CASE)
  private val road=Regex("^(via|viale|piazza|piazzale|corso|strada|vicolo|largo|lungomare|borgo)\\b")
  private val houseAtEnd=Regex("^(.+?)\\s+([0-9]{1,6}(?:[a-z]|/[a-z0-9]{1,6})?)$",RegexOption.IGNORE_CASE)
  private val month="gennaio|febbraio|marzo|aprile|maggio|giugno|luglio|agosto|settembre|ottobre|novembre|dicembre"
  private val words=("uno due tre quattro cinque sei sette otto nove dieci undici dodici tredici quattordici quindici sedici diciassette diciotto diciannove venti ventuno ventidue ventitre ventiquattro venticinque ventisei ventisette ventotto ventinove trenta trentuno").split(" ")
  private fun roman(n:Int):String{
   val pairs=listOf(10 to "x",9 to "ix",5 to "v",4 to "iv",1 to "i")
   var rest=n
   return buildString{for((value,token) in pairs)while(rest>=value){append(token);rest-=value}}
  }
  private val days=(1..31).flatMap{n->listOf(n.toString(),roman(n),words[n-1]).map{it to n}}.toMap()+mapOf("primo" to 1)
  private val date=Regex("\\b("+days.keys.sortedByDescending{it.length}.joinToString("|")+")\\s+("+month+")\\b")
  fun parse(raw:String):ItalianAddressQuery?{
   if(raw.length>160)return null
   val parts=raw.split(',').map{it.trim()}.filter{it.isNotBlank()}.toMutableList()
   if(parts.isEmpty())return null
   val first=parts.removeAt(0)
   var civic:String?=null
   var street=first
   var town:String
   if(parts.isNotEmpty()){
    if(parts.first().matches(number)){
     civic=parts.removeAt(0).lowercase(Locale.ROOT)
    }else{
     houseAtEnd.matchEntire(first)?.let{
      // A year immediately following a named date may be part of the street.
      if(!(it.groupValues[2].length==4&&date.containsMatchIn(SearchPolicy.normalize(it.groupValues[1])))){
       street=it.groupValues[1];civic=it.groupValues[2].lowercase(Locale.ROOT)
      }
     }
    }
    town=parts.joinToString(" ")
   }else{
    // Natural street + house + municipality; do not mistake the date's day
    // for a civic. If the split is ambiguous, keep generic search available.
    val tokens=first.split(Regex("\\s+"))
    val candidates=(2 until tokens.lastIndex).filter{i->
     tokens[i].matches(number)&&tokens.drop(i+1).any{it.any(Char::isLetter)}&&
      !Regex("^(?:"+month+")$",RegexOption.IGNORE_CASE).matches(tokens[i+1])&&
      !(tokens[i].matches(Regex("\\d{4}"))&&date.containsMatchIn(SearchPolicy.normalize(tokens.take(i).joinToString(" "))))&&
      !(tokens[i].matches(Regex("\\d{5}"))&&i>0&&tokens[i-1].matches(number))
    }
    if(candidates.size==1){
     val i=candidates.single();street=tokens.take(i).joinToString(" ");civic=tokens[i].lowercase(Locale.ROOT);town=tokens.drop(i+1).joinToString(" ")
    }else if(candidates.isEmpty()){
     // Date-named street without house; only use an unambiguous date boundary.
     val normalized=SearchPolicy.normalize(first)
     val m=date.find(normalized)?:return null
     if(m.range.last+1>=normalized.length)return null
     street=normalized.substring(0,m.range.last+1);town=normalized.substring(m.range.last+1).trim()
     if(town.firstOrNull()?.isDigit()==true)return null
    }else return null
   }
   if(!road.containsMatchIn(SearchPolicy.normalize(street)))return null
   // A comma after the street is also allowed before a combined
   // house-number + municipality field. A five-digit leading token is
   // reserved for CAP unless the civic was explicitly separated by commas.
   if(civic==null&&parts.isNotEmpty()){
    val leading=Regex("^([0-9]{1,6}(?:[a-z]|/[a-z0-9]{1,6})?)\\s+(.+)$",RegexOption.IGNORE_CASE).matchEntire(town)
    if(leading!=null&&!leading.groupValues[1].matches(Regex("\\d{5}"))){
     civic=leading.groupValues[1].lowercase(Locale.ROOT)
     town=leading.groupValues[2].trim()
    }
   }
   town=town.replace(Regex("\\s+(Italia|Italy)$",RegexOption.IGNORE_CASE),"").trim()
   val cap=Regex("^(\\d{5})\\s+").find(town)?.groupValues?.get(1)
   if(cap!=null)town=town.removePrefix(cap).trim()
   town=town.replace(Regex("\\s+[A-Z]{2}$"),"").trim()
   if(town.length !in 2..80||!town.any{it.isLetter()})return null
   return ItalianAddressQuery(street,civic,town,cap)
  }
  private fun canonicalStreet(raw:String):String{
   val n=SearchPolicy.normalize(raw).replace(Regex("\\b(?:j f|jf|john f|john fitzgerald) kennedy\\b"),"kennedy")
   return date.replace(n){m->days.getValue(m.groupValues[1]).toString()+" "+m.groupValues[2]}
  }
  private fun variants(raw:String):List<String>{
   val canonical=canonicalStreet(raw)
   val m=date.find(canonical)?:return listOf(canonical)
   val day=days.getValue(m.groupValues[1])
   val aliases=listOf(day.toString(),roman(day),words[day-1])+if(day==1)listOf("primo")else emptyList()
   return (listOf(SearchPolicy.normalize(raw),canonical)+aliases.map{alias->
    canonical.replaceRange(m.range,alias+" "+m.groupValues[2])
   }).distinct()
  }
 }
 val streetTerm get()=canonicalStreet(street)
 fun expressions(includeCivic:Boolean,allowUnscoped:Boolean=true):List<String>{
  if(includeCivic&&civic==null)return emptyList()
  val bases=variants(street).map{it+if(includeCivic)" "+civic else ""}
  return (bases.map{it+" "+locality}+bases.flatMap{base->listOfNotNull(postcode?.let{base+" "+it})}+
   if(allowUnscoped)bases else emptyList()).distinct()
 }
 private fun splitHouse(raw:String)=houseAtEnd.matchEntire(raw.trim())
 fun matchName(candidate:CityResult,includeCivic:Boolean):Boolean{
  val raw=candidate.name.trim()
  if(includeCivic){
   if(candidate.kind!="ADDRESS"||civic==null)return false
   val m=splitHouse(raw)?:return false
   return m.groupValues[2].equals(civic,true)&&canonicalStreet(m.groupValues[1])==streetTerm
  }
  if(candidate.kind=="STREET")return canonicalStreet(raw)==streetTerm
  // Without a requested civic, show genuine indexed address points when a
  // street centroid is unavailable; never substitute a different requested civic.
  if(civic==null&&candidate.kind=="ADDRESS"){
   val m=splitHouse(raw)?:return false
   return canonicalStreet(m.groupValues[1])==streetTerm
  }
  return false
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
  val suffix=listOfNotNull(candidate.context.takeIf{it.isNotBlank()},qualifier,
   if(!includeCivic&&civic!=null)"Civico $civic non trovato · punto indicativo della via"
   else if(!includeCivic&&candidate.kind=="STREET")"Punto indicativo della via" else null)
  return candidate.copy(context=suffix.joinToString(" · "))
 }
}
