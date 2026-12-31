# DriveNav ↔ DriveHome: mappa e guida in Home (protocollo 1)

DriveNav 0.3.36 (code 44) o successiva. Stato: compilato e coperto da test unitari; **non provato su dispositivo**.

## Scelta tecnica
| Soluzione | Esito | Motivo |
|---|---|---|
| AppWidget | scartata | RemoteViews non ospita MapView; solo immagini a bassa frequenza |
| SurfaceControlViewHost (API 30+) | non usata | l'input andrebbe al processo DriveNav; DriveHome ha minSdk 26 |
| **Servizio bound + Surface su display virtuale** | adottata | API 26+, mappe e motore restano in DriveNav, DriveHome gestisce tocco e grafica |
| Snapshot bitmap via IPC | scartata | costo CPU/memoria, non interattiva |

DriveHome passa la `Surface` di una `SurfaceView`; DriveNav vi disegna mappa, posizione, percorso e attribuzione OSM
tramite un `VirtualDisplay` privato e una `Presentation`. Dalla 0.3.37 l'attribuzione scompare dopo 5 s (ammesso dalle linee guida OSMF). Pannelli di manovra, ETA e stato li disegna DriveHome
con i dati ricevuti.

## Identità e sicurezza
- Servizio: `com.archimede.drivenav/.HomeLinkService`, action `com.archimede.drivenav.HOME_LINK`, esportato.
- DriveNav controlla **ogni messaggio**: `sendingUid` → package `com.archimede.drivehome` con unico certificato SHA-256
  `a75e87839f49a5def15ae0b6ead62c6c631bba1b4be4d084d48e4422f887ab24`.
- DriveHome, prima del bind, deve verificare DriveNav (pin già in `DriveUpdateInventory`):
  `fbdf6057fdf2f55bab8a8664bf565e2354168b7be6285c09512dc6b60c4adcc2`.
- Le build DriveHome firmate con un'altra chiave (debug locale, CI non firmata) ricevono `UNAUTHORIZED`.
- Sola lettura: nessun messaggio avvia, modifica o termina la navigazione. Nessuna rete, nessun dato salvato.

## Collegamento
```kotlin
val intent = Intent("com.archimede.drivenav.HOME_LINK")
    .setClassName("com.archimede.drivenav", "com.archimede.drivenav.HomeLinkService")
var flags = Context.BIND_AUTO_CREATE
if (Build.VERSION.SDK_INT >= 29) flags = flags or Context.BIND_INCLUDE_CAPABILITIES // posizione mentre la Home è visibile
bindService(intent, connection, flags)
```
`<queries><package android:name="com.archimede.drivenav"/></queries>` è già nel manifest DriveHome.
Si usa `android.os.Messenger` (nessun AIDL da copiare). Ogni messaggio del client deve avere `replyTo` = il proprio
Messenger di ricezione. I parametri stanno in `Message.data` (Bundle).

## Messaggi DriveHome → DriveNav
| what | Nome | Parametri |
|---|---|---|
| 1 | HELLO (primo) | `protocol:Int=1`, `theme:String` |
| 2 | ATTACH_SURFACE | `surface:Surface`, `width:Int`, `height:Int` (px), `densityDpi:Int`, `theme` opz. |
| 3 | DETACH_SURFACE | — |
| 4 | SET_THEME | `theme`: `day`, `night`, `auto` (= impostazione DriveNav) |
| 5 | SET_VISIBLE | `visible:Boolean` |
| 6 | GESTURE | `dx:Float`, `dy:Float` (px, spostamento del dito), `scale:Float` (fattore pinch, 1 = nessuno), `recenter:Boolean` |
| 7 | BYE | — |

Limiti superficie: lati 100–2048 px, area ≤ 2,5 Mpx, densità 80–640. Ridimensionamento: reinviare ATTACH_SURFACE.
Dopo un gesto la mappa torna a seguire la posizione dopo 10 s.

## Messaggi DriveNav → DriveHome
- **101 WELCOME**: `protocol`, `appVersion`, `intervalMs=1000`, `staleMs=3000`.
- **103 ERROR**: `code` = `UNAUTHORIZED`, `UNSUPPORTED_PROTOCOL`, `BAD_SURFACE`; `protocol`.
- **102 STATE** (circa ogni secondo, mentre visibile). Le chiavi opzionali **mancano** quando il dato non è affidabile.

| Chiave | Tipo | Note |
|---|---|---|
| `protocol`, `seq`, `atElapsedMs` | Int, Long, Long | `atElapsedMs` = `SystemClock.elapsedRealtime()` |
| `gps` | String | `OK`, `SEARCHING`, `PERMISSION` (manca a DriveNav), `DISABLED` |
| `nav` | String | `IDLE`, `NAVIGATING`, `REROUTING`, `OFF_ROUTE`, `VERIFYING`, `WAITING_GPS`, `ARRIVED` |
| `map` | String | `NO_SURFACE`, `LOADING`, `READY`, `NO_MAP`, `ERROR` |
| `dark` | Boolean | tema applicato alla mappa |
| `lat`, `lon`, `accuracyM` | Double, Double, Float | solo con `gps=OK` |
| `speedKmh`, `bearingDeg` | Int, Double | opzionali |
| `destination` | String | |
| `remainingM`, `remainingS`, `etaEpochMs` | Int, Int, Long | solo in guida agganciata |
| `maneuver` | String | `STRAIGHT, LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, SHARP_LEFT, SHARP_RIGHT, KEEP_LEFT, KEEP_RIGHT, EXIT_LEFT, EXIT_RIGHT, UTURN, ROUNDABOUT` |
| `instruction`, `maneuverM` | String, Int | testo italiano e distanza |
| `roundaboutExit`, `thenManeuver` | Int, String | opzionali |
| `street`, `nextStreet` | String | via attuale / via dopo la svolta; richiedono la mappa collegata e un nome certo |

Valori sconosciuti di `nav`, `gps`, `map`, `maneuver` vanno trattati come non disponibili. Nella versione 1 si possono solo aggiungere chiavi.

## Obblighi del client
1. **Dati obsoleti**: se `elapsedRealtime() - atElapsedMs > 3000`, o su `onServiceDisconnected`/`onBindingDied`/`onNullBinding`,
   nascondere manovra, ETA, velocità e posizione e mostrare «DriveNav non collegato». Mai mantenere l'ultimo valore.
2. **Riconnessione**: su `onBindingDied` fare `unbindService` e nuovo bind; dopo la riconnessione reinviare HELLO e ATTACH_SURFACE.
3. **Ciclo di vita**: `onStop` → SET_VISIBLE false; `onStart` → true; `surfaceDestroyed` → DETACH_SURFACE; `onDestroy` → BYE + unbind.
4. **Tocco**: la SurfaceView resta sotto la finestra (non usare `setZOrderOnTop`); DriveHome intercetta il tocco.
   Tap → `packageManager.getLaunchIntentForPackage("com.archimede.drivenav")` (schermo intero, guida in corso conservata).
   Trascinamento/pinch → GESTURE.
5. **Permessi**: DriveNav deve aver già ricevuto la posizione precisa e avere le mappe installate (aprirla una volta).

## Scheletro client
```kotlin
val incoming = Messenger(object : Handler(Looper.getMainLooper()) {
    override fun handleMessage(m: Message) { when (m.what) { 101 -> onWelcome(m.data); 102 -> onState(m.data); 103 -> onError(m.data) } }
})
fun send(service: Messenger, what: Int, data: Bundle = Bundle()) {
    runCatching { service.send(Message.obtain(null, what).also { it.data = data; it.replyTo = incoming }) }
}
// onServiceConnected: val s = Messenger(binder)
send(s, 1, bundleOf("protocol" to 1, "theme" to "night"))
send(s, 2, bundleOf("surface" to holder.surface, "width" to w, "height" to h,
                    "densityDpi" to resources.displayMetrics.densityDpi))
```
(`bundleOf` richiede `androidx.core`; in alternativa usare `Bundle().apply { putParcelable(...) }`.)

## Prestazioni (0.3.38, candidato)
STATE resta a 1 s (stesso protocollo). La mappa si ridisegna solo se posizione, direzione, zoom, percorso o tema cambiano
davvero (da fermi ignorate variazioni GPS sotto 6 m), con un fotogramma per cambio e massimo 20 fps. I nomi delle vie
si rileggono solo dopo spostamento, svolta o nuova manovra. Il client non deve reinviare ATTACH_SURFACE se la superficie
non cambia, perché ogni invio ricrea la mappa.

## Da verificare sul NWD G5
Rendering MapLibre sul display virtuale; aggiornamento GPS con solo la Home visibile; consumo CPU/RAM
(una seconda MapView esiste solo con la Home collegata); cambio tema; ricalcolo; chiusura forzata di DriveNav.
