# Roadmap DriveNav
Stato: migrazione conservativa, nuove feature sospese fino al completamento delle priorità DriveHome.
1. Archivio baseline e verifica integrità (105/105).
2. Template dati portabile e documentazione.
3. Separazione Android autonoma, ID com.archimede.drivenav, chiave dedicata, nessuna nuova autorizzazione implicita.
4. Gestore SAF, catalogo pacchetti, parità funzionale, test offline e migrazione esplicita dati.
5. POI overlay autenticato, fuzzy search, condivisione destinazioni.
6. Preferenze itinerario, svolte, reroute, voce.
7. Limiti, traffico opzionale con consenso.
8. Integrazione DriveHome e collaudo QS8.
Non rimuovere codice/dati DriveHome prima di verifica e autorizzazione separata. APK firmati soltanto in Releases. Nessun root/telemetria/advertising. Freeze durante collaudo.

## 0.2.0 — autorizzata dopo collaudo libreria
- Primo incremento: SHA-256 manifest locale, PMTiles con descrittore SAF in sola lettura (nessuna duplicazione mappa), catalogo città FTS4 in cache privata, percorso leggibile e stato. Test su dispositivo richiesto.
- Successivi: indice dettagliato autenticato, GPS previo consenso specifico, BRouter, UI automotive e guida. Congelare durante ogni collaudo. Nessun dato cartografico nell'APK; solo motori e glyphs.

## 0.2.1 — correzione dopo test 0.2.0
- Lettura posizionale SAF, diagnostica M01–M09, verifica percorso nativo, copia privata facoltativa della sola mappa se accesso diretto impossibile. Rimozione duplicati amministrativi conservativa. Nessuna nuova autorizzazione. Collaudo mappa e ricerca prima di avanzare.
