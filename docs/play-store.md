# Pubblicare sul Play Store

La CI prepara tutto nell'artefatto **`play-store`**: i testi e le immagini della scheda in italiano e inglese e, quando esiste la chiave di firma, il pacchetto `temperature-blanket.aab`.

| Che cosa | Dove |
|---|---|
| Titolo, descrizioni, novità | `fastlane/metadata/android/<lingua>/` |
| Icona 512×512 e copertina 1024×500 | `fastlane/metadata/android/<lingua>/images/`, da `tools/grafica_store.py` |
| Schermate per telefono e per tablet da 7 e 10 pollici | prodotte dai test, solo nell'artefatto |
| Informativa sulla privacy | `privacy.html` e `it/privacy.html` nel sito |

## Ordine consigliato

1. Crea la chiave con `tools/crea_chiave.sh` e conservane due copie.
2. Attiva il sito: la scheda richiede l'indirizzo pubblico dell'informativa, `https://don-t-panic-apps.github.io/TemperatureBlanket/privacy.html`.
3. Apri l'account sviluppatore e completa la verifica dell'identità.
4. Crea l'app: nome *Temperature Blanket*, nome pacchetto `io.github.dontpanicapps.temperatureblanket`, lingua predefinita inglese (Regno Unito), app, gratuita. Un'app gratuita non può diventare a pagamento; può però offrire acquisti al suo interno.
5. **Prima di caricare il primo pacchetto** scegli di usare la tua chiave come chiave di firma dell'app, invece di quella generata da Google, e carica quella del punto 1. Così chi ha scaricato l'app dal sito può aggiornarla dallo store. Dopo non si cambia facilmente.
6. Carica il pacchetto in un test chiuso e invita almeno 12 persone per 14 giorni di fila.
7. Compila i moduli qui sotto, poi chiedi l'accesso alla produzione.

## Risposte per i moduli

Vanno ricontrollate da chi pubblica, che ne è responsabile, e aggiornate se l'app cambia.

**Sicurezza dei dati**

| Domanda | Risposta |
|---|---|
| L'app raccoglie o condivide dati? | Sì |
| Tipo di dati | Posizione approssimativa |
| Raccolta / condivisa | Raccolta e condivisa: le coordinate vanno a Open-Meteo, un servizio esterno |
| Trattamento temporaneo | No: non possiamo garantire che cosa conserva Open-Meteo |
| Obbligatoria o facoltativa | Facoltativa: si può cercare una città |
| Scopo | Funzionalità dell'app |
| Cifratura in transito | Sì |
| Richiesta di eliminazione | Nessun account; i dati si cancellano dall'app |

È la risposta prudente. La posizione del telefono viene arrotondata a 0,03 gradi, almeno 3 km², prima di lasciare l'app: per questo è approssimativa e non precisa. Note, foto e lavori non lasciano il telefono per opera dell'app; il backup di Android va nell'account Google dell'utente. Il testo cercato per trovare una città va a Open-Meteo: se il modulo propone «Cronologia delle ricerche nell'app», dichiaralo allo stesso modo.

**Contenuti dell'app**

- Annunci: no.
- Accesso all'app: tutte le funzioni sono disponibili senza credenziali.
- Pubblico: dai 18 anni in su, o comunque non i bambini.
- Classificazione: categoria utilità; nessuna violenza, sesso, linguaggio volgare, gioco d'azzardo o contenuto creato e condiviso dagli utenti.
- App governativa, di notizie, finanziaria o sanitaria: no.
- ID pubblicità: non usato.
- Categoria suggerita: Casa e fai da te, oppure Lifestyle.

**Autorizzazioni**

- Posizione approssimativa: una sola lettura quando si tocca «Sono qui adesso», mai in background.
- Posizione precisa: chiesta solo fino ad Android 11, dove il GPS la richiede; viene comunque arrotondata.
- Notifiche: un colore nuovo o il promemoria scelto dall'utente.

## Che cosa provare nel test chiuso

Google chiede che cosa hai imparato dalla prova, quindi conviene raccogliere risposte vere: creare un lavoro con «Sono qui adesso» e cercando una città, ricevere la notifica del giorno dopo, segnare qualche riga, aggiungere una foto, stampare lo schema, mettere il widget, salvare e recuperare una copia, cambiare lingua.
