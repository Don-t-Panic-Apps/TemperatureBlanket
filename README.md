<p align="center">
  <img src="docs/logo.svg" width="128" alt="Logo di Temperature Blanket: punti a maglia dal blu al rosso">
</p>

# Temperature Blanket

App Android nativa per chi lavora a maglia o all'uncinetto una coperta delle temperature, una sciarpa o un cappellino: una riga al giorno, nel colore della temperatura di quel giorno. Dice quale filo usare per la prossima riga, mostra la coperta che cresce sui ferri e stima quanti gomitoli comprare. Ogni giorno prende il suo colore quando è interamente trascorso e i suoi dati sono completi.

## Che cosa fa

- **Anteprima della coperta** fino all'ultimo giorno colorato, con la prossima riga da lavorare e il codice del colore da copiare. "Immagina il resto" completa i giorni futuri con i colori dell'anno scorso.
- **Quattro modelli**: coperta, sciarpa, cappellino e «modello mio», per seguire uno schema proprio (un maglione, uno scialle) con i colori del tempo. Una riga ogni giorno oppure ogni settimana, misure proposte o libere.
- **Punti da avviare** e punti per riga, anche mentre lavori, con la riga a cui sei arrivato. Con un tuo campione diventano precisi.
- **Italiano e inglese**: segue la lingua del telefono (inglese per tutte le altre) o quella scelta nelle impostazioni.
- **Stima dei gomitoli** per colore, partendo da misure proposte e dagli anni passati nella stessa località. La lista si può condividere.
- **Tinte in commercio**: confronta i colori della coperta con oltre 5.000 tinte di 91 filati, sceglie le più vicine in una sola linea e apre pagina del produttore, rivenditori e ricerca fra i negozi.
- **Località** da ricerca, da posizione approssimativa letta una sola volta, o da coordinate. Non serve mai la posizione in background.
- **Tre aggregati** delle temperature orarie: media, mediana e media IQR. Cambiarli ricolora il calendario senza riscaricare nulla.
- **Due scale** a fasce discrete: soglie assolute in °C, oppure percentili dello storico locale nella stessa stagione. Si sceglie il numero di fasce (da 2 a 20), le soglie, una delle sei palette o i singoli colori, sia alla creazione sia dopo, con anteprima dei giorni che cambierebbero.
- **Al lavoro**: un colore, un pulsante grande e lo schermo sempre acceso, con i giorni uguali raggruppati ("3 righe di burro, poi una di miele").
- **Quattro disegni**: a righe, a zig-zag, a quadrati, oppure con minima e massima di ogni giorno.
- **Scorta**: segni i gomitoli comprati, l'app dice quanti ne mancano e avvisa quando un colore sta finendo.
- **Ricordi**: una nota e una foto per i giorni speciali.
- **Condivisione**: un'immagine della coperta e uno schema PDF da stampare e spuntare.
- **Widget e promemoria**, giornaliero o settimanale, che tace quando sei in pari.
- **Apertura animata**: due secondi e mezzo di maglia e pecorella mentre l'app si prepara. Un tocco la salta; non compare arrivando da una notifica o dal widget, né con le animazioni di sistema disattivate.
- **Copia di sicurezza** in un file, da recuperare anche su un altro telefono.
- **Righe fatte**: segni i giorni già lavorati, uno per uno o tutti fino a una data. Il segno è indipendente dal colore e resta a ogni ricalcolo.
- **Aggiornamento automatico** con recupero dei giorni saltati e una sola notifica per i nuovi colori.

## Uso

1. Tocca **Nuovo lavoro** e rispondi a quattro domande: quale posto, quale periodo, quale modello, quali colori. L'app chiede il permesso di notifica; se lo neghi, i colori nuovi vengono segnalati al suo interno.
2. In **Lavoro** la pecorella indossa il colore della prossima riga. Quando l'hai lavorata tocca **Riga fatta!**. Sotto c'è la coperta sui ferri; **Immagina come sarà** la completa con i colori dell'anno scorso.
3. In **Diario** ogni giorno è un pompon. Toccandolo trovi il colore, i gradi e la possibilità di segnare fatto tutto fino a lì.
4. In **Cestino** trovi quanti gomitoli servono, la lana in commercio più simile con i negozi, i modelli e le misure.
5. Dal menu puoi cambiare i colori, mettere in pausa, eliminare il lavoro. La pausa conserva tutto.

I giorni passati si caricano a lotti. Con i colori scelti **Rispetto al solito** serve prima lo storico: con vent'anni ci vogliono uno o due minuti.

**Il colore non è mai l'unica informazione.** Ogni pompon riporta i gradi, ogni colore ha un nome e la descrizione per gli screen reader dice tutto a parole. Il bordo imbastito indica un colore che può ancora cambiare, il solo tratteggio un giorno che deve arrivare, `…` l'attesa dei dati, `½` ore mancanti, `?` un errore, il cuore una riga fatta.

**I dettagli tecnici** (fasce, percentili, statistiche, fonte, versione del dato, codice esadecimale) stanno nelle sezioni richiudibili **Per i curiosi** e **Regola i colori uno per uno**.

## Build

Servono JDK 17 o successivo e l'SDK Android con la piattaforma 37.1, che Gradle scarica da sé se le licenze sono accettate. L'app funziona da Android 8.0 (API 26).

```bash
./gradlew :app:assembleDebug              # APK in app/build/outputs/apk/debug
./gradlew :core:test :app:testDebugUnitTest
./gradlew :app:lintDebug
```

Non servono chiavi API.

### Firma stabile

Android installa un aggiornamento solo se è firmato con la stessa chiave. Gli APK di debug della CI hanno una firma diversa a ogni build: vanno bene per provare, non per usare l'app un anno intero. Per averne una stabile, una volta sola e dal proprio computer:

```bash
./tools/crea_chiave.sh
```

Lo script crea la chiave in `~/temperature-blanket.jks` e la salva nei segreti del repository. Da quel momento ogni build pubblica anche l'artefatto `temperature-blanket`, firmato e con numero di versione crescente. **Conserva file e password**: senza, gli aggiornamenti non si installano più. In locale si può usare un `keystore.properties` con `storeFile`, `storePassword`, `keyAlias` e `keyPassword`; chiavi e password non finiscono mai nel repository.

Senza chiave, la release con R8 si compila su `main`, a mano, o quando il messaggio di commit contiene `[release]`.

La CI (`.github/workflows/ci.yml`) esegue test, lint e build a ogni push e pubblica fra gli artefatti l'APK di debug e le schermate prodotte dai test.

## Sito

`sito/` contiene il sito dell'app, in italiano e inglese. La CI lo genera a ogni build con le schermate prodotte dai test e lo conserva nell'artefatto `sito`; da `main` lo pubblica su GitHub Pages, insieme all'app firmata da scaricare. Senza la chiave di firma il pulsante dice che il download arriva a breve.

L'immagine che appare condividendo il link si ridisegna con `tools/anteprima_social.py`.

Per attivarlo: **Settings > Pages > Source: GitHub Actions**. Con un repository privato serve un piano GitHub a pagamento; il sito resta comunque visibile a tutti.

## Play Store

Testi, immagini, risposte ai moduli e ordine dei passi sono in [`docs/play-store.md`](docs/play-store.md). La CI raccoglie tutto nell'artefatto `play-store`.

## Architettura

| Parte | Contenuto |
|---|---|
| `core` | Kotlin puro, senza Android: statistiche, giorni civili, fasce, percentili stagionali, politica di aggiornamento |
| `app/api` | Client Open-Meteo e interpretazione delle risposte |
| `app/data` | Database Room e `CalendarRepository`, che unisce dati, scala e marcature per la UI |
| `app/sync` | `SyncEngine` (che cosa manca e come ottenerlo), WorkManager, notifiche |
| `app/ui` | Jetpack Compose e Material 3 |
| `sito` | Il sito dell'app, generato da `sito/genera.py` con le schermate prodotte dai test |

I testi stanno accanto al codice che li usa, con `t("italiano", "inglese")`. Per aggiungere una lingua servono una voce in `Language` e il testo in ogni `t`.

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

- **In base ai gradi** (soglie assolute): `<0, 0–5, 5–10, 10–15, 15–20, 20–25, 25–30, 30–35, ≥35 °C`.
- **Rispetto al solito** (percentili locali): `<10, 10–25, 25–40, 40–60, 60–75, 75–90, ≥90`, sugli ultimi 20 anni solari completi. Per ogni giorno dell'anno la distribuzione raccoglie, in ciascun anno, i giorni entro ±15 dalla stessa ricorrenza. La finestra usa date reali e attraversa il capodanno; negli anni comuni il 29 febbraio è centrato sul 28.

Le fasce si possono aggiungere ai due estremi, dividere, togliere o generare tutte della stessa ampiezza. Cambiando il numero di fasce la palette si ridistribuisce, mentre i colori scelti a mano restano alle loro fasce.

Le soglie percentili sono congelate con periodo, fonte e versione, per tutti e tre gli aggregati. Ogni modifica o ricalibrazione crea una **nuova versione proposta**: vedi quali giorni cambierebbero e decidi se applicarla.

## Copia di sicurezza

Il file ZIP contiene `backup.json`, con coperte, colori, giorni, righe fatte, misure, lana, scorta e note, più le foto dei ricordi. Restano fuori le temperature orarie e gli anni passati, che si riscaricano da sé. Il recupero sostituisce tutto in un'unica transazione: se il file è incompleto, alterato o di una versione più recente, i dati presenti restano com'erano.

Anche la copia automatica di Android è attiva, senza le foto, che ne supererebbero il limite. Le foto dei ricordi sono copie ridotte e prive di posizione, salvate nello spazio privato dell'app.

## Disegni

| Disegno | Colori al giorno | Consumo |
|---|---|---|
| A righe | 1 | filo per riga, come sotto |
| A zig-zag | 1 | 20% in più, stima approssimata |
| A quadrati | 1 | stesso filo a parità di superficie, codine a ogni quadrato |
| Minima e massima | 2 | due righe al giorno, solo con i colori in base ai gradi |

## Modelli e punti

| Modello | Misure proposte (cm) | Note |
|---|---|---|
| Coperta | 75×100, 120×150, 150×200, 220×240 | tutti i disegni |
| Sciarpa | 28×60, 30×160, 35×200 | tutti i disegni |
| Cappellino | giro 42, 50; altezza 18, 22, 28 | in tondo, niente quadrati |
| Modello mio | punti e righe del proprio schema | l'app dà solo i colori: forme e taglie restano nello schema |

Una misura si propone solo se la lunghezza ottenibile sta fra l'85% e il 130% di quella usuale.

**Punti** = larghezza × punti in 10 cm ÷ 10. Valori indicativi, sostituibili con quelli di un campione:

| Filato | Ferri: rasata / legaccio | Uncinetto |
|---|---|---|
| Sottile | 28 / 26 | 22 |
| Medio (DK) | 22 / 21 | 17 |
| Aran | 18 / 17 | 14 |
| Grosso | 14 / 13 | 11 |

Lo zig-zag si arrotonda a multipli di 12, il cappellino a multipli di 8. All'uncinetto si aggiungono le catenelle per girare: una per la maglia bassa, tre per la alta. Le diminuzioni della cupola non sono calcolate, l'app le ricorda soltanto.

**Righe settimanali.** Il colore è quello della media dei sette giorni (o della media di minime e massime) e arriva quando la settimana è completa. Le settimane si contano dal primo giorno del periodo; l'ultima può essere più corta.

## Stima dei gomitoli

La larghezza è libera; la lunghezza dipende da giorni, righe al giorno e altezza di una riga. Indicando una lunghezza, l'app sceglie il numero intero di righe che ci si avvicina di più.

**Filo per riga**, in multipli della larghezza: maglia rasata e legaccio 4,1, maglia bassa 8, maglia alta 14. Per la maglia rasata il valore viene dal modello di Munden per i tessuti a maglia; gli altri sono approssimati dai consumi relativi misurati da [Interweave](https://interweave.com/article/knitting/yarn-usage-knitting-vs-crochet-experiment) e dalle altezze tipiche delle righe. Chi misura il filo di una propria riga di prova può sostituirlo alla stima, ed è la scelta più precisa.

**Giorni futuri.** I giorni già colorati contano per quello che sono. Per gli altri, ciascuno degli ultimi 10 anni completi è un possibile seguito, con la stessa scala e lo stesso aggregato. Per ogni colore si prende la quantità sufficiente in 8 anni su 10, poi si aggiungono il 10% di margine e 30 cm di codine a ogni cambio di colore. I colori presenti solo in pochi anni sono indicati come "aspetta a comprarlo".

Lo storico si scarica la prima volta che serve e resta salvato. Bordi, frange e rifiniture non sono compresi.

## Dal codice colore alla tinta

`app/src/main/assets/filati.tsv` contiene le cartelle colori, quindi il confronto funziona anche senza rete e senza chiavi. La distanza fra colori è CIEDE2000, che segue la percezione dell'occhio. Per ogni linea dello spessore scelto si assegna a ciascun colore una tinta diversa; le linee sono ordinate per scarto quadratico medio. Scegliere una linea imposta anche i metri per gomitolo.

Le tinte vengono da [temperature-blanket.com](https://temperature-blanket.com), licenza [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), selezionate e convertite da `tools/genera_filati.py`. Per aggiornarle basta rilanciare lo script. Sono colori ricavati dalle foto dei prodotti: vanno sempre verificati sulla cartella del produttore. I collegamenti ai negozi non sono affiliati e disponibilità e prezzi non vengono controllati.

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
- **Gomitoli.** È una stima: la tensione della mano può spostarla parecchio. Conviene comprare filato restituibile o tenere conto del bagno di colore.
- L'interfaccia è solo in italiano, e il promemoria può arrivare con qualche minuto di ritardo.

## Fonti e attribuzioni

- Dati meteo di [Open-Meteo.com](https://open-meteo.com/), licenza [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). L'accesso gratuito è per [uso non commerciale](https://open-meteo.com/en/terms) entro 10.000 chiamate al giorno: per un uso commerciale serve un piano a pagamento.
- ERA5 ed ERA5-Land: Copernicus Climate Change Service (C3S) ed ECMWF. Contiene informazioni modificate del Copernicus Climate Change Service; né la Commissione europea né ECMWF sono responsabili dell'uso che ne viene fatto.
- Tinte dei filati: temperature-blanket.com, CC BY 4.0. Nomi e marchi appartengono ai produttori.
- Caratteri Grandstander e Nunito, licenza SIL OFL 1.1, testi in [`docs/licenze`](docs/licenze).
- Ricerca delle località basata su [GeoNames](https://www.geonames.org/).

Le coordinate scelte vengono inviate soltanto a Open-Meteo per ottenere i dati. L'app non ha un proprio server né strumenti di tracciamento.

---

Temperature Blanket è un'app di [Don't Panic Apps](https://don-t-panic-apps.github.io/).
