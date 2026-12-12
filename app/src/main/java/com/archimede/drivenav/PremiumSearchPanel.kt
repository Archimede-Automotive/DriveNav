package com.archimede.drivenav

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class QuickCategory(val label:String,val query:String,val icon:Int)
private val categories=listOf(
 QuickCategory("Distributori","distributori",R.drawable.ic_find_fuel),
 QuickCategory("Parcheggi","parcheggi",R.drawable.ic_find_parking),
 QuickCategory("Ristoranti","ristoranti",R.drawable.ic_find_food),
 QuickCategory("Supermercati","supermercati",R.drawable.ic_find_market)
)

@OptIn(ExperimentalMaterial3Api::class,androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable internal fun PremiumSearchPanel(
 store:LibraryStore,tree:android.net.Uri,modifier:Modifier,origin:RoutePoint?,initial:String,
 onClose:()->Unit,onSelect:(CityResult)->Unit
){
 val context=LocalContext.current
 val keyboard=LocalSoftwareKeyboardController.current
 val focus=LocalFocusManager.current
 val requester=remember{FocusRequester()}
 val scope=rememberCoroutineScope()
 val index=remember(tree){NorthSearchIndex(context,store,tree)}
 val shelf=remember(context){DestinationShelf(context)}
 var shelfRevision by remember{mutableIntStateOf(0)}
 val home=remember(shelfRevision){shelf.saved("home")}
 val work=remember(shelfRevision){shelf.saved("work")}
 val historyEnabled=remember(shelfRevision){shelf.enabled()}
 val recent=remember(shelfRevision){shelf.recent()}
 var query by rememberSaveable{mutableStateOf(initial)}
 var expanded by rememberSaveable{mutableStateOf(initial.isNotBlank())}
 var editingSlot by rememberSaveable{mutableStateOf<String?>(null)}
 var slotDialog by remember{mutableStateOf<String?>(null)}
 var category by remember{mutableStateOf<QuickCategory?>(null)}
 var categoryOrigin by remember{mutableStateOf<RoutePoint?>(null)}
 val normalOrigin=remember{origin}
 var results by remember{mutableStateOf<List<CityResult>>(emptyList())}
 var busy by remember{mutableStateOf(false)}
 var error by remember{mutableStateOf<String?>(null)}
 var notice by remember{mutableStateOf<String?>(null)}
 var submitted by remember{mutableIntStateOf(0)}
 var indexReady by remember(tree){mutableStateOf(index.ready())}
 var preparing by remember{mutableStateOf(false)}
 var prepProgress by remember{mutableFloatStateOf(0f)}
 var prepError by remember{mutableStateOf<String?>(null)}
 var prepJob by remember{mutableStateOf<Job?>(null)}
 var resolved by remember{mutableStateOf<DestinationInput?>(null)}
 var resolving by remember{mutableStateOf(false)}
 var resolveJob by remember{mutableStateOf<Job?>(null)}
 var linkError by remember{mutableStateOf<String?>(null)}
 var consent by remember{mutableStateOf(DestinationParser.parse(initial) is DestinationInput.ShortLink)}
 var voiceConsent by remember{mutableStateOf(false)}
 var placeReference by remember{mutableStateOf<GooglePlaceReference?>(null)}
 var showPlacePage by remember{mutableStateOf(false)}
 val q=query.trim()
 val parsed=remember(q,resolved){resolved?:DestinationParser.parse(q)}
 fun clearFocus(){keyboard?.hide();focus.clearFocus()}
 fun updateQuery(value:String){
  resolveJob?.cancel();resolving=false;resolved=null;linkError=null;notice=null;category=null;categoryOrigin=null;placeReference=null;showPlacePage=false
  query=value.take(4096);results=emptyList();error=null;expanded=true
 }
 fun close(){clearFocus();onClose()}
 fun pick(item:CityResult){
  clearFocus()
  val slot=editingSlot
  if(slot!=null){
   shelf.save(slot,item);shelfRevision++;editingSlot=null;updateQuery("");expanded=false
   notice=if(slot=="home")"Casa salvata sul dispositivo" else "Lavoro salvato sul dispositivo"
  }else{
   shelf.remember(item);onSelect(item)
  }
 }
 fun assign(slot:String){editingSlot=slot;updateQuery("");requester.requestFocus();keyboard?.show()}
 fun paste(){
  val clipboard=context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
  val value=runCatching{clipboard?.primaryClip?.takeIf{it.itemCount==1}?.getItemAt(0)?.text?.toString()}.getOrNull()
  if(value.isNullOrBlank())notice="Nessun testo copiato. Copia un indirizzo, link o coordinate." else updateQuery(value)
 }
 LaunchedEffect(tree,q,submitted,indexReady,category,categoryOrigin,parsed){
  results=emptyList();error=null;busy=false
  if(q.length<2)return@LaunchedEffect
  when(parsed){
   is DestinationInput.Point->{results=listOf(parsed.result());return@LaunchedEffect}
   is DestinationInput.ShortLink->return@LaunchedEffect
   DestinationInput.Unsupported->{error="Destinazione non identificabile. Incolla coordinate o cerca il nome del luogo.";return@LaunchedEffect}
   is DestinationInput.Name->{
    val term=parsed.text
    if(term.length<2)return@LaunchedEffect
    busy=true
    try{
     delay(220)
     val mode=if(category==null)SearchFilter.ALL else SearchFilter.PLACES
     val nearbyOrigin=categoryOrigin
     val found=withContext(Dispatchers.IO){
      val address=if(mode==SearchFilter.ALL)ItalianAddressQuery.parse(term) else null
      if(address!=null){
       val cities=CityCatalog(context,store,tree).search(address.locality)
       val anchors=cities.filter{SearchPolicy.normalize(it.name)==SearchPolicy.normalize(address.locality)}.distinctBy{it.lat to it.lon}
       val anchor=anchors.singleOrNull()?.let{RoutePoint(it.lat,it.lon)}
       if(indexReady)index.searchAddress(address,anchor) else emptyList()
      }else{
       val cities=if(mode==SearchFilter.ALL)CityCatalog(context,store,tree).search(term) else emptyList()
       val details=if(indexReady)index.search(term,nearbyOrigin?:normalOrigin,mode) else emptyList()
       val local=nearbyOrigin?.let{center->details.filter{ArrivalPolicy.distance(center,RoutePoint(it.lat,it.lon))<=50_000.0}.sortedBy{ArrivalPolicy.distance(center,RoutePoint(it.lat,it.lon))}}?:details
       SearchPolicy.merge(cities,local,term)
      }
     }
     results=found
     if(found.isEmpty())error=if(category!=null)"Nessun risultato disponibile entro 50 km nei dati offline." else if(indexReady&&ItalianAddressQuery.parse(term)!=null)"Civico o via non trovati nei dati offline. Prova il nome della via e la località, oppure incolla le coordinate." else if(indexReady)"Nessun risultato trovato" else "Nessuna località trovata. Attiva la ricerca avanzata per vie e attività."
    }catch(e:CancellationException){throw e}
     catch(_:Exception){error="Catalogo non disponibile. Controlla la libreria nelle impostazioni."}
    finally{busy=false}
   }
  }
 }
 if(consent)AlertDialog(
  onDismissRequest={consent=false},title={Text("Aprire il link di Google Maps?")},
  text={Text("Solo per questo collegamento DriveNav contatterà Google tramite HTTPS. Google riceverà il link e il tuo indirizzo IP. La posizione GPS e la navigazione non saranno trasmesse.")},
  confirmButton={TextButton(onClick={
   consent=false;val short=parsed as? DestinationInput.ShortLink
   if(short!=null){
    clearFocus();resolving=true;linkError=null
    resolveJob=scope.launch{
     try{
      val result=withContext(Dispatchers.IO){MapsLinkResolver.resolve(short.url)}
      when(result){
       is MapsResolution.Found->{resolved=result.destination;if(result.destination is DestinationInput.Name)notice="Google ha fornito un nome, non coordinate esatte. Verifica il risultato offline prima di partire."}
       is MapsResolution.Failure->linkError=result.reason
       is MapsResolution.NeedsPlacePage->{placeReference=result.reference;linkError="Google ha fornito un ID del luogo, ma non le coordinate. Completa l'identificazione."}
      }
     }catch(e:CancellationException){throw e}
      catch(_:java.net.UnknownHostException){linkError="Impossibile raggiungere Google. Controlla Internet e riprova."}
     catch(_:java.net.SocketTimeoutException){linkError="Google non ha risposto in tempo. Riprova."}
     catch(_:javax.net.ssl.SSLException){linkError="Connessione HTTPS non riuscita. Controlla data, ora e rete."}
     catch(_:Exception){linkError="Connessione a Google non riuscita. Usa il link completo o le coordinate."}
     finally{resolving=false}
    }
   }
  }){Text("Risolvi link")}},dismissButton={TextButton(onClick={consent=false}){Text("Annulla")}})
 if(showPlacePage)placeReference?.let{reference->
  GooglePlacePageDialog(reference,{point->
   showPlacePage=false;placeReference=null;linkError=null;resolved=point
  },{showPlacePage=false})
 }
 if(voiceConsent)AlertDialog(onDismissRequest={voiceConsent=false},title={Text("Ricerca vocale")},
  text={Text("La ricerca vocale sarà disponibile quando il motore locale sarà verificato. Nessun audio viene inviato a servizi esterni. Puoi digitare o incollare la destinazione.")},
  confirmButton={TextButton(onClick={voiceConsent=false}){Text("OK")}})
 slotDialog?.let{slot->
  AlertDialog(onDismissRequest={slotDialog=null},title={Text(if(slot=="home")"Gestisci Casa" else "Gestisci Lavoro")},
   text={Text("La destinazione è salvata soltanto su questo dispositivo.")},
   confirmButton={TextButton(onClick={slotDialog=null;assign(slot)}){Text("Modifica")}},
   dismissButton={TextButton(onClick={shelf.remove(slot);shelfRevision++;slotDialog=null}){Text("Rimuovi")}})
 }
 BoxWithConstraints(modifier){
  val wide=maxWidth>=560.dp&&maxWidth>maxHeight*1.25f
  val compact=maxHeight<280.dp
  val height by animateDpAsState(if(wide)maxHeight else maxHeight*(if(expanded)0.80f else 0.66f),label="searchPanelHeight")
  val panelWidth=if(wide)maxWidth*0.56f else maxWidth
  val shape=if(wide)RoundedCornerShape(topStart=24.dp,bottomStart=24.dp) else RoundedCornerShape(topStart=28.dp,topEnd=28.dp)
  Surface(
   modifier=Modifier.align(Alignment.BottomEnd).width(panelWidth).height(height),
   shape=shape,color=MaterialTheme.colorScheme.surface,shadowElevation=12.dp,
   border=BorderStroke(1.dp,MaterialTheme.colorScheme.onSurface.copy(alpha=0.12f))
  ){
   Column(Modifier.fillMaxSize().padding(horizontal=14.dp)){
    if(!wide&&!compact){
     var drag by remember{mutableFloatStateOf(0f)}
     Box(Modifier.fillMaxWidth().height(28.dp).pointerInput(expanded){
      detectVerticalDragGestures(onDragStart={drag=0f},onDragEnd={
       if(drag>70f){if(expanded)expanded=false else close()}else if(drag< -70f)expanded=true
      }){change,amount->change.consume();drag+=amount}
     }.clickable{expanded=!expanded},contentAlignment=Alignment.Center){
      Box(Modifier.width(38.dp).height(4.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha=0.35f)))
     }
    }
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){
     Box(Modifier.width(4.dp).height(26.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.primary))
     Spacer(Modifier.width(9.dp))
     Column(Modifier.weight(1f)){
      Text(when(editingSlot){"home"->"Imposta Casa";"work"->"Imposta Lavoro";else->"Dove vuoi andare?"},style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
     }
     IconButton(onClick={if(editingSlot!=null){editingSlot=null;updateQuery("")}else close()},modifier=Modifier.size(48.dp)){
      Icon(painterResource(R.drawable.ic_nav_close),contentDescription="Chiudi ricerca")
     }
    }
    OutlinedTextField(value=query,onValueChange={updateQuery(it)},singleLine=true,
     modifier=Modifier.fillMaxWidth().focusRequester(requester),
     placeholder={Text("Via, civico, città o luogo",maxLines=1,overflow=TextOverflow.Ellipsis)},
     shape=RoundedCornerShape(16.dp),
     leadingIcon={Icon(painterResource(R.drawable.ic_find_search),contentDescription=null)},
     trailingIcon={
      if(query.isNotBlank())IconButton(onClick={updateQuery("");requester.requestFocus()}){Icon(painterResource(R.drawable.ic_nav_close),contentDescription="Cancella testo")}
      else IconButton(onClick={voiceConsent=true}){Icon(painterResource(R.drawable.ic_find_mic),contentDescription="Ricerca vocale",tint=MaterialTheme.colorScheme.primary)}
     },
     keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={clearFocus();if(parsed is DestinationInput.ShortLink)consent=true else submitted++}))
    if(!compact){
     Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
      TextButton(onClick={paste()},modifier=Modifier.heightIn(min=48.dp)){
       Icon(painterResource(R.drawable.ic_find_paste),contentDescription=null,modifier=Modifier.size(18.dp))
       Spacer(Modifier.width(6.dp));Text("Incolla link / coordinate",maxLines=1,overflow=TextOverflow.Ellipsis)
      }
      Spacer(Modifier.weight(1f))
      Text(if(parsed is DestinationInput.ShortLink)"LINK · INTERNET" else "OFFLINE",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
     }
    }
    if(busy||resolving)LinearProgressIndicator(Modifier.fillMaxWidth())
    LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(top=4.dp,bottom=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
     notice?.let{item{Text(it,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)}}
     if(parsed is DestinationInput.ShortLink&&q.isNotBlank()){
      item{
       Text("Link Google Maps ricevuto",fontWeight=FontWeight.SemiBold)
       Text("Per identificare il luogo serve una breve connessione. L'itinerario rimane offline.",style=MaterialTheme.typography.bodySmall)
       Button(onClick={consent=true},enabled=!resolving,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text(if(resolving)"Risoluzione in corso…" else "Identifica destinazione")}
       linkError?.let{Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)}
       if(placeReference!=null)OutlinedButton(onClick={showPlacePage=true},modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text("Completa identificazione del luogo")}
      }
     }

     if(q.isBlank()&&editingSlot==null){
      item{
       Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        SavedTile("Casa",home,R.drawable.ic_find_home,Modifier.weight(1f),{if(home==null)assign("home")else pick(home)},{slotDialog="home"})
        SavedTile("Lavoro",work,R.drawable.ic_find_work,Modifier.weight(1f),{if(work==null)assign("work")else pick(work)},{slotDialog="work"})
       }
      }
      item{
       SectionLabel("NELLE VICINANZE")
       val enabled=indexReady&&origin!=null
       Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
        categories.forEach{quick->
         Surface(modifier=Modifier.weight(1f).heightIn(min=72.dp).clickable(enabled=enabled){
          clearFocus();updateQuery(quick.query);category=quick;categoryOrigin=origin
         },shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.primary.copy(alpha=if(enabled)0.09f else 0.035f)){
          Column(Modifier.padding(vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(5.dp)){
           Icon(painterResource(quick.icon),contentDescription=null,modifier=Modifier.size(25.dp),tint=if(enabled)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha=0.38f))
           Text(quick.label,style=MaterialTheme.typography.labelSmall,maxLines=2,overflow=TextOverflow.Ellipsis,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
          }
         }
        }
       }
       if(!enabled)Text(if(!indexReady)"Attiva la ricerca avanzata per le categorie." else "Posizione GPS necessaria per i luoghi vicini.",style=MaterialTheme.typography.bodySmall)
      }
      item{
       Row(verticalAlignment=Alignment.CenterVertically){
        SectionLabel("DESTINAZIONI RECENTI")
        Spacer(Modifier.weight(1f))
        if(historyEnabled)TextButton(onClick={shelf.clear();shelfRevision++},modifier=Modifier.heightIn(min=48.dp)){Text("Cancella")}
       }
       if(!historyEnabled){
        Text("Salva sul dispositivo solo le destinazioni selezionate.",style=MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick={shelf.setEnabled(true);shelfRevision++},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Attiva recenti")}
       }else{
        if(recent.isEmpty())Text("Nessuna destinazione recente",style=MaterialTheme.typography.bodySmall)
        TextButton(onClick={shelf.setEnabled(false);shelfRevision++},modifier=Modifier.heightIn(min=48.dp)){Text("Disattiva recenti")}
       }
      }
      items(recent){item->DestinationRow(item,item.context){pick(item)}}
     }
     if(editingSlot!=null&&q.isBlank())item{Text("Cerca l'indirizzo da salvare o incolla le coordinate.",style=MaterialTheme.typography.bodyMedium)}
     if(!indexReady){
      item{
       Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.primary.copy(alpha=0.06f)){
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
         Text("Città: tutta Italia · Vie e attività: Nord Italia",style=MaterialTheme.typography.bodySmall)
         if(preparing){
          LinearProgressIndicator(progress={prepProgress},modifier=Modifier.fillMaxWidth())
          TextButton(onClick={prepJob?.cancel()}){Text("Annulla preparazione")}
         }else OutlinedButton(onClick={
          clearFocus();preparing=true;prepError=null;prepProgress=0f
          prepJob=scope.launch{
           try{withContext(Dispatchers.IO){index.prepare{value->prepProgress=value}};indexReady=true}
           catch(e:CancellationException){throw e}
           catch(e:Exception){prepError=e.message?.takeIf{it.startsWith("Spazio")||it.startsWith("Indice")} ?: "Indice non compatibile o non leggibile. Verifica la libreria."}
           finally{preparing=false}
          }
         },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Attiva vie e attività · circa 980 MB")}
         prepError?.let{Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)}
        }
       }
      }
     }else if(q.isNotBlank())item{Text(if(category!=null)"Luoghi nei dati offline · entro 50 km" else "Città Italia · indirizzi e attività Nord Italia",style=MaterialTheme.typography.labelSmall)}
     if(parsed is DestinationInput.Name&&q.contains("https://",ignoreCase=true)&&results.isNotEmpty())item{Text("Verifica il luogo tra i risultati offline: il link non contiene coordinate certe.",style=MaterialTheme.typography.bodySmall)}
     if(!busy&&!preparing&&error!=null)item{Text(error.orEmpty(),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}
     items(results){item->
      val label=(when(item.kind){"ADDRESS"->"Indirizzo · ";"STREET"->"Via · ";"POI"->"Luogo · ";else->""})+
       if(results.count{it.name==item.name&&it.context==item.context}>1)CityDedup.label(item,results).removePrefix(item.name+" · ") else item.context
      DestinationRow(item,label){pick(item)}
     }
    }
   }
  }
 }
}

@Composable private fun SectionLabel(label:String){
 Text(label,style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.onSurface.copy(alpha=0.72f),modifier=Modifier.padding(vertical=7.dp))
}
@Composable private fun SavedTile(label:String,item:CityResult?,icon:Int,modifier:Modifier,onClick:()->Unit,onEdit:()->Unit){
 Surface(modifier=modifier,shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.primary.copy(alpha=0.075f)){
  Column(Modifier.fillMaxWidth()){
   Row(Modifier.fillMaxWidth().heightIn(min=62.dp).clickable(onClick=onClick).padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
    Icon(painterResource(icon),contentDescription=null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(25.dp))
    Column(Modifier.weight(1f)){
     Text(label,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.titleSmall)
     Text(item?.name?:"Imposta indirizzo",style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
   }
   if(item!=null)TextButton(onClick=onEdit,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Gestisci")}
  }
 }
}
@Composable private fun DestinationRow(item:CityResult,label:String,onClick:()->Unit){
 Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.onSurface.copy(alpha=0.045f)){
  Row(Modifier.fillMaxWidth().heightIn(min=64.dp).clickable(onClick=onClick).padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
   Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha=0.12f)),contentAlignment=Alignment.Center){
    Icon(painterResource(R.drawable.ic_find_pin),contentDescription=null,tint=MaterialTheme.colorScheme.primary)
   }
   Column(Modifier.weight(1f)){
    Text(item.name,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
    Text(label,style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis,color=MaterialTheme.colorScheme.onSurfaceVariant)
   }
   Icon(painterResource(R.drawable.ic_find_chevron),contentDescription=null,modifier=Modifier.size(20.dp))
  }
 }
}
