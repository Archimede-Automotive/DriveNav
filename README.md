# DriveNav — Sport Edition / Fiesta Night

Navigatore offline Android di Archimede Projects.

## Download

Versione 0.3.11 — Smooth Navigation & Voice Guidance (build e collaudo da verificare): [Android CI](https://github.com/archimede-projects/DriveNav/actions/workflows/android.yml). Le APK firmate vengono pubblicate automaticamente nelle Releases dopo i controlli CI; collaudo su dispositivo ancora necessario.

- [DriveNav 0.3.3 — ultima versione collaudata parzialmente](https://github.com/archimede-projects/DriveNav/releases/tag/v0.3.3)

- [Scarica DriveNav 0.2.1 — APK firmata](https://github.com/archimede-projects/DriveNav/releases/tag/v0.2.1) (mappa con copia locale e dedup verificati)
- [Scarica DriveNav 0.2.0 — APK firmata](https://github.com/archimede-projects/DriveNav/releases/download/v0.2.0/DriveNav-0.2.0-test.apk) (mappa non riuscita nel test dispositivo)
- [Scarica DriveNav 0.1.0 — APK firmata](https://github.com/archimede-projects/DriveNav/releases/download/v0.1.0/DriveNav-0.1.0-test.apk)
- [Template vuoto DriveNav (ZIP)](https://github.com/archimede-projects/DriveNav/releases/download/v0.1.0/DriveNav-data-template.zip)
- [Tutte le release](https://github.com/archimede-projects/DriveNav/releases)
- [Guida italiana ai dati cartografici](data-template/DriveNav/README.md)

## Libreria Italia già popolata (download consigliato)

- **[Cartella dati DriveNav su Google Drive](https://drive.google.com/drive/folders/1ZOzaN-X8JrTvQbY4Mst7eUGqNXuJbR16)** — cartella privata, appena creata; archivi non ancora caricati.

La libreria Italia è stata generata e verificata: [release dati](https://github.com/archimede-projects/DriveNav/releases/tag/data-IT-47306287174). I due ZIP sono disponibili come alternativa permanente. La pipeline esistente pubblica gli archivi intermedi nelle [Releases di DriveNav](https://github.com/archimede-projects/DriveNav/releases) con titolo "DriveNav Italia — libreria cartografica". La destinazione scelta per la distribuzione è Google Drive, dopo verifica e trasferimento dei dati. Estrarre tutti gli ZIP del pacchetto nella medesima directory, senza creare cartelle DriveNav duplicate. Non servono download manuali dai fornitori. Il template vuoto resta solo un'alternativa.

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
Le versioni autorizzate su main vengono pubblicate automaticamente dopo CI e verifica della firma permanente. [Releases](https://github.com/archimede-projects/DriveNav/releases). Le precedenti versioni restano disponibili. 0.3.8 aggiunge sommario, timer fluido e rilevamento arrivo; validazione su strada ancora necessaria.

0.3.9: tema solare, controlli contestuali e ricerca avanzata Nord Italia. Attivazione indice in ricerca, circa 980 MB locali, nessun download.

0.3.10: correzione indice Nord Italia del pacchetto data-IT-47306287174; aggiornare APK e ripetere Attiva vie e attività, senza riscaricare le mappe.


## 0.3.11 — Smooth Navigation & Voice Guidance (06/12/2026)
- Diagnosi: marker interpolato sulla corda GPS mentre linea residua aggiornata per fix in effetto separato. Geometria a metri cumulativi, marker e camera lungo polilinea, trim nello stesso frame, segmento iniziale dinamico e suffisso aggiornato solo al cambio segmento. Match conservativo con finestra in funzione tempo/velocità, tolleranza ridotta, nessun progresso aggiuntivo fuori percorso; resta proiezione sulla rotta, non map matching sull'intera rete. Nessuna estrapolazione.
- Rotatorie: numero solo dall'hint BRouter, fallback su link esplicitamente marcati quando manca hint numerico; nessuna uscita inventata. Pittogramma con numero centrale, orientamento geometrico quando disponibile; correttezza su strada e qualità visiva da collaudare. Nessun cambio motore.
- Voce italiana locale TTS già installata, preavviso e istruzione vicina in funzione velocità, deduplica per manovra, seconda istruzione ravvicinata, ricalcolo e arrivo; AudioFocus transient may duck, rilascio su completamento/errore/timeout/lifecycle. Impostazioni mute guida, volume e prova; promemoria partenza indipendente. Nessun download automatico o modifica volume di sistema. Nomi stradali non ancora esposti dal dataset/motore: non inventati. Test automatici aggiunti, CI e collaudo fisico da verificare. Preservati dialogo fine 5s, tema, comandi contestuali, ricerca, firma, dati, filtri e DriveHome. Roadmap limiti/corsie/pedaggi/ZTL/preferiti/background/cartografia nazionale aperta.
