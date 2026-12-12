# DriveNav — Sport Edition / Fiesta Night

Navigatore offline Android di Archimede Projects.

## Download

Versione 0.3.11 — Smooth Navigation & Voice Guidance (build e collaudo da verificare): [Android CI](https://github.com/Archimede-Automotive/DriveNav/actions/workflows/android.yml). Le APK firmate vengono pubblicate automaticamente nelle Releases dopo i controlli CI; collaudo su dispositivo ancora necessario.

- [DriveNav 0.3.3 — ultima versione collaudata parzialmente](https://github.com/Archimede-Automotive/DriveNav/releases/tag/v0.3.3)

- [Scarica DriveNav 0.2.1 — APK firmata](https://github.com/Archimede-Automotive/DriveNav/releases/tag/v0.2.1) (mappa con copia locale e dedup verificati)
- [Scarica DriveNav 0.2.0 — APK firmata](https://github.com/Archimede-Automotive/DriveNav/releases/download/v0.2.0/DriveNav-0.2.0-test.apk) (mappa non riuscita nel test dispositivo)
- [Scarica DriveNav 0.1.0 — APK firmata](https://github.com/Archimede-Automotive/DriveNav/releases/download/v0.1.0/DriveNav-0.1.0-test.apk)
- [Template vuoto DriveNav (ZIP)](https://github.com/Archimede-Automotive/DriveNav/releases/download/v0.1.0/DriveNav-data-template.zip)
- [Tutte le release](https://github.com/Archimede-Automotive/DriveNav/releases)
- [Guida italiana ai dati cartografici](data-template/DriveNav/README.md)

## Libreria Italia già popolata (download consigliato)

- **[Cartella dati DriveNav su Google Drive](https://drive.google.com/drive/folders/1ZOzaN-X8JrTvQbY4Mst7eUGqNXuJbR16)** — cartella privata, appena creata; archivi non ancora caricati.

La libreria Italia è stata generata e verificata: [release dati](https://github.com/Archimede-Automotive/DriveNav/releases/tag/data-IT-47306287174). I due ZIP sono disponibili come alternativa permanente. La pipeline esistente pubblica gli archivi intermedi nelle [Releases di DriveNav](https://github.com/Archimede-Automotive/DriveNav/releases) con titolo "DriveNav Italia — libreria cartografica". La destinazione scelta per la distribuzione è Google Drive, dopo verifica e trasferimento dei dati. Estrarre tutti gli ZIP del pacchetto nella medesima directory, senza creare cartelle DriveNav duplicate. Non servono download manuali dai fornitori. Il template vuoto resta solo un'alternativa.

Contenuto previsto: mappa PMTiles Italia, nove segmenti RD5, catalogo GeoNames IT.zip e SQLite, indice nuovo Nord Italia con sorgente testuale, metadati e licenze. Voci non disponibili. Il database Nord rigenerato non è il precedente pacchetto v2 autenticato e non è ancora autorizzato per l'uso da Android. La 0.1.0 riconosce i file ma non naviga.

## Collegare la cartella

1. Scaricare lo ZIP della libreria cartografica ed estrarlo in Download, ottenendo Download/DriveNav con maps, routing, cities, search, voices e metadata.
2. Aprire DriveNav e premere **Seleziona cartella**.
3. Scegliere la sottocartella DriveNav (non la radice Download), premere **Utilizza questa cartella** e confermare.
4. Controllare le sei sottocartelle, quindi aggiungere i dati secondo il README della libreria.
5. Premere **Aggiorna libreria** dopo aver aggiunto file. Chiudere e riaprire l'app per verificare la persistenza del percorso.

La versione 0.1.0 rileva cartelle e file candidati per nome ed estensione; non verifica ancora integrità o compatibilità e non attiva mappe, GPS o routing. Nessuna mappa pesante è inclusa nello ZIP. Nuove funzionalità di navigazione sospese. La baseline originale verificata è in `baseline/DriveHome/`.

## Documentazione

- [PROJECT_CONTEXT.md](PROJECT_CONTEXT.md)
- [ROADMAP.md](ROADMAP.md)
- [Architettura](docs/architecture.md)

## Libreria gestita (0.2.4)
Impostazioni > Installa libreria esistente (riutilizza copia mappa quando possibile) oppure Importa ZIP da Drive o file. Richiede ZIP unico con directory DriveNav/ e manifest. I due ZIP separati di GitHub vanno prima estratti nella stessa cartella, quindi importati come libreria esistente. Google Drive deve contenere il pacchetto, e il provider Android può usare spazio temporaneo. Dopo verifica offline e backup, la cartella sorgente può essere rimossa manualmente. Nessuna eliminazione automatica, APK separata.

## Pubblicazione APK di test
Le versioni autorizzate su main vengono pubblicate automaticamente dopo CI e verifica della firma permanente. [Releases](https://github.com/Archimede-Automotive/DriveNav/releases). Le precedenti versioni restano disponibili. 0.3.8 aggiunge sommario, timer fluido e rilevamento arrivo; validazione su strada ancora necessaria.

0.3.9: tema solare, controlli contestuali e ricerca avanzata Nord Italia. Attivazione indice in ricerca, circa 980 MB locali, nessun download.

0.3.10: correzione indice Nord Italia del pacchetto data-IT-47306287174; aggiornare APK e ripetere Attiva vie e attività, senza riscaricare le mappe.


## 0.3.11 — Smooth Navigation & Voice Guidance (06/12/2026)
- Diagnosi: marker interpolato sulla corda GPS mentre linea residua aggiornata per fix in effetto separato. Geometria a metri cumulativi, marker e camera lungo polilinea, trim nello stesso frame, segmento iniziale dinamico e suffisso aggiornato solo al cambio segmento. Match conservativo con finestra in funzione tempo/velocità, tolleranza ridotta, nessun progresso aggiuntivo fuori percorso; resta proiezione sulla rotta, non map matching sull'intera rete. Nessuna estrapolazione.
- Rotatorie: numero solo dall'hint BRouter, fallback su link esplicitamente marcati quando manca hint numerico; nessuna uscita inventata. Pittogramma con numero centrale, orientamento geometrico quando disponibile; correttezza su strada e qualità visiva da collaudare. Nessun cambio motore.
- Voce italiana locale TTS già installata, preavviso e istruzione vicina in funzione velocità, deduplica per manovra, seconda istruzione ravvicinata, ricalcolo e arrivo; AudioFocus transient may duck, rilascio su completamento/errore/timeout/lifecycle. Impostazioni mute guida, volume e prova; promemoria partenza indipendente. Nessun download automatico o modifica volume di sistema. Nomi stradali non ancora esposti dal dataset/motore: non inventati. Test automatici aggiunti, CI e collaudo fisico da verificare. Preservati dialogo fine 5s, tema, comandi contestuali, ricerca, firma, dati, filtri e DriveHome. Roadmap limiti/corsie/pedaggi/ZTL/preferiti/background/cartografia nazionale aperta.


## 0.3.12 — Highway Guidance & Fast Re-routing (06/12/2026)
- Utente autorizza dopo collaudo: 117 km/h, marker presente, linea blu residua dietro, nessuna stima, messaggio GPS; non prova causa unica. Nuovo stato VERIFYING distinto da assenza GPS preciso, ricerca segmento mediante cumulativa binaria, peso continuità ridotto e bearing più rigoroso; visualAlong inizializzato dal progresso già validato quando cambia rotta. Conferma deviazione netta >=3 fix e >=2,5s solo se accuratezza <=12m, velocità verificata >=70 km/h, bearing affidabile e nessuna geometria vicina entro 55m nella finestra; altrimenti conservata conferma >=5s. Ricalcolo seriale, timeout 30s motore invariato, retry 10s dopo conclusione; nuova rotta convalidata su fix recente (<=3s, differenza ultimo fix <=1,5s), mantenere precedente se non agganciata, annullare ricalcolo se percorso originale recuperato. Nessun tempo reale misurato e nessuna garanzia di recupero universale.
- Limiti: adapter per MessageData.wayKeyValues per ogni link, prevalenza direzionale secondo reversedirection, nessuna deduzione da velocità di routing o categoria; solo numeri interpretabili. RD5 lookup 11 raggruppa alias, es. 50/55/56, quindi valori canonici bassi raggruppati mostrati ≈ e senza allarme; anche gli altri sono dati cartografici, non garanzia di segnaletica corrente. Cartello presso tachimetro, colore rosso sopra limite non approssimato; avviso vocale opzionale (default disattivato, >3 km/h per 3s, deduplica, solo con aggancio valido), segnaletica sempre prevalente. No dati di limiti dinamici o temporanei garantiti. Da validare contenuto reale RD5 e direzioni sul dispositivo.
- Uscite: Shortbread street_labels_points kind=motorway_junction, ref/name; ricerca offline nelle tile già caricate, solo se transizione motore motorway -> motorway_link e vertice hint a <=8m, nessuna etichetta concorrente entro 25m. Mostra e pronuncia numero/nome se trovato, preavviso più anticipato per svincoli; fallback generico. Non dedurre direzione destination da nome, non disponibile nel formato standard. Copertura delle tile effettive e correttezza da collaudare; possibile assenza del dato prima del preavviso. Nessun download, modifica RD5/PMTiles, permesso, firma o DriveHome. Test sintetici aggiunti per velocità 117 km/h, fix saltati, direzioni opposte, limiti direzionali, alias e uscite ambigue. CI/publish e collaudo stradale da verificare separatamente. 0.3.13 background/PiP resta successiva fase strutturale, non implementata ora. Timer e popup 5s, tema, ricerca e comandi contestuali preservati.

## Fonti cartografiche e download autonomi

[Guida italiana: mappe, routing, località, limiti stradali e download per Paese](docs/fonti-cartografiche-offline.md). Comprende Italia, Marocco, siti originali e compatibilità effettiva.

## 0.3.13 — Smart Navigation & Premium Search (candidate)
User approved all work 2026-12-10. Unified search bottom panel over live map, landscape side panel, adjustable bounded height, professional vector icons and GT palette; no visible mandatory category filters. Existing offline index and maps preserved; selected destination preview requires Itinerari/Start. Casa/Lavoro editable/deletable, opt-in recent destinations, nearby categories gated on data and GPS, voice recognition via Android explicit action (offline preference, provider may use network). Android text/plain share, paste and coordinate parser; strict Google Maps long/short URL handling, short redirects only with per-request consent via allowlisted HTTPS, no automatic GPS transmission, no viewport guessing. New INTERNET normal permission solely for shared-link resolution; no new runtime microphone permission. Active navigation owns one GNSS lease via foreground location service, tracking/reroute/voice/arrival independent of UI; FGS location permissions only, no ACCESS_BACKGROUND_LOCATION. Native optional PiP where supported, compact maneuver/map/remaining metrics. No automatic journey recovery after process death. Exact background highway exit labels depend on validated map observations; generic fallback. Android 13 notification display depends on system permission; no POST_NOTIFICATIONS prompt added. Candidate branch feature/0.3.13-smart-navigation, signed prerelease only after CI/test/lint/manifest/cert, private mirror, no merge before device gates. Physical screenshot and test results pending. No new map datasets or DriveRoad integration.
- [Premium search design](docs/design/PREMIUM_SEARCH_0.3.13.md)
- [Background navigation design](docs/design/BACKGROUND_NAVIGATION_0.3.13.md)

## 0.3.21 — Viewport points (test candidate)
Requires DriveRoad 0.1.5, enabled local service and imported archives. Foreground map queries actual visible bounds at zoom >=13 without GPS or itinerary; ordinary signals render at zoom >=14. Separate existing toggles. Up to 256 points per layer, no guarantee of complete dense coverage, no pagination yet. Cartographic only, no enforcement audio. Existing map files retained. Physical QS8 testing, toll prices and other planned changes pending.
