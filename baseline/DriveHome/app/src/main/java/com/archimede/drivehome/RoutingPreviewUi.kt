package com.archimede.drivehome

import android.location.Location
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class RoutingPreviewState {
 var searchOpen by mutableStateOf(false)
 var searchEntry by mutableStateOf("text")
 var searchCenter by mutableStateOf<RoutePoint?>(null)
 var destination by mutableStateOf<RoutePoint?>(null)
 var destinationName by mutableStateOf("")
 var route by mutableStateOf<RoutePreview?>(null)
 var busy by mutableStateOf(false)
 var failure by mutableStateOf<RouteFailure?>(null)
 fun clear(){destination=null;destinationName="";route=null;failure=null}
}

@Composable internal fun RoutingPreviewControls(store:OfflineRoutingStore,state:RoutingPreviewState,fix:Location?,center:RoutePoint?,gpsEnabled:Boolean,onOverview:()->Unit,onExpandSearch:()->Unit,mapContent:@Composable (Modifier)->Unit){
 val dialog=state.searchOpen
 fun setDialog(open:Boolean){state.searchOpen=open}
 var query by remember{mutableStateOf("")}
 var filter by remember{mutableStateOf(DestinationFilter.ALL)}
 var matches by remember{mutableStateOf<List<LocalPlace>>(emptyList())}
 var searching by remember{mutableStateOf(false)}
 var searchFailed by remember{mutableStateOf(false)}
 var detailCountries by remember{mutableStateOf<List<String>>(emptyList())}
 var saved by remember{mutableStateOf<List<SavedDestination>>(emptyList())}
 var saveMode by remember{mutableStateOf<String?>(null)}
 var favoriteName by remember{mutableStateOf("")}
 var saving by remember{mutableStateOf(false)}
 var saveError by remember{mutableStateOf(false)}
 var savedLoaded by remember{mutableStateOf(false)}
 var pendingGps by remember{mutableStateOf<RoutePoint?>(null)}
 var pendingDelete by remember{mutableStateOf<Pair<String,String>?>(null)}
 val scope=rememberCoroutineScope()
 val focus=LocalFocusManager.current
 val keyboard=LocalSoftwareKeyboardController.current
 val requester=remember{FocusRequester()}
 fun closeSearch(){focus.clearFocus();keyboard?.hide();setDialog(false);state.searchCenter=null}
 fun openSearch(entry:String="text"){state.searchCenter=center;state.searchEntry=entry;query="";filter=DestinationFilter.ALL;saveMode=null;setDialog(true);onExpandSearch()}
 BackHandler(dialog&&!saving&&pendingGps==null&&pendingDelete==null){if(saveMode!=null){saveMode=null;query=""}else closeSearch()}
 LaunchedEffect(dialog){if(dialog&&state.searchEntry=="text"){delay(120);requester.requestFocus();keyboard?.show()}}
 val mapPoint=stringResource(R.string.route_map_point)
 val gpsPoint=stringResource(R.string.route_saved_current_label)
 val notSet=stringResource(R.string.route_saved_not_set)
 val homeLabel=stringResource(R.string.route_saved_home)
 val workLabel=stringResource(R.string.route_saved_work)
 val addLabel=stringResource(R.string.route_saved_add)
 LaunchedEffect(query,dialog,filter,fix!=null,gpsEnabled){
  matches=emptyList();searchFailed=false
  if(dialog&&query.trim().length>=2){
   searching=true
   try{
    delay(300)
    val requested=query
    val requestedFilter=filter
    val origin=fix?.let{RoutePresentation.freshPoint(RoutePoint(it.latitude,it.longitude),(SystemClock.elapsedRealtimeNanos()-it.elapsedRealtimeNanos)/1_000_000L,if(it.hasAccuracy())it.accuracy else Float.NaN,gpsEnabled)}
    val found=withContext(Dispatchers.IO){store.search(requested,origin,requestedFilter)}
    if(requested==query&&requestedFilter==filter) matches=found
   }catch(e:CancellationException){throw e}
   catch(_:Exception){searchFailed=true}
   finally{searching=false}
  }else searching=false
 }
 LaunchedEffect(dialog){
   savedLoaded=false;saveError=false
   try{val data=withContext(Dispatchers.IO){store.savedPlaces.load() to store.countrySearch.installed()};saved=data.first;detailCountries=data.second;savedLoaded=true
    if(dialog){
     when(state.searchEntry){
      "fuel"->{query="distributore";filter=DestinationFilter.PLACES}
      "home","work"->{val id=state.searchEntry;saveMode=id;favoriteName=""}
     }
     state.searchEntry="text"
    }
   }
   catch(e:CancellationException){throw e}
   catch(_:Exception){saveError=true}
 }
 fun choose(point:RoutePoint,name:String){
  val mode=saveMode
  if(mode==null){
   state.destination=point;state.destinationName=name;state.route=null;state.failure=null;closeSearch()
  }else if(!saving&&savedLoaded){
   saving=true;saveError=false
   val label=if(mode!="home"&&mode!="work") favoriteName.trim().ifBlank{name.ifBlank{mapPoint}} else name.ifBlank{mapPoint}
   scope.launch{
    try{
     saved=withContext(Dispatchers.IO){store.savedPlaces.put(if(mode=="new") null else mode,label,point)}
     saveMode=null;query="";favoriteName=""
    }catch(e:CancellationException){throw e}
    catch(_:Exception){saveError=true}
    finally{saving=false}
   }
  }
 }
 fun delete(id:String){
  if(!saving&&savedLoaded){
   saving=true;saveError=false
   scope.launch{
    try{saved=withContext(Dispatchers.IO){store.savedPlaces.remove(id)}}
    catch(e:CancellationException){throw e}
    catch(_:Exception){saveError=true}
    finally{saving=false}
   }
  }
 }
 fun editSlot(id:String){saveMode=id;query="";filter=DestinationFilter.ALL;favoriteName=if(id=="home"||id=="work"||id=="new")"" else saved.firstOrNull{it.id==id}?.label.orEmpty()}
 fun currentPoint():RoutePoint?=fix?.let{RoutePresentation.freshPoint(RoutePoint(it.latitude,it.longitude),(SystemClock.elapsedRealtimeNanos()-it.elapsedRealtimeNanos)/1_000_000L,if(it.hasAccuracy())it.accuracy else Float.NaN,gpsEnabled)}
 // A GPS fix can expire even if no newer callback arrives.
 var gpsReady by remember{mutableStateOf(false)}
 LaunchedEffect(fix,gpsEnabled){
  gpsReady=currentPoint()!=null
  if(gpsReady&&fix!=null){
   delay((10_001L-(SystemClock.elapsedRealtimeNanos()-fix.elapsedRealtimeNanos)/1_000_000L).coerceIn(0L,10_001L))
   gpsReady=false
  }
 }
 Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(5.dp)){
  if(!dialog){
   Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp).clickable(enabled=!state.busy){openSearch()}){
    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
     Icon(painterResource(R.drawable.ic_search_destination),contentDescription=null,tint=MaterialTheme.colorScheme.primary)
     Text(stringResource(R.string.route_smart_title),style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
    }
   }
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
    for((id,title,icon) in listOf(Triple("home",homeLabel,R.drawable.ic_place_home),Triple("work",workLabel,R.drawable.ic_place_work),Triple("favorites",stringResource(R.string.route_home_favorites),R.drawable.ic_place_star),Triple("fuel",stringResource(R.string.route_quick_fuel),R.drawable.ic_search_fuel))){
     Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.weight(1f).heightIn(min=56.dp).clickable(enabled=!state.busy&&(id=="favorites"||id=="fuel"||savedLoaded)){
      val place=saved.firstOrNull{it.id==id}
      if((id=="home"||id=="work")&&place!=null){
       state.destination=place.point;state.destinationName=title+" · "+place.label;state.route=null;state.failure=null
       onExpandSearch()
      }else openSearch(id)
     }){
      Column(Modifier.fillMaxWidth().padding(vertical=6.dp,horizontal=2.dp),horizontalAlignment=Alignment.CenterHorizontally){
       Icon(painterResource(icon),contentDescription=null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(22.dp))
       Text(title,style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
      }
     }
    }
   }
   mapContent(Modifier.weight(1f).fillMaxWidth())
  if(state.destination!=null){
   Text(state.destinationName.ifBlank{mapPoint},style=MaterialTheme.typography.titleSmall)
   state.route?.let{r->
    Text(stringResource(R.string.route_distance,r.metres/1000.0),style=MaterialTheme.typography.bodyMedium)
    if(r.seconds>0){
     val minutes=(r.seconds+59)/60
     Text(if(minutes>=60)stringResource(R.string.route_duration_hours,minutes/60,minutes%60)else stringResource(R.string.route_duration,minutes),style=MaterialTheme.typography.labelSmall)
    }
   }
  }
  state.failure?.let{failure->Text(stringResource(routeFailureText(failure)),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)}
  if(state.busy){LinearProgressIndicator(Modifier.fillMaxWidth());Text(stringResource(R.string.route_calculating),style=MaterialTheme.typography.labelSmall)}
  if(state.destination!=null)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
   if(state.destination!=null){
    Button(onClick={
     val start=currentPoint();val end=state.destination
     if(start!=null&&end!=null&&!state.busy){
      state.busy=true;state.failure=null;state.route=null
      scope.launch{
       try {
        val result=withContext(Dispatchers.Default){store.route(start,end)}
        if(result.preview!=null)onOverview()
        state.route=result.preview;state.failure=result.failure
       }finally{state.busy=false}
      }
     }
    },enabled=!state.busy&&gpsReady,modifier=Modifier.weight(1f)){Text(stringResource(R.string.route_calculate))}
    TextButton(onClick={state.clear()},enabled=!state.busy){Text(stringResource(R.string.route_clear))}
   }
  }
  if(state.route!=null)OutlinedButton(onClick=onOverview,enabled=!state.busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.route_overview))}
  if(state.destination!=null&&!gpsReady)Text(stringResource(R.string.route_wait_gps),style=MaterialTheme.typography.labelSmall)
  if(state.destination!=null)Text(stringResource(R.string.route_preview_only),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  }else{
   Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
    IconButton(onClick={if(saveMode!=null){saveMode=null;query=""}else closeSearch()},enabled=!saving){Icon(painterResource(R.drawable.ic_search_back),contentDescription=stringResource(android.R.string.cancel))}
    OutlinedTextField(value=query,onValueChange={query=it.take(120)},singleLine=true,label={Text(stringResource(R.string.route_search_field))},modifier=Modifier.weight(1f).focusRequester(requester),shape=androidx.compose.foundation.shape.RoundedCornerShape(24.dp),keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={focus.clearFocus();keyboard?.hide()}),enabled=!saving,trailingIcon={if(query.isNotEmpty())IconButton(onClick={query=""},enabled=!saving){Icon(painterResource(R.drawable.ic_search_clear),contentDescription=stringResource(R.string.route_clear_query))}})
   }
   val categories=listOf(DestinationFilter.ALL to R.string.route_filter_all,DestinationFilter.CITIES to R.string.route_filter_cities,DestinationFilter.ADDRESSES to R.string.route_filter_addresses,DestinationFilter.PLACES to R.string.route_filter_places)
   if(query.isNotBlank())BoxWithConstraints(Modifier.fillMaxWidth()){
    val groups=if(maxWidth<400.dp)categories.chunked(2)else listOf(categories)
    Column(verticalArrangement=Arrangement.spacedBy(0.dp)){
     groups.forEach{group->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
      group.forEach{(category,label)->FilterChip(selected=filter==category,onClick={filter=category;focus.clearFocus();keyboard?.hide()},label={Text(stringResource(label),maxLines=1)},enabled=!saving,modifier=Modifier.weight(1f))}
     }}
    }
   }
   if(searching||saving)LinearProgressIndicator(Modifier.fillMaxWidth())
   val scroll=rememberScrollState()
   LaunchedEffect(query,filter){scroll.scrollTo(0)}
   Column(Modifier.weight(1f).verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(4.dp)){

   if(saveMode!=null){
    val title=when(saveMode){"home"->homeLabel;"work"->workLabel;"new"->addLabel;else->saved.firstOrNull{it.id==saveMode}?.label?:addLabel}
    Text(stringResource(R.string.route_saved_select,title),style=MaterialTheme.typography.titleSmall)
    FilledTonalButton(onClick={currentPoint()?.let{pendingGps=it}},enabled=gpsReady&&!saving&&savedLoaded,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text(stringResource(R.string.route_saved_current))}
    if(!gpsReady)Text(stringResource(R.string.route_wait_gps),style=MaterialTheme.typography.bodySmall)
    if(saveMode!="home"&&saveMode!="work")OutlinedTextField(value=favoriteName,onValueChange={favoriteName=it.take(80)},label={Text(stringResource(R.string.route_saved_name))},singleLine=true,modifier=Modifier.fillMaxWidth())
   }

   if(detailCountries.isEmpty())Text(stringResource(R.string.route_search_hint),style=MaterialTheme.typography.bodySmall)
   else if("IT-NORTH" in detailCountries && "IT" !in detailCountries)Text(stringResource(R.string.route_north_coverage),style=MaterialTheme.typography.labelSmall)
   if(matches.any{it.distanceMetres!=null})Text(stringResource(R.string.route_air_distance_hint),style=MaterialTheme.typography.labelSmall)
   if(saveError)Text(stringResource(R.string.route_saved_error),color=MaterialTheme.colorScheme.error)
   if(query.isBlank()&&saveMode==null){
    if("IT" in detailCountries||"IT-NORTH" in detailCountries)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
     for((label,value) in listOf(R.string.route_quick_fuel to "distributore",R.string.route_quick_parking to "parcheggio",R.string.route_quick_market to "supermercato")){
      TextButton(onClick={query=value;filter=DestinationFilter.PLACES;focus.clearFocus();keyboard?.hide()},modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=2.dp)){Text(stringResource(label),maxLines=1,overflow=TextOverflow.Ellipsis)}
     }
    }
    Text(stringResource(R.string.route_saved_title),style=MaterialTheme.typography.titleSmall)
    for((id,title) in listOf("home" to homeLabel,"work" to workLabel)){
     val existing=saved.firstOrNull{it.id==id}
     SavedPlaceRow(title,existing?.label?:notSet,if(id=="home")R.drawable.ic_place_home else R.drawable.ic_place_work,enabled=savedLoaded&&!saving,onChoose={if(existing==null)editSlot(id)else choose(existing.point,title+" · "+existing.label)},onEdit=existing?.let { { editSlot(id) } },onDelete=existing?.let { { pendingDelete=id to title } })
    }
    for(place in saved.filter{it.id!="home"&&it.id!="work"}){
     SavedPlaceRow(place.label,null,R.drawable.ic_place_star,savedLoaded&&!saving,{choose(place.point,place.label)},{editSlot(place.id)},{pendingDelete=place.id to place.label})
    }
    OutlinedButton(onClick={editSlot("new")},enabled=savedLoaded&&!saving,modifier=Modifier.fillMaxWidth()){Text(addLabel)}
   }
   if(query.isBlank())OutlinedButton(onClick={(center?:state.searchCenter)?.let{choose(it,mapPoint)}},enabled=(center?:state.searchCenter)?.valid()==true&&!saving,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.route_use_center))}
   if(query.trim().length>=2&&!searching&&matches.isEmpty()){
    Text(stringResource(if(searchFailed)R.string.route_search_error else if(detailCountries.isEmpty())R.string.route_search_pack_needed else R.string.route_no_places))
   }
   matches.forEach{place->
    val type=when(place.kind){"PPLC"->stringResource(R.string.route_place_capital);"ADM3","PPLA3"->stringResource(R.string.route_place_municipality);"ADDRESS"->stringResource(R.string.route_place_address);"STREET"->stringResource(R.string.route_place_street);"POI"->stringResource(R.string.route_place_poi);else->stringResource(R.string.route_place_locality)}
    Row(Modifier.fillMaxWidth().heightIn(min=68.dp).clickable(enabled=!saving){choose(place.point,place.name+" · "+place.context)}.padding(vertical=8.dp,horizontal=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
     Column(Modifier.widthIn(min=64.dp),horizontalAlignment=Alignment.CenterHorizontally){
      Icon(painterResource(R.drawable.ic_search_pin),contentDescription=null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(24.dp))
      place.distanceMetres?.let{d->Text(if(d<1000)stringResource(R.string.route_air_metres,d)else stringResource(R.string.route_air_km,d/1000.0),style=MaterialTheme.typography.labelSmall)}
     }
     Column(Modifier.weight(1f)){
      Text(place.name,style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.onSurface,maxLines=2,overflow=TextOverflow.Ellipsis)
      Text(resultContext(place.context,place.kind,type),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
     }
    }
    HorizontalDivider()
   }
   Text(stringResource(R.string.route_select_stopped),style=MaterialTheme.typography.labelSmall)
   }
  }
 }
 if(dialog&&pendingGps!=null){
  AlertDialog(onDismissRequest={pendingGps=null},title={Text(stringResource(R.string.route_saved_current))},text={Text(stringResource(R.string.route_saved_current_confirm))},confirmButton={TextButton(onClick={
   val point=pendingGps;pendingGps=null
   if(point!=null&&saveMode!=null)choose(point,gpsPoint)
  }){Text(stringResource(R.string.route_saved_confirm))}},dismissButton={TextButton(onClick={pendingGps=null}){Text(stringResource(android.R.string.cancel))}})
 }else if(dialog&&pendingDelete!=null){
  val entry=pendingDelete
  AlertDialog(onDismissRequest={pendingDelete=null},title={Text(stringResource(R.string.route_saved_delete))},text={Text(stringResource(R.string.route_saved_delete_confirm,entry?.second.orEmpty()))},confirmButton={TextButton(onClick={pendingDelete=null;entry?.let{delete(it.first)}}){Text(stringResource(R.string.route_saved_delete))}},dismissButton={TextButton(onClick={pendingDelete=null}){Text(stringResource(android.R.string.cancel))}})
 }
}

@Composable private fun resultContext(context:String,kind:String,type:String):String{
 if(kind!="POI")return listOf(context,type).filter{it.isNotBlank()}.joinToString(" · ")
 val raw=context.removeSuffix(" · IT").removeSuffix(" · MA")
 val parts=raw.split(", ").filter{it.isNotBlank()}
 val key=parts.lastOrNull().orEmpty()
 val category=when(key){
  "post office"->stringResource(R.string.route_category_post)
  "supermarket"->stringResource(R.string.route_category_market)
  "fuel"->stringResource(R.string.route_category_fuel)
  "parking"->stringResource(R.string.route_category_parking)
  "pharmacy"->stringResource(R.string.route_category_pharmacy)
  "company"->stringResource(R.string.route_category_company)
  "restaurant"->stringResource(R.string.route_category_restaurant)
  "car repair"->stringResource(R.string.route_category_repair)
  else->null
 }
 return if(category!=null) (parts.dropLast(1)+category).joinToString(" · ") else listOf(raw,type).filter{it.isNotBlank()}.joinToString(" · ")
}

@Composable private fun SavedPlaceRow(title:String,subtitle:String?,iconId:Int,enabled:Boolean,onChoose:()->Unit,onEdit:(()->Unit)?,onDelete:(()->Unit)?){
 var menu by remember{mutableStateOf(false)}
 Card(modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant)){
  Row(Modifier.fillMaxWidth().padding(4.dp),verticalAlignment=Alignment.CenterVertically){
   TextButton(onClick=onChoose,enabled=enabled,modifier=Modifier.weight(1f).heightIn(min=56.dp),contentPadding=PaddingValues(8.dp)){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
     Icon(painterResource(iconId),contentDescription=null,modifier=Modifier.size(24.dp))
     Column(Modifier.weight(1f)){
      Text(title,style=MaterialTheme.typography.titleMedium)
      if(subtitle!=null)Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
     }
    }
   }
   if(onEdit!=null||onDelete!=null)Box{
    IconButton(onClick={menu=true},enabled=enabled){Icon(painterResource(R.drawable.ic_place_more),contentDescription=stringResource(R.string.route_saved_manage,title))}
    DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
     if(onEdit!=null)DropdownMenuItem(text={Text(stringResource(R.string.edit))},onClick={menu=false;onEdit()})
     if(onDelete!=null)DropdownMenuItem(text={Text(stringResource(R.string.route_saved_delete),color=MaterialTheme.colorScheme.error)},onClick={menu=false;onDelete()})
    }
   }
  }
 }
}

private fun routeFailureText(failure:RouteFailure):Int=when(failure){
 RouteFailure.INVALID_POINTS->R.string.route_err_points
 RouteFailure.MISSING_SEGMENT->R.string.route_err_missing
 RouteFailure.INCOMPATIBLE_SEGMENT->R.string.route_err_version
 RouteFailure.CORRUPT_SEGMENT->R.string.route_err_corrupt
 RouteFailure.NO_ROAD->R.string.route_err_road
 RouteFailure.NO_ROUTE->R.string.route_err_no_route
 RouteFailure.TIMEOUT->R.string.route_err_timeout
 RouteFailure.MEMORY->R.string.route_err_memory
 RouteFailure.ENGINE->R.string.route_err_engine
}
