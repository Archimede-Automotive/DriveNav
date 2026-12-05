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

## Requisiti UX trasversali — User-Centered Design
- Home map-first; libreria, diagnostica e temi nelle impostazioni. Ricerca dedicata con risultati visibili sopra IME, azione Cerca da tastiera, chiusura tastiera al submit/selezione, lista indipendente, stato vuoto/errore/attesa e ritorno mappa centrata.
- Priorità accessibilità: touch target minimo 48dp (preferire 56dp automotive), contrasto, testo scalabile, navigazione comprensibile, portrait/landscape, ridurre passaggi e distrazioni. Test iterativi reali prima di estendere funzionalità; interazione complessa da fermo. Nessun controllo fittizio per funzioni non attive.
- Test 0.2.1: rendering da copia privata e dedup Mirandola riusciti; difetto IME e accesso diretto senza copia ancora aperti. Prossimo incremento UX previa autorizzazione, mantenere dati e firma.

## 0.2.2 — esperienza navigatore
- Home mappa, ricerca città dedicata e reattiva, risultati sopra IME, selezione e centratura, controlli zoom, impostazioni separate. Collaudo reale prima di proseguire; nessun nuovo permesso. Accesso diretto senza copia resta aperto.

- 0.2.3: revisione preventiva centratura al caricamento mappa, consumo inset di sistema e IME senza doppia sottrazione, una sola azione Cerca tramite tastiera (ricerca automatica), semantica zoom. 0.2.2 intermedia non destinata al test utente.

## 0.2.4 — libreria locale gestita e mappa pulita
- Importazione libreria esistente o ZIP completo via selettore Android, riutilizzo mappa verificata, snapshot privato attivato solo dopo verifica, migrazione senza cancellazione della sorgente. Test offline e backup prima di liberare spazio. Logo e footer tecnico rimossi, attribuzione OSM temporanea e licenze nelle impostazioni. Test su dispositivo prima di avanzare.

## 0.2.5 — strumenti guida
- Posizione GNSS foreground on-demand, follow, orientamento nord, tachimetro GPS verificato con valori non disponibili espliciti, icona impostazioni. Limiti reali richiedono dataset stradale e map matching direzionale; non implementare valori inventati. Prossimi incrementi: ricerca civici/POI, BRouter itinerario offline, ETA, svolte, rerouting, voce e limiti verificati. Collaudo 0.2.5 prima di aggiunte.

## Requisiti 0.3.x — itinerari e partenza sicura
- [Specifica dettagliata](docs/route-choice-and-safety.md): almeno tre alternative distinte quando disponibili, più breve, più veloce, confronto con/senza pedaggi; filtri persistenti; stima pedaggi con tariffario autorizzato e verificato; promemoria fari e cinture prima dell'avvio. Prezzi/ETA non inventati. Incrementi separati: motore e alternative, tariffario, guida. Nessun dato pesante nell'APK.

## 0.3.0 — anteprima itinerari offline
- Una scelta se ottimale, due se breve/veloce differiscono, terza solo utile e non forzata; BRouter su RD5 privati, filtri, confronto, promemoria. Tariffario e guida svolta per svolta pendenti. Collaudo geometria, tempi, accessi, toll/filtri, annullamento, memoria, GPS, sicurezza e libreria migrata prima di avanzare.

- 0.3.1: filtri in bozza fino a Calcola, annullamento non cambia preferenze; token di generazione protegge calcoli annullati, percorso parziale non marcato Ottimale. Test utente 0.3.1, non 0.3.0 intermedia.

## 0.3.2 — ripristino parità guida baseline
- Port MotionPolicy e test, rendering interpolato GNSS/camera, bearing validato, freccia direzionale, accuratezza, pin destinazione, autozoom, orientamento e 2D/3D. Fine percorso con conferma e ritorno mappa. Collaudo da passeggero o fermo; nessuna guida turn-by-turn fittizia. Audit sistematico baseline per funzioni offline mancanti prima di nuove feature.

- [Checklist di parità obbligatoria](docs/baseline-parity.md): recupero delle funzionalità offline della baseline prima di nuove estensioni, con esiti CI e collaudo separati. Non dichiarare parità completa senza verifica.

## 0.3.3 — continuità GPS e avanzamento
- GPS in mappa e ricerca, avvio automatico dopo consenso, attesa fix e calcolo automatico dopo selezione, ripresa follow dopo esplorazione; progresso percorso conservativo, linea residua, distanza/tempo/ETA aggiornati. Fuori percorso o fix insufficiente: stime indisponibili, ricalcolo manuale da fermo. Rerouting automatico, guida svolte e tariffario restano aperti. Test su tracce simulate e dispositivo prima di altre funzionalità.

## Driving Cockpit — revisione dopo collaudo 0.3.3
- [Benchmark e specifica UX](docs/design/DRIVING_COCKPIT.md): separare esplorazione, scelta, guida, arrivo; sostituire ricerca durante guida con manovra, footer ETA compatto, nascondere +/- per default, gesture, camera look-ahead, zoom adattivo e uscita rotatoria ricavate da BRouter, non indovinate. Verifica ETA a sosta/ritardo e regressioni. Guida voce e rerouting successivi; nessuna promessa dati corsie/limiti/pedaggi se indisponibili.

## 0.3.4 — Driving Cockpit UI
- Header guida, footer premium responsive, ETA clock, gesture e zoom opzionale, look-ahead camera, elimina limite vuoto. Collaudo UI e regressioni prima di procedere. 0.3.5: manovre reali, rotatorie, zoom adattivo. 0.3.6: limiti e guida corsie con dati verificati (non solo geometria), mai valori inventati. Rerouting e voce ancora da implementare.

## 0.3.5 — scelta percorsi e continuità

- 0.3.5, feedback screenshot 0.3.4: route choice button hidden by scroll, alternatives hard to distinguish, calculation long and stops on leaving, duplicate departure dialog, recenter wording, transient GPS drops/blank estimates, end wording and automatic rerouting. Implemented retained ViewModel for already-started CPU route calculations (no guarantee after process death or before GPS acquired; no background location), progressive first result and skip redundant free calculation, pinned action and colored routes, five-second visual reminder plus installed local Italian TTS only, no second confirmation, Ricentra, stale estimates explicitly marked, 3 distinct accurate unmatched fixes over >=5s for deviation, serial reroute with 30s retry interval and same filters/previous free choice, previous route retained until success; finish countdown with Annulla/Termina. GPS accuracy/age diagnostics; actual GNSS quality and timings still need device tests. No new sensitive permissions; TTS service visibility only. Manovre/rotatorie, limiti, corsie, pedaggi monetari remain open; prioritize reliability first per feedback. DriveHome unchanged.

- Double-check 0.3.6: all alternative bounds, adaptive preview area (map and list share available height, fixed departure action), route progress retained in ViewModel across configuration, GNSS satellite counts + current accuracy/age in settings while foreground, larger countdown ring. Existing 0.3.5 CI already launched so separate version code avoids race on release. No claim of background GPS/process-death continuation, no new permission. 0.3.6 is corrective reliability release; maneuvers and road intelligence rescheduled after acceptance. No physical tests yet.

## 0.3.7 — Maneuvers, prerelease di collaudo
- CI sul ramo development/0.3.7-maneuvers (47403639720) superata. Promozione su main degli stessi blob applicativi verificati, con nuova CI e firma permanente prima della pubblicazione automatica. Manovre BRouter, distanza, indicazione successiva e zoom adattivo rotatorie; test RD5 reali e su dispositivo ancora da effettuare. Collaudare anche regressioni 0.3.6. Limiti, corsie, nomi strada verificati, guida vocale delle manovre e costi pedaggi restano pendenti.
- Regola concordata 2026-12-05: ogni versione di test autorizzata allo sviluppo, pronta su main, viene pubblicata automaticamente come prerelease firmata se build, test, lint, manifest e verifica certificato passano. Nessuna seconda approvazione per pubblicare un APK di collaudo; non equivale a convalida su strada. I rami sperimentali non approvati non pubblicano. Versioni precedenti conservate, nessun overwrite. DriveHome invariato.

- Collaudo 0.3.7, 2026-12-05: release v0.3.7 APK verificata; screenshot utente mostra indicazione svolta sinistra a 344 m, successiva destra e icone partenza, non convalida correttezza su strada. Feedback: timer fine percorso 5s a scatti, azioni Annulla/Termina sproporzionate, dialogo esteticamente primordiale. Causa verificata in ActiveRouteUi.kt: repeat(5) delay(1000), progress=remaining/5f, TextButton vs Box 84dp. Prossima revisione UX: dialogo cockpit coerente, due azioni di pari larghezza/altezza >=56dp, Annulla a sinistra e Termina a destra, contorno animato continuo 5s usando clock monotono e frame animation lineare, countdown numerico secondi separato, tap termina subito, annulla/back/dismiss cancellano timer, una sola callback, test anche lifecycle e animazioni disabilitate. Proposta layout da confermare tramite screenshot reale; non modificare runtime durante collaudo corrente senza via esplicito. Test 0.3.7: manovre e poi, metri, uscite rotatorie, zoom e recupero, ricalcolo, GPS, ricentra, stime, calcolo già avviato su cambio app, TTS avviso, offline; prova da fermo/passeggero. Limiti/corsie/voce manovre ancora aperti. DriveHome invariato.

- Feedback collaudo 0.3.7: utente vede Ricentra; chiede Sommario durante guida per overview itinerario, Ricentra visibile in panoramica e ritorno automatico dopo inattività. Requisito 0.3.8 proposto insieme al popup fine percorso: azione Sommario nella barra guida (non nascosta nello scroll), camera 2D nord-up con bounds del percorso residuo + posizione valida e destinazione, padding adattivo, nessun reset progresso o navigazione; stato overview distinto da pan/zoom, Ricentra testuale subito visibile, ritorno immediato al tap e automatico dopo 10s di inattività (default scelto, attuale ricentratura dopo gesto 8s), reset timer solo per gesti utente non per callback camera programmatici/GPS; conservare heading-up, 2D/3D e preferenze autozoom/manuali e ripristinare camera guida con fix fresco, senza inventare posizione se GNSS manca. Manovre/progresso/ETA/reroute continuano durante overview, mantenere nuovo percorso visibile dopo ricalcolo senza riavviare timer; nessun conflitto con dialogo termine, lifecycle o gesture. Test overview a percorso lungo/corto, tap ricentra, timeout/gesto, perdita GPS, reroute, orientamento, portrait/landscape. Decisione: includere nella prossima revisione UX con timer fine fluido e pulsanti proporzionati; per ora solo specifica, freeze 0.3.7 durante collaudo fino a via esplicito. DriveHome invariato.

- Feedback 0.3.7: utente richiede fine automatica della navigazione all'arrivo con annuncio «Sei arrivato a destinazione». Aggiungere alla 0.3.8 stato ARRIVED esplicito, non presente attualmente in ProgressState. Rilevamento conservativo su endpoint stradale effettivamente calcolato (non solo nome/centro città), distanza residua e distanza del fix GPS reale dall'endpoint, più fix distinti recenti e precisi, progressione coerente sull'ultimo tratto; non usare solo ETA zero, fix proiettato monotono, vicinanza geometrica a una strada parallela o sosta. Soglie iniziali proposte da validare con test: residuo <=25m, distanza reale endpoint <=30m, accuratezza <=20m, almeno 3 fix distinti in >=3s, verifica avvicinamento coerente; gestire arrivo già vicino e endpoint stradale distante dal pin senza dichiarare civico raggiunto. Evento una sola volta per viaggio, annuncio TTS italiano locale «Sei arrivato a destinazione» (opportuno riuso/estensione DepartureWarning.kt, nessun download automatico voce), banner non bloccante con destinazione per circa 5s, poi ritorno automatico a esplorazione; nessuna conferma o timer di termine manuale necessario. Fermare guida, manovre e reroute, eliminare linea residua e azzerare sessione senza interrompere GPS, musica o radio; chiudere eventuale overview/dialogo e evitare callback duplicati su ricomposizione/rotazione. Se voce offline assente, mantenere conferma visiva. Test: arrivo effettivo, passaggio vicino senza arrivo, GPS debole, rotta ad anello, strada parallela, reroute in prossimità, arrivo in overview, sosta, rotazione, evento unico e modalità aereo. Solo requisiti/documentazione in questo scambio: freeze runtime 0.3.7 fino a via esplicito, insieme a Sommario e popup fluido. DriveHome invariato.

- Audit requisiti navigatore offline (lista Claude fornita dall'utente): [docs/offline-completeness-audit.md](docs/offline-completeness-audit.md). Confronto su codice 0.3.7, non prove fisiche. Priorità proposte: 0.3.8 UX/arrivo, ricerca avanzata e recupero baseline, voce/limiti/corsie/GPS, pacchetti regionali e qualità misurabile. Nessun cambio motore senza benchmark, no nuove autorizzazioni o modifiche runtime. DriveHome invariato.

## 0.3.8 — UX Refinement e arrivo
- Utente autorizza sviluppo. Sommario della rotta residua con camera nord-up/2D, posizione e endpoint inclusi; vista stabile ai fix, aggiornata al cambio rotta o dimensioni. Ricentra testuale, timeout 10s dopo gesto effettivo, nessun reset da callback camera automatico, ritorno con zoom precedente e preferenze heading/3D. Dialogo fine: 5s clock monotono e frame animation, azioni uguali, annulla/dismiss/background annullano timer, callback unica. Arrivo: residuo <=25m, distanza raw endpoint <=30m, cross-track <=12m, accuratezza <=20m, fix freschi distinti (3 in >=3s), reset su segnale scarso/ritardo; proiezione ancora non map matching completo. Evento chiude rotta, reroute, overview e dialogo, lascia GPS attivo; banner 5s, voce italiana offline se installata, frase distinta se endpoint distante >60m dal pin. Nessuna nuova permission/dato, nessun intervento su DriveHome. CI e prova fisica pendenti; test sintetici arrival e countdown, verifica gesture/timeout/recenter/reroute/rotazione/temi/dialogo/arrivo. Prossimi incrementi ricerca avanzata, voice guidance, road intelligence come audit.
