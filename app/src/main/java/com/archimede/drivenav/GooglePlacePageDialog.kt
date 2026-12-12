package com.archimede.drivenav

import android.net.Uri
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay

/** Visible, user-requested Google page expansion, never a hidden location scrape.
 * Only accept a URL containing an explicit pin and the same place identity.
 */
@Composable internal fun GooglePlacePageDialog(reference:GooglePlaceReference,onPoint:(DestinationInput.Point)->Unit,onClose:()->Unit){
 val context=LocalContext.current
 val latestPoint by rememberUpdatedState(onPoint)
 var error by remember(reference){mutableStateOf<String?>(null)}
 var finished by remember(reference){mutableStateOf(false)}
 var web by remember(reference){mutableStateOf<WebView?>(null)}
 fun inspect(url:String?){
  if(finished||url==null)return
  val p=DestinationParser.resolvedPlacePin(url,reference)?:return
  finished=true;latestPoint(p)
 }
 fun allowed(uri:Uri):Boolean{
  val host=uri.host?.lowercase(java.util.Locale.ROOT)?:return false
  if(uri.scheme!="https"||uri.userInfo!=null||(uri.port!=-1&&uri.port!=443))return false
  return host in setOf("www.google.com","google.com","maps.google.com","www.google.it","google.it","maps.google.it","consent.google.com","maps.gstatic.com","www.gstatic.com","fonts.gstatic.com","fonts.googleapis.com","maps.googleapis.com","www.googleusercontent.com","lh3.googleusercontent.com","streetviewpixels-pa.googleapis.com")
 }
 Dialog(onDismissRequest=onClose,properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
  Surface(modifier=Modifier.fillMaxWidth(.96f).fillMaxHeight(.88f)){
   Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
    Text("Identifica il punto di interesse",style=MaterialTheme.typography.titleLarge)
    Text("Google aprirà la pagina del luogo. DriveNav accetterà solo le coordinate esplicite del medesimo ID. Nessuna posizione GPS viene inviata.")
    AndroidView(modifier=Modifier.weight(1f).fillMaxWidth(),factory={
     WebView(context).apply{
      settings.javaScriptEnabled=true
      settings.domStorageEnabled=false
      settings.allowFileAccess=false
      settings.allowContentAccess=false
      settings.setGeolocationEnabled(false)
      settings.javaScriptCanOpenWindowsAutomatically=false
      settings.setSupportMultipleWindows(false)
      settings.mixedContentMode=android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
      android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this,false)
      webChromeClient=object:WebChromeClient(){
       override fun onPermissionRequest(request:PermissionRequest){request.deny()}
       override fun onGeolocationPermissionsShowPrompt(origin:String?,callback:android.webkit.GeolocationPermissions.Callback?){callback?.invoke(origin,false,false)}
      }
      webViewClient=object:WebViewClient(){
       override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean{
        if(!allowed(request.url))return true
        if(request.isForMainFrame)inspect(request.url.toString())
        return false
       }
       override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest):WebResourceResponse?{
        if(allowed(request.url))return null
        return WebResourceResponse("text/plain","UTF-8",java.io.ByteArrayInputStream(byteArrayOf()))
       }
       override fun doUpdateVisitedHistory(view:WebView,url:String?,isReload:Boolean){inspect(url)}
       override fun onPageFinished(view:WebView,url:String?){inspect(url)}
      }
      loadUrl(reference.url)
      web=this
     }
    })
    error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
    TextButton(onClick=onClose,modifier=Modifier.fillMaxWidth()){Text("Chiudi")}
   }
  }
 }
 LaunchedEffect(web){
  val view=web?:return@LaunchedEffect
  repeat(40){if(finished)return@LaunchedEffect;inspect(view.url);delay(500)}
  if(!finished)error="Google non ha esposto un punto verificabile. Apri il luogo in Maps e copia le coordinate."
 }
 DisposableEffect(reference){
  onDispose{web?.apply{stopLoading();webViewClient=WebViewClient();destroy()}}
 }
}
