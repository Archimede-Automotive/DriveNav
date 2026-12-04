# Checklist di parità DriveHome → DriveNav

Fonte immutata: baseline DriveHome 0.4.14.2.6. Questo audit distingue codice recuperato, funzionalità ancora da migrare e funzionalità non completate nella baseline. Nessuna riga "recuperata" equivale a collaudo sul dispositivo.

| Funzione | Riferimento baseline | Stato DriveNav 0.3.2 |
|---|---|---|
| Interpolazione posizione/camera e filtro jitter | OfflineNavigationPanel.kt, MotionPolicy.kt | Recuperata, CI e test marcia pendenti |
| Freccia triangolare orientata | OfflineNavigationPanel.kt directionBitmap | Recuperata; direzione GNSS affidabile necessaria, punto altrimenti |
| Senso di marcia, nord, zoom adattivo, prospettiva 3D | OfflineNavigationPanel.kt, MotionPolicy.kt | Recuperati, test marcia e preferenze pendenti |
| Cerchio accuratezza, ricentratura, interruzione follow con gesto | OfflineNavigationPanel.kt | Recuperati, test pendenti |
| GPS: selezione sorgente, fix iniziale e qualità tra fix | LocationPolicy.kt, OfflineNavigationPanel.kt | Solo GNSS con freshness; confronto qualità e gestione fix iniziale da auditare |
| Cartografia offline e route preview con destinazione | OfflineNavigationPanel.kt | Presente, pin recuperato; panoramica da collaudare |
| Ricerca città, deduplicazione | ItalianSearchIndex.kt e RoutePresentation | Presente, verificata su dispositivo |
| Ricerca indirizzi, civici, CAP, POI, alias, filtri e vicinanza | CountrySearchStore.kt, CountrySearchPolicy.kt, RoutingPreviewUi.kt | Da recuperare dall'archivio e verificare con indice Nord già disponibile; non promettere copertura nazionale |
| Preferiti e scorciatoie permanenti | SavedDestinationStore.kt, RoutingPreviewUi.kt | Da recuperare |
| Tema automatico alba/tramonto | SolarTheme.kt | Da recuperare; attualmente tema automatico di sistema |
| Libreria paesi, importazione, download e aggiornamenti | Baseline e dati esterni | Import locale presente; audit funzioni storiche e copertura ancora aperto |
| GPS assistito/Google e mappe online | OfflineNavigationPanel.kt | Non ripristinare servizi di rete senza consenso esplicito |
| Svolte, ricalcolo, voce, progressione live, limiti e tariffario | docs/navigation-roadmap.md | Obiettivi non completati nella baseline; da sviluppare dopo parità offline |

## Regole
- Prima di ogni nuovo incremento, controllare la checklist e i test della baseline; non rimuovere o sostituire funzionalità già collaudate senza motivazione documentata.
- Priorità: collaudare ripristino movimento e fine percorso 0.3.2; poi recuperare ricerca dettagliata, preferiti, tema solare e gli altri elementi offline.
- Test GPS e camera in movimento solo da passeggero o con simulazione; nessuna guida turn-by-turn fittizia. Prova svolte, rotatorie, arresto, direzione indisponibile, gesture, ricentratura, zoom, 2D/3D e fine percorso. Non conservare localizzazione personale nei documenti.
- Non cancellare libreria o dati utente, mantenere firma permanente, non modificare DriveHome.

- 0.3.3: GPS mantenuto in ricerca, acquisizione automatica e ripresa follow; nuovo avanzamento su geometria BRouter, tempi cumulativi e linea residua. Non dichiarare parità completa o navigazione turn-by-turn prima dei test. Verifica no regressioni motion/2D/3D/filtri/promemoria.

- Collaudo 0.3.3: progresso visivo e stime residui osservati su screenshot, non ancora convalidati su deviazione/sosta. Nuovo gate UX: [Driving Cockpit](design/DRIVING_COCKPIT.md), separazione stati, controlli essenziali, zoom manovra, recupero VoiceHint BRouter, verifica screenshot reale e no regressioni GPS/heading-up/filtri. Non dichiarare svolte o rotatorie attive prima della verifica dati e test.
