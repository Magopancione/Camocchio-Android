# Camocchio Android 0.16 Test

Aggiornamento della 0.15 Test: stesso ID (`it.daniele.v380android.test015`), quindi si installa **sopra la 0.15** conservando telecamera, impostazioni e galleria. La 0.13 Lab resta la baseline stabile. Mac non modificato.

## Correzioni
1. **Messaggi temporanei** in Galleria e Registrazioni: il riquadro di stato compare solo durante un'operazione; il risultato resta 4 secondi e poi sparisce. In Registrazioni resta solo una riga compatta «N registrazioni · N sul telefono».
2. **Palette** uguali al Mac (Viola originale, Verde bosco, Magenta, Arancio ambra, Blu indaco, Turchese petrolio) più **Material scuro** e **Material chiaro**; Material You del telefono invariato. I temi della 0.15 vengono convertiti (OLED → Material scuro, Grafite e ambra → Arancio ambra).
3. **Telecamera**: un solo campo **Device ID**, usato anche come username, come sul Mac.
4. **Metodo per singola anteprima** nel pannello di ogni elemento: Uniforme rapido, Uniforme dettagliato (se il video è sul telefono) e Fotogrammi microSD (se la registrazione è sulla scheda). Le impostazioni generali non cambiano; la nuova anteprima sostituisce la precedente solo a creazione riuscita.
5. **Download**: il video non viene ricodificato. Il flusso HEVC della microSD viene solo inserito nel contenitore MP4 (come su Mac), l'audio IMA convertito in AAC. Il messaggio ora lo dice.
6. **Intestazione**: tolti logo e nome dell'app; resta il titolo della sezione (Diretta, Registrazioni microSD, Galleria sul telefono, Impostazioni) con la spia di connessione.
7. **Live**: pulsante **Pausa / Torna in diretta** sotto il video. I controlli restano sotto il video, mai sopra.

## Non ancora presente
Nel Live, 2× e −5 s richiedono un buffer della diretta (sul Mac è HLS di circa 44 s). Su Android il Live è decodificato direttamente senza buffer; è il prossimo passo in roadmap.

## Compila
`bash BUILD_MAC.command` (se serve, passare il percorso della 0.15 già compilata). Poi `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
Test JVM superati; controllo lessicale Kotlin OK. Kotlin/Compose e APK non compilati qui: in caso di errore inviare le righe `e: file:///…`.
