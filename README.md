<p align="center">
  <img src="docs/logo.svg" width="128" alt="Logo di Temperature Blanket: punti a maglia dal blu al rosso">
</p>

# Temperature Blanket

App Android nativa che colora ogni giorno secondo la sua temperatura, come le coperte a maglia in cui ogni riga racconta una giornata. Scegli una località e un periodo, anche futuro: ogni giorno prende il suo colore quando è interamente trascorso e i suoi dati sono completi.

## Che cosa fa

- **Località** da ricerca, da posizione approssimativa letta una sola volta, o da coordinate. Non serve mai la posizione in background.
- **Tre aggregati** delle temperature orarie: media, mediana e media IQR. Cambiarli ricolora il calendario senza riscaricare nulla.
- **Due scale** a fasce discrete: soglie assolute in °C, oppure percentili dello storico locale nella stessa stagione. Si sceglie il numero di fasce (da 2 a 20), le soglie, una delle sei palette o i singoli colori, sia alla creazione sia dopo, con anteprima dei giorni che cambierebbero.
- **Marcatura manuale** dei giorni colorati, indipendente dal colore e conservata a ogni ricalcolo.
- **Aggiornamento automatico** con recupero dei giorni saltati e una sola notifica per i nuovi colori.

## Uso

1. Tocca **Nuovo calendario**, scegli località, periodo, aggregato e scala. L'app chiede il permesso di notifica; se lo neghi, i nuovi colori vengono segnalati al suo interno.
2. I giorni passati si caricano a lotti, con avanzamento visibile. La scala percentile richiede prima lo storico: con vent'anni servono uno o due minuti.
3. Tocca un giorno per vedere valore, fascia, statistiche, ore utilizzate, fonte e versione del dato, e per marcarlo.
4. Dal menu del calendario puoi modificare la scala, interrompere o riprendere il monitoraggio, eliminare il calendario. Interrompere conserva tutti i dati.

Il colore non è mai l'unica informazione. Ogni cella riporta il numero della fascia; `~` indica un dato provvisorio, `…` l'attesa dei dati, `½` ore mancanti, `!` un errore e `✓` la tua marcatura.

## Build

Servono JDK 17 o successivo e l'SDK Android con la piattaforma 37.1, che Gradle scarica da sé se le licenze sono accettate. L'app funziona da Android 8.0 (API 26).

```bash
./gradlew :app:assembleDebug              # APK in app/build/outputs/apk/debug
./gradlew :core:test :app:testDebugUnitTest
./gradlew :app:lintDebug
```

Non servono chiavi API. Per una release firmata configura la tua chiave fuori dal repository: `*.jks` e `keystore.properties` sono già ignorati.

La CI (`.github/workflows/ci.yml`) esegue test, lint e build a ogni push e pubblica fra gli artefatti l'APK di debug e le schermate prodotte dai test.

## Architettura

| Parte | Contenuto |
|---|---|
| `core` | Kotlin puro, senza Android: statistiche, giorni civili, fasce, percentili stagionali, politica di aggiornamento |
| `app/api` | Client Open-Meteo e interpretazione delle risposte |
| `app/data` | Database Room e `CalendarRepository`, che unisce dati, scala e marcature per la UI |
| `app/sync` | `SyncEngine` (che cosa manca e come ottenerlo), WorkManager, notifiche |
| `app/ui` | Jetpack Compose e Material 3 |

Nel database sono separati calendario, località, dati orari, statistiche per fonte, scala con le sue soglie, stato di acquisizione, storico giornaliero e marcature. Fascia e colore **non sono salvati**: derivano da statistiche e scala, perciò non possono disallinearsi.

`SyncEngine` legge dal database che cosa manca, scarica solo quello e salva un lotto alla volta. Interromperlo o ripeterlo è sempre sicuro.

## Definizione delle statistiche

Si usano le temperature orarie del giorno civile della località.

- **Media**: media aritmetica.
- **Mediana**: quantile 0,5.
- **Media IQR**: media delle osservazioni comprese fra Q1 e Q3, estremi inclusi. Con due sole osservazioni diverse nessuna cade nell'intervallo e si usa la mediana; un giorno completo non è mai in questo caso.
- **Quantili**: interpolazione lineare, tipo 7 di Hyndman–Fan, il default di NumPy e R. Con *n* valori ordinati e *h = (n − 1)p*, il risultato è *x[⌊h⌋] + (h − ⌊h⌋)(x[⌊h⌋+1] − x[⌊h⌋])*.

**Fusi orari.** Le ore sono richieste come istanti Unix in UTC e assegnate al giorno con il fuso IANA della località. Un giorno conta le ore piene UTC fra due mezzanotti locali: di norma 24, 23 o 25 al cambio dell'ora.

**Completezza.** Si colorano solo i giorni con tutte le ore attese. Gli altri restano "incompleti", con le statistiche parziali visibili nel dettaglio.

## Scale

Ogni fascia comprende il limite inferiore ed esclude quello superiore.

- **Soglie assolute**: `<0, 0–5, 5–10, 10–15, 15–20, 20–25, 25–30, 30–35, ≥35 °C`.
- **Percentili locali**: `<10, 10–25, 25–40, 40–60, 60–75, 75–90, ≥90`, sugli ultimi 20 anni solari completi. Per ogni giorno dell'anno la distribuzione raccoglie, in ciascun anno, i giorni entro ±15 dalla stessa ricorrenza. La finestra usa date reali e attraversa il capodanno; negli anni comuni il 29 febbraio è centrato sul 28.

Le fasce si possono aggiungere ai due estremi, dividere, togliere o generare tutte della stessa ampiezza. Cambiando il numero di fasce la palette si ridistribuisce, mentre i colori scelti a mano restano alle loro fasce.

Le soglie percentili sono congelate con periodo, fonte e versione, per tutti e tre gli aggregati. Ogni modifica o ricalibrazione crea una **nuova versione proposta**: vedi quali giorni cambierebbero e decidi se applicarla.

## Politica di aggiornamento

| Età del giorno | Fonte | Risultato |
|---|---|---|
| Non ancora trascorso | nessuna richiesta | futuro |
| Da 1 a 5 giorni | Forecast API con `past_days` | provvisorio |
| Da 6 giorni | Historical Weather API, ERA5-Land | consolidato |
| Da 6 giorni, ERA5-Land incompleto | Forecast API fino a 92 giorni indietro, poi nuovi tentativi | provvisorio o incompleto |

- I dati della Forecast API per le ore passate sono stime dei modelli meteorologici, non misure di una stazione. Le ore future contenute nella risposta vengono scartate.
- Il consolidamento può cambiare valore e colore. Il valore provvisorio resta visibile nel dettaglio, la marcatura non cambia e non parte una seconda notifica.
- Dove ERA5-Land non ha dati, per esempio su piccole isole, si passa a ERA5 sia per i giorni sia per la scala.
- Il controllo periodico è ogni 6 ore, solo con rete. Gli errori temporanei si ritentano con attesa esponenziale; quelli permanenti sono mostrati nel calendario.
- Dopo 30 giorni e 5 risposte ancora incomplete si rinuncia al consolidamento di quel giorno. L'aggiornamento manuale lo ritenta comunque.
- Il monitoraggio si conclude quando il periodo è trascorso e nessun giorno attende revisioni. Senza calendari attivi il lavoro periodico viene annullato.

**Consumo dell'API.** Una richiesta copre fino a un anno, i dati salvati sono condivisi fra i calendari della stessa località e un limite interno di 400 chiamate pesate al minuto resta sotto le 600 del piano gratuito.

## Limiti noti

- **Puntualità.** Android decide quando eseguire i job: risparmio energetico, Doze e restrizioni del produttore possono ritardarli di ore. Se l'utente forza l'arresto dell'app, i job ripartono alla riapertura. I giorni mancanti vengono comunque recuperati.
- **Notifiche.** Il giorno è registrato come notificato subito prima dell'invio: un'interruzione in quell'istante può far perdere un avviso, mai duplicarlo. Il colore resta segnalato nell'app.
- **Risoluzione.** ERA5-Land ha celle di circa 11 km. I valori descrivono l'area, non una via né una stazione.
- **Percentili e fonti.** Un giorno provvisorio proviene da una fonte diversa dallo storico di confronto; la differenza sparisce al consolidamento.
- L'interfaccia è solo in italiano, e il periodo di un calendario non si modifica dopo la creazione.

## Fonti e attribuzioni

- Dati meteo di [Open-Meteo.com](https://open-meteo.com/), licenza [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). L'accesso gratuito è per [uso non commerciale](https://open-meteo.com/en/terms) entro 10.000 chiamate al giorno: per un uso commerciale serve un piano a pagamento.
- ERA5 ed ERA5-Land: Copernicus Climate Change Service (C3S) ed ECMWF. Contiene informazioni modificate del Copernicus Climate Change Service; né la Commissione europea né ECMWF sono responsabili dell'uso che ne viene fatto.
- Ricerca delle località basata su [GeoNames](https://www.geonames.org/).

Le coordinate scelte vengono inviate soltanto a Open-Meteo per ottenere i dati. L'app non ha un proprio server né strumenti di tracciamento.
