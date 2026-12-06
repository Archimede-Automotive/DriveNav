# Fonti cartografiche offline — guida per download autonomi

Aggiornata il 6 dicembre 2026. Questa guida distingue fonti pubbliche, formati e pacchetti realmente utilizzabili nell'ecosistema Drive. Scaricare dati da una fonte non significa che l'app possa già importarli per qualsiasi Paese.

## 1. Siti di riferimento

| Fonte | Link | Dati e formato | Destinazione |
|---|---|---|---|
| BBBike | [Catalogo per Paese](https://data.bbbike.org/osm/region/) | Mappe vettoriali PMTiles Shortbread | DriveNav, `maps/` |
| BBBike Extract | [Estrazione personalizzata](https://extract.bbbike.org/) | Zona scelta dall'utente, scegliere PMTiles Shortbread se disponibile | DriveNav, `maps/` |
| Geofabrik | [Catalogo mondiale OSM](https://download.geofabrik.de/) | Estratti grezzi `.osm.pbf`, strade e tag OSM, limiti, indirizzi e POI | Input dei generatori; non direttamente importabili |
| BRouter | [Segmenti ufficiali RD5](https://brouter.de/brouter/segments4/) | Rete di calcolo percorsi offline, celle di 5° × 5° | DriveNav, `routing/` |
| GeoNames | [Dump dei Paesi](https://download.geonames.org/export/dump/) | Località, file ZIP/TXT | Input del catalogo città, `cities/` |

Download gratuiti secondo condizioni e fair use del fornitore; non sono garanzia di disponibilità, completezza o aggiornamento. Conservare attribuzioni e licenze: [OpenStreetMap © contributors, ODbL](https://www.openstreetmap.org/copyright), [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/), [GeoNames CC BY 4.0](https://www.geonames.org/export/), [BRouter](https://github.com/abrensch/brouter). Non scaricare indiscriminatamente il pianeta.

## 2. Esempio: Italia e Marocco

- Mappe Italia: [BBBike Italia](https://data.bbbike.org/osm/region/europe/italy/).
- Mappe Marocco: [BBBike Marocco](https://data.bbbike.org/osm/region/africa/morocco/).
- Per altri Paesi navigare nel [catalogo BBBike](https://data.bbbike.org/osm/region/) oppure definire un'area con BBBike Extract.
- Scegliere esplicitamente **PMTiles Shortbread**; estrarre soltanto un eventuale contenitore ZIP della mappa, mantenere il file `.pmtiles`.
- RD5: scaricare tutte le celle attraversate dall'itinerario (anche eventuali Paesi intermedi), non soltanto partenza e arrivo. Conservare nomi originali. Verificare compatibilità del motore BRouter 1.7.10 e lookup 11; non sostituire i profili con file arbitrari.
- GeoNames: IT.zip per Italia, MA.zip per Marocco; sono dati sorgente, non sostituiscono il catalogo SQLite elaborato.
- Limiti e ricerca strade/attività: partire dagli estratti Geofabrik; richiedono generatori e verifiche separate.

**Limite attuale DriveNav:** la libreria gestita esaminata richiede manifest con scope IT, `maps/italy.pmtiles` e `cities/IT.sqlite` (DataVerifier.kt). Non promettere import diretto di Marocco o altri Paesi oggi. Non rinominare file esteri per superare i controlli; occorre sviluppare supporto paese e validare il manifest, mappe, RD5 e cataloghi. L'indice avanzato di vie/POI resta circoscritto al Nord Italia. Voci TTS locali: non servono pacchetti vocali cartografici casuali.

**Limite attuale DriveHome:** dalla 0.5.14 accetta più archivi limiti italiani v1 `.sqlite.gz` in parallelo; il codice ammette nord-ovest, nord-est, centro, sud, isole e italy. Non legge PBF, PMTiles o RD5 per il tachimetro. Marocco e mondo richiedono estensione del generatore e dell'importatore. Il cartello compare solo con dati espliciti e associazione GPS affidabile; la segnaletica reale prevale.

## 3. Pacchetti limiti DriveHome Italia — pronti da scaricare

Asset verificati nelle Releases il 6 dicembre 2026. Per i repository privati è necessario accesso GitHub autorizzato.

| Pacchetto | Copertura | Dati | Download MB | Installato MB | Link |
|---|---|---|---:|---:|---|
| nord-ovest | Lombardia, Piemonte, Liguria, Valle d’Aosta | 2026-12-04 | 181.7 | 626.6 | [Scarica .sqlite.gz](https://github.com/archimede-projects/DriveHome/releases/download/limits-nord-ovest-20261205-47497854360/DriveHome-limits-nord-ovest.sqlite.gz) |
| nord-est | Emilia-Romagna, Veneto, Trentino-Alto Adige, Friuli-Venezia Giulia | 2026-12-05 | 164.0 | 593.3 | [Scarica .sqlite.gz](https://github.com/archimede-projects/DriveHome/releases/download/limits-nord-est-20261206-47655869651/DriveHome-limits-nord-est.sqlite.gz) |
| centro | Toscana, Umbria, Marche, Lazio | 2026-12-05 | 154.4 | 575.5 | [Scarica .sqlite.gz](https://github.com/archimede-projects/DriveHome/releases/download/limits-centro-20261206-47655869651/DriveHome-limits-centro.sqlite.gz) |
| sud | Abruzzo, Molise, Campania, Puglia, Basilicata, Calabria | 2026-12-05 | 158.7 | 599.2 | [Scarica .sqlite.gz](https://github.com/archimede-projects/DriveHome/releases/download/limits-sud-20261206-47655869651/DriveHome-limits-sud.sqlite.gz) |
| isole | Sicilia, Sardegna | 2026-12-05 | 98.0 | 399.7 | [Scarica .sqlite.gz](https://github.com/archimede-projects/DriveHome/releases/download/limits-isole-20261206-47655869651/DriveHome-limits-isole.sqlite.gz) |

Totale: 756.8 MB compressi; 2.79 GB di database estratti (unità decimali). Serve ulteriore spazio per sorgenti scaricate e staging, specialmente negli aggiornamenti. L'archivio Nord-Ovest già presente non va riscaricato o rimosso per aggiungere Nord-Est (Emilia-Romagna inclusa).

1. Scaricare l'archivio ufficiale e conservarlo compresso.
2. In DriveHome aprire **Impostazioni → Limiti stradali offline → Importa archivio limiti (.sqlite.gz)**.
3. Importare un file alla volta, a veicolo fermo, mantenendo le impostazioni aperte.
4. Verificare inventario, data, dimensione e attivazione del limite. Reimportare la stessa regione per aggiornarla; la rimozione è esplicita e per regione.
5. Conservare la copia precedente fino al collaudo; non disinstallare l'app o cancellare i dati.

### Integrità SHA-256 (archivi compressi)

- [Release nord-ovest](https://github.com/archimede-projects/DriveHome/releases/tag/limits-nord-ovest-20261205-47497854360): `454301d911497d194b136b1c06263c478174aadcf1b1dd2c676670cc2882d14c`
- [Release nord-est](https://github.com/archimede-projects/DriveHome/releases/tag/limits-nord-est-20261206-47655869651): `7ab303a17b50483d1c0cc1d87991d7796bb573e21da48ba1f41a2f42070d8750`
- [Release centro](https://github.com/archimede-projects/DriveHome/releases/tag/limits-centro-20261206-47655869651): `bbe81237b44a226abaed5b9835d8af5a1ebd2e43eac9b063bc3dc56468241872`
- [Release sud](https://github.com/archimede-projects/DriveHome/releases/tag/limits-sud-20261206-47655869651): `4bc655cdd6ed2d07c875cf8c0362696e8f9d4d367f07298c036cd7e914db7c96`
- [Release isole](https://github.com/archimede-projects/DriveHome/releases/tag/limits-isole-20261206-47655869651): `c2b284075b91871c7231b369cb3e199fbdb5d0a5ab1c2761b08760f1b9ce226b`

Confrontare con il file SHA256SUMS.txt della release e la provenienza ufficiale. Un hash coincidente non sostituisce una fonte attendibile. Dati scaduti dopo 90 giorni; non esiste aggiornamento automatico. I pacchetti includono anche geometrie di strade prive di limite per evitare corrispondenze false, non ogni strada possiede il dato.

## 4. Generare autonomamente i limiti (PC, Italia)

Nel repository [DriveHome](https://github.com/archimede-projects/DriveHome), usare il generatore già presente, con Python 3.12 e osmium 4.3.2. Esempio Nord-Est, da una directory di lavoro separata con spazio sufficiente e nomi di output non esistenti:

```bash
python -m pip install osmium==4.3.2
python scripts/download_geofabrik.py nord-est source.osm.pbf
python scripts/build_road_limits.py source.osm.pbf nord-est DriveHome-limits-nord-est.sqlite.gz
```

Eseguire dalla radice di un clone autorizzato del repository. Il downloader usa HTTPS e verifica il checksum della sorgente; il builder valida timestamp, schema e dimensione (massimo 1,8 GB estratti per archivio). Verificare SHA-256 dell'output, attribuzione ODbL, integrità e copertura prima di importare. Vedere [specifiche del formato](https://github.com/archimede-projects/DriveHome/blob/main/docs/offline-road-limits.md). Non cambiare estensione a PBF e non usare regioni non ammesse. Il supporto Marocco/mondo non è implementato; eventuale estensione richiede test dei nuovi identificatori e dataset, nessuna deroga ai controlli.

## 5. Libreria DriveNav e organizzazione

Per l'Italia usare i due ZIP della [release dati Italia](https://github.com/archimede-projects/DriveNav/releases/tag/data-IT-47306287174) e la [guida della libreria](https://github.com/archimede-projects/DriveNav/blob/main/data-template/DriveNav/README.md). Estrarre i due ZIP nella stessa struttura, senza doppia cartella DriveNav, e usare l'installazione di libreria esistente. Conservare metadati, manifest e checksum. Non confondere gli ZIP DriveNav con gli archivi limiti DriveHome.

```text
DriveNav/
  maps/
  routing/
  cities/
  search/
  voices/
  metadata/
```

Mappe, routing, città, ricerca e limiti sono componenti distinti. Un solo file mappa non basta per tutte le funzionalità. Aggiornare in modo controllato, non sovrascrivere l'ultima libreria funzionante prima della verifica; checksum e manifest non costituiscono da soli una firma autenticata.

## 6. Roadmap autonomia internazionale (proposta)

Catalogo continente/Paese, selezione sorgenti e area, download espliciti con dimensioni e licenze, verifica checksum e provenienza, conversione su PC o pipeline dedicata dei PBF, manifest versionati, gestione multi-Paese, aggiornamenti selettivi, controllo spazio e ripristino. Mantenere APK leggero, offline dopo installazione, nessun invio di posizione per scaricare mappe, nessun token incorporato. Da approvare e collaudare prima di introdurre rete, nuovi formati o permessi. Nessuna di queste estensioni è stata implementata dalla sola pubblicazione di questa guida.
