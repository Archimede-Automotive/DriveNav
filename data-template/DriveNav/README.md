# DriveNav — Libreria cartografica portabile

## Preparazione
Estrarre questo template in una cartella scelta dall'utente, ad esempio Download/DriveNav. Non usare la radice Download. In futuro selezionarla nelle impostazioni di DriveNav tramite il selettore Android SAF. Questa versione del template non implica che l'app sia già installabile o che il selettore sia già implementato. Non mettere preferiti, coordinate personali, chiavi o password qui.

## Mappe — maps/
Scaricare archivi vettoriali PMTiles Shortbread da BBBike:
- Italia: https://data.bbbike.org/osm/region/europe/italy/
- Marocco: https://data.bbbike.org/osm/region/africa/morocco/
Scegliere PMTiles Shortbread, estrarre l'eventuale ZIP e conservare il file .pmtiles. La baseline supporta anche MBTiles raster PNG/JPEG/WebP e vettoriali con schema compatibile. Non rinominare PBF in PMTiles: gli estratti OSM grezzi non sono mappe renderizzabili. Altri paesi richiedono un archivio compatibile e verifica copertura; non tutti gli schemi vettoriali sono supportati. BBBike: download personali manuali, rispettare fair use. Mappe © OpenStreetMap contributors, ODbL: https://www.openstreetmap.org/copyright

## Routing — routing/
Scaricare i segmenti .rd5 ufficiali da https://brouter.de/brouter/segments4/ . La griglia è di 5 gradi; servono i segmenti lungo tutto il percorso, non soltanto quelli di partenza e arrivo. Esempi E10_N40.rd5, E10_N45.rd5, W10_N30.rd5 (non coprono tutta Italia o Marocco). Conservare i nomi originali. Baseline BRouter 1.7.10, lookup version 11: verificare compatibilità prima di attivare. I profili car-vario e lookups.dat provengono dal motore pinned; non installare profili arbitrari. Dati OSM ODbL; motore MIT: https://github.com/abrensch/brouter

## Città — cities/
Scaricare IT.zip o MA.zip da https://download.geonames.org/export/dump/ . Conservare lo ZIP originale, oppure il relativo IT.txt/MA.txt. GeoNames CC BY 4.0, https://www.geonames.org/export/ . Il catalogo contiene località, non civici. La baseline italiana genera anche SQLite schema 3 tramite scripts/prepare_italy_places.py; l'adattamento per usarlo esternamente è ancora da realizzare. Altri codici paese richiedono verifica e supporto applicativo.

## Indirizzi e attività — search/
Pacchetto già pubblicato (accesso GitHub autorizzato necessario): https://github.com/archimede-projects/DriveHome/releases/tag/search-v2-IT-NORTH-47201934747
Scaricare DriveHome-search-IT-NORTH-v2.sqlite.gz, relativo SHA256, manifest, SOURCE e sources.tsv. Mettere il .sqlite.gz in search/ e i metadati in metadata/IT-NORTH/. Non decomprimere per l'importatore originale. Dimensione compressa 289459957 byte, DB 979062784 byte; SHA256 del DB decompresso 56935341af2184f21e77d1d3325c80ee5b20c2ac239af982ea7da26cdc0868c9. Il riferimento fidato è quello incorporato nella baseline firmata; un checksum scaricato insieme al file non autentica da solo la provenienza. Il pacchetto contiene solo Nord Italia. Gli indici testuali gzip DRIVEHOME-SEARCH-1 possono essere generati dagli script archiviati con estratti https://download.geofabrik.de/ ; non confonderli con .osm.pbf o database SQLite arbitrari. Nuovi pacchetti preindicizzati richiedono convalida schema, ambito, limiti, firma/manifest autenticato e compatibilità Android. Le attività mancanti nei dati OSM non sono inventate. L'overlay POI sperimentale non è installabile. Licenza ODbL e attribuzione OSM; conservare fonte, data e licenza.

## Voci — voices/
Riservato. Nessun formato vocale ancora supportato; non scaricare pacchetti casuali.

## Metadati — metadata/
Conservare manifest, checksum, licenze e fonti per pacchetto. Il futuro gestore deve distinguere formato compatibile, integrità, provenienza e copertura geografica. Nessun manifest esterno è automaticamente affidabile.

## Aggiornamenti e nuovi paesi
Scaricare manualmente da fonti ufficiali in una directory temporanea; verificare dimensione, checksum e formato. Non sovrascrivere l'ultima copia funzionante prima della verifica e del collaudo. Aggiornare separatamente mappe, RD5, cataloghi e ricerca. Per nuovi paesi verificare compatibilità motore, schema e supporto nell'app; la baseline limita alcune funzioni a IT/MA. Nessun aggiornamento automatico previsto in questa fase.

## Problemi comuni
- Cartella non selezionabile: scegliere una sottocartella o altra directory concessa da SAF, non concedere accesso a tutti i file.
- Mappa vuota: controllare schema, estensione, copertura e zoom; non confondere archivio con estratto PBF.
- Itinerario assente: controllare segmenti intermedi e lookup version.
- Ricerca incompleta: controllare ambito geografico, versione, categorie e dati mancanti nella fonte.
- Spazio insufficiente: considerare archivio, copia privata verificata, decompressione temporanea e versione precedente. Il solo DB Nord richiede circa 979 MB non compressi.
- Hash errato: non aprire il database; riscaricare dalla fonte attendibile.
- DriveHome: non disinstallare o cancellare dati. Le directory e chiavi private non sono accessibili automaticamente da DriveNav.

## Privacy
La libreria contiene soltanto dati cartografici pubblici. Preferiti e impostazioni restano privati, cifrati dove previsto. Il futuro gestore userà grant SAF persistente minimo e copie private solo quando necessarie. Non cancellare sorgenti utente automaticamente.

## Guida ai download autonomi

Consultare la [guida aggiornata alle fonti cartografiche offline](../../docs/fonti-cartografiche-offline.md) per i link ai pacchetti limiti regionali, i siti per altri Paesi, i formati e i limiti di compatibilità attuali.
