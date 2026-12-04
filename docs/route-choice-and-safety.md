# DriveNav — Scelta itinerari e partenza sicura

Stato: requisiti richiesti dall'utente, non implementati nella 0.2.5. Prossimo incremento da sviluppare dopo il collaudo corrente.

## Percorsi e preferenze
- BRouter v1.7.10 pin 4d2639af77ea5ed9c30d3e400764eb6f9e8522da, lookup 11, recupero baseline archiviata. Verificare effettivo supporto dei tag e dei parametri nel profilo pin, non assumere compatibilità con master.
- Numero non forzato: una scelta Ottimale se breve e veloce coincidono, due se distinte, eventuale terza gratuita se uno dei vincitori naturali usa pedaggi e il confronto è utile. Mai forzare percorsi a pagamento, mai duplicati, mai generare deviazioni artificiali. Concordia–Mirandola esempio di viaggio locale.
- Preferenze persistenti modificabili prima del viaggio: evita pedaggi, autostrade, traghetti. Evita sterrati e ZTL proposti: attivare solo quando supportati e verificati. Non confondere autostrade con pedaggi. Rispettare accessi/limitazioni stradali note; non promettere copertura ZTL completa. Se filtro non soddisfatto, non avviare percorso in violazione senza avviso e scelta esplicita.
- Confronto mappa con selezione sincronizzata, distanza, durata stimata, ETA, pedaggio, indicazione filtri/violazioni e tempo/distanza differenziali; nessuna falsa precisione o traffico live in offline. Calcoli cancellabili, sequenziali o limitati per memoria QS8, con gestione segmenti mancanti e timeout.
- Riutilizzare RD5 nella libreria privata gestita, nessuna duplicazione dei segmenti. Conservare firma, SAF e dati esistenti.

## Pedaggi
- BRouter può usare attributi toll e profili, non è un tariffario monetario. Prezzo da dataset separato con provenienza autorizzata, data validità, valuta, classe veicolo, concessionario, caselli ingresso/uscita, sistemi aperti/chiusi/free-flow e regole di arrotondamento.
- Default proposto modificabile: autovettura classe A in Italia, da confermare in base al veicolo. Verificare diritti di riuso dei dati e copertura. Fonti ufficiali prioritarie. Non usare dati proprietari Waze o scraping non autorizzato.
- Stima offline solo quando copertura tariffaria e associazione percorso sono sufficienti; distinguere stima, tariffa mancante e nessun pedaggio verificato. Mai mostrare 0 se dati sconosciuti. Indicare data aggiornamento e che costo finale può variare. Aggiornamento dataset separato dall'APK; nessuna nuova rete o trasmissione posizione senza consenso specifico.
- Fonti consultate: https://www.brouter.de/brouter/alternatives.html ; https://github.com/abrensch/brouter/blob/master/misc/profiles2/car-vario.brf (master, non pin) ; https://support.google.com/waze/answer/9370512?hl=IT ; https://www.autostrade.it/it/servizi-al-cliente/pedaggio/come-si-calcola-il-pedaggio

## Partenza sicura
- Promemoria unico dopo selezione itinerario e prima di avvio guida: controlla/accendi luci appropriate, allaccia cintura e verifica passeggeri. Icone fari/cintura, un solo pulsante «Parti», nessuna conferma individuale; impostazione on/off, default on proposto. Non bloccare navigazione già in corso; eventuale avviso vocale TTS locale facoltativo quando disponibile.
- Non dichiarare rilevamento stato fari/cinture: nessuna integrazione CAN o sensori veicolo autorizzata.
- UX automotive, interazione da fermo, touch >=48dp preferibilmente 56dp, chiaro/scuro, layout portrait/landscape, stato non disponibile esplicito, niente azioni duplicate.

## Accettazione
- Test percorsi breve/veloce, pedaggio/free, coincidenti, unico percorso, filtri incompatibili, strada chiusa/non accessibile, dati mancanti, tariffa mancante vs zero, classe e arrotondamento, aggiornamento dati; test memoria e timeout, annullamento, modalità aereo; promemoria una volta per partenza e toggle persistente, nessuna distrazione durante guida. Nessuna installazione di nuovi dati né release prima della verifica CI e collaudo.
