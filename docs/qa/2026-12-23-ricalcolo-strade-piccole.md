# Ricalcolo lento e strade piccole — consegna del 23/12/2026

Ramo: `fix/reroute-smallroads-20261223`, partito da `release/0.3.27-nav22` (7c974fc).
Stato: **build, test e lint superati in CI; da provare su strada**. Versione 0.3.28 (code 36), non unita a `main`.

## Segnalazione
1. Il ricalcolo è ancora lento.
2. Alcune strade piccole non vengono trovate né considerate.

## Cause trovate
- Il profilo `car-vario` di BRouter esegue due passaggi: il secondo (`pass2coefficient` = 0, predefinito) è la parte più costosa.
- La deviazione veniva confermata dopo 5 s (2,5 s nel percorso rapido).
- `highway=track` senza tag di accesso era escluso (`use_offroad=false`).
- Le superfici ghiaia, compattato, terra ecc. valevano 2 km/h (1 km/h con «Evita sterrati»), e `tracktype=grade2` 5 km/h.

## Modifiche
| File | Modifica |
|---|---|
| `RouteProfileTuning.kt` (nuovo) | `pass2coefficient=-1`; sterrato 2→20 km/h (con «Evita sterrati» 1→2); grade2 5→15 (2→3); carraie senza tracktype o grade1/2 ammesse come ultima risorsa (8 km/h; grade1 30) |
| `DriveRouter.kt` | applica il profilo sopra |
| `DeviationEvidence.kt` | conferma 5→4 s, rapida 2,5→2 s |
| `RouteProfileTuningTest.kt` (nuovo) | attivazione carraie e blocco se il profilo cambia |
| `.github/workflows/verify-reroute-smallroads.yml` | solo test e APK di debug |

Le carraie aggiunte sono disattivate nel percorso più breve (ignora la velocità) e con «Evita sterrati».
Gli accessi vietati (`access=private/no`, `motor_vehicle=no` ecc.) restano vietati.
Ogni sostituzione nel profilo deve trovare esattamente un punto, altrimenti il calcolo si ferma con errore.

## Misure
BRouter `4d2639a` con le patch del repository, RD5 della release `data-IT-47306287174`, JVM su server (2 CPU, `memoryclass=64`), **non su telefono**.
Il profilo generato dal codice Kotlin è stato confrontato con quello misurato (identico).

Ricalcolo completo da un punto deviato, partenza Mirandola:

| Verso | Prima | Dopo |
|---|---|---|
| Firenze | 1486 ms | 630 ms |
| Rimini | 1634 ms | 651 ms |
| Torino | 5923 ms | 1895 ms |

Sui sei percorsi riusciti (Mantova, Verona, Bologna, Firenze, Rimini, Torino) durate uguali, salvo Mantova (+1 min, −3,5 km sul primo calcolo).

Destinazioni campione nella zona di Mirandola (raggiunta = fine percorso entro 100 m):

| Campione | Prima | Dopo |
|---|---|---|
| 150 su carraie, percorso veloce | 19 | 124 |
| 150 su strade normali, percorso veloce | 150 | 150, durate invariate |
| 150 su carraie, percorso breve | 19 | 19 |
| 150 su strade normali, percorso breve | 150 | 150, durata mediana invariata, massimo +23% |

Zona 44,75–45,00 N / 10,90–11,25 E: strade escluse 687→187 km, strade a passo d'uomo (≤5 km/h) 79→3 km
(conteggio per segmento sui tag highway track, path, service, residential, unclassified e superiori).

## Verifiche fatte e mancanti
- Superati: `DeviationEvidenceTest` e `RouteProfileTuningTest` (6 test), compilati con kotlinc 2.0.21.
- CI: tutti i test unitari, lint e build di debug superati ([run 51277759651](https://github.com/Archimede-Automotive/DriveNav/actions/runs/51277759651), APK di debug conservato 7 giorni).
- Nessuna prova su dispositivo o su strada.
- Gli script di misura erano temporanei e non sono nel repository.

## Rischi
- Una strada privata senza tag di accesso in mappa può essere proposta.
- Conferma più rapida: possibili ricalcoli inutili con GPS impreciso.

## Aperto
- «target island detected» verso alcuni punti di centro città (es. 45,4850 N 9,2040 E, Milano): presente anche prima.
- Strade mancanti nella mappa stessa: serve un esempio preciso per verificarle.
- Tempi reali sul telefono: leggere «Ultimo ricalcolo» nelle impostazioni.
- Restano le segnalazioni NAV-19…23.

## Prossimi passi
1. Provare su strada: deviazioni volontarie, arrivo su strada bianca, centro abitato con GPS debole.
2. Se va bene: unione in `main`.

## Release
[v0.3.28](https://github.com/Archimede-Automotive/DriveNav/releases/tag/v0.3.28), APK firmato con il certificato permanente, pubblicato il 23/12/2026 ([run 51280560974](https://github.com/Archimede-Automotive/DriveNav/actions/runs/51280560974), ramo `release/0.3.28-reroute`).
Si installa sopra la versione firmata esistente: **non disinstallare** (si perderebbero le mappe private).

## Aggiornamento 27/12/2026 (dopo la prova su strada) - non ancora rilasciato

### Stradina agganciata solo dopo il riavvio della navigazione
- Cause trovate: nei tentativi dopo il primo la direzione di marcia veniva scartata; nel modello auto di BRouter
  l'inversione alla partenza costava al massimo 40 s, quindi la direzione pesava pochissimo.
- Modifiche: direzione mantenuta in ogni tentativo e nel ricalcolo completo di riserva; penalità di partenza
  contromano `FastReroutePolicy.WRONG_WAY_PENALTY=12000` (circa 5 min; non modifica il tempo di arrivo mostrato),
  in `scripts/patch_brouter_objective.py`.
- Prova sul motore con mappe reali (150 punti attorno a Mirandola): direzione rispettata 125 volte contro 19.
  I 25 casi restanti non sono stati analizzati. Il punto esatto dello screenshot non è stato riprodotto.

### Semafori (e altri punti stradali) mai visibili sulla mappa
- Causa: `OfflineMapPanel` non chiamava mai `onViewport`, quindi nessun punto veniva interrogato.
- Correzione: la zona visibile viene segnalata ogni 500 ms (zoom >= 13).
- Serve anche l'archivio: Mappe e dati offline > Nord-Est > Scarica semafori.
- Verifica visiva su telefono ancora da fare.

CI run 52091440396 (test, lint, build debug): superata.
