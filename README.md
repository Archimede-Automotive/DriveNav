# DriveNav — Sport Edition / Fiesta Night

Navigatore offline Android di Archimede Projects.

## Download

- [Scarica DriveNav 0.1.0 — APK firmata](https://github.com/archimede-projects/DriveNav/releases/download/v0.1.0/DriveNav-0.1.0-test.apk)
- **[Scarica la cartella cartografica DriveNav (ZIP)](https://github.com/archimede-projects/DriveNav/releases/download/v0.1.0/DriveNav-data-template.zip)**
- [Tutte le release](https://github.com/archimede-projects/DriveNav/releases)
- [Guida italiana ai dati cartografici](data-template/DriveNav/README.md)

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
