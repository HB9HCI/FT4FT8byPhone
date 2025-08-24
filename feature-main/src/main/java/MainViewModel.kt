package com.ft4ft8byphone.feature.main // Passe den Paketnamen ggf. an

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ft4ft8byphone.audio_processing.AudioProcessor // Dein AudioProcessor
import com.ft4ft8byphone.protocol_common.AudioSource // Dein AudioSource Enum
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay // Für den Timer des Fortschrittsbalkens
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.IOException // Für WAV-Verarbeitung
import java.util.UUID // Für eindeutige IDs der Nachrichten
import javax.inject.Inject

// Datenklasse für eine dekodierte Nachricht
data class DecodedMessage(
    val id: String = UUID.randomUUID().toString(), // Für stabile IDs in LazyColumn
    val message: String,
    val timestamp: Long, // App-interner Zeitstempel des Empfangs
    val deltaTimeSeconds: Float // Von C++ geliefertes Delta T zum idealen Slot-Beginn
)

// UI-State für den Hauptbildschirm
data class MainScreenState(
    val signalSource: AudioSource = AudioSource.MICROPHONE,
    val sampleRate: Int = 48000, // Standard-Samplerate, sollte ggf. konfigurierbar sein oder vom Gerät gelesen werden
    val isRecording: Boolean = false, // Zeigt an, ob aktiv vom Mikrofon aufgenommen wird
    val decodedMessages: List<DecodedMessage> = emptyList(),
    val isLoading: Boolean = false, // Für Ladeoperationen wie WAV-Verarbeitung
    val lastError: String? = null,
    val manualTimeOffsetMs: Int = 0, // Manueller Zeitoffset in Millisekunden
    val windowProgressPercent: Int = 0, // Fortschritt des aktuellen Zeitfensters (0-100)
    val windowIsActive: Boolean = false, // Ist ein Empfangs-/Sende-Fenster gerade relevant?
    val windowType: String = "IDLE" // Typ des Fensters, z.B. "RX", "TX", "IDLE"
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val application: Application, // Für ContentResolver (WAV-Dateien)
    private val audioProcessor: AudioProcessor // Injiziert durch Hilt
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainScreenState())
    val uiState: StateFlow<MainScreenState> = _uiState.asStateFlow()

    init {
        // Den Listener für Callbacks von der C++ AudioProcessor-Instanz setzen
        audioProcessor.setProcessingListener(object : AudioProcessor.ProcessingListener {
            override fun onProcessingResult(result: String, deltaTimeSeconds: Float) {
                viewModelScope.launch { // UI-Updates immer im Main Thread (viewModelScope ist Main-sicher)
                    _uiState.update { currentState ->
                        val newMessage = DecodedMessage(
                            message = result,
                            timestamp = System.currentTimeMillis(), // Zeitstempel des Empfangs in der App
                            deltaTimeSeconds = deltaTimeSeconds
                        )
                        // Begrenze die Anzahl der angezeigten Nachrichten
                        val updatedMessages = (currentState.decodedMessages + newMessage).takeLast(200)
                        currentState.copy(
                            decodedMessages = updatedMessages,
                            lastError = null // Erfolgreiches Ergebnis, also vorherigen Fehler löschen
                        )
                    }
                }
            }

            override fun onProcessingError(error: String) {
                viewModelScope.launch {
                    _uiState.update {
                        it.copy(
                            lastError = "Verarbeitungsfehler: $error",
                            isLoading = false // Ladevorgang ggf. beenden
                        )
                    }
                    Log.e("MainViewModel", "AudioProcessing Error from C++: $error")
                }
            }

            override fun onProcessingFinished() {
                viewModelScope.launch {
                    // Dies könnte signalisieren, dass ein WAV-File fertig verarbeitet wurde oder
                    // die Mikrofonverarbeitung explizit gestoppt wurde.
                    _uiState.update {
                        it.copy(isLoading = false) // Beispiel: Ladezustand für WAV beenden
                    }
                    Log.d("MainViewModel", "AudioProcessing Finished signal from C++.")
                }
            }
        })

        // Starte einen periodischen Timer, um den Fortschrittsbalken zu aktualisieren
        viewModelScope.launch {
            while (true) {
                updateWindowProgress()
                delay(200) // Aktualisierungsintervall für den Balken (z.B. alle 200ms)
            }
        }
    }

    /**
     * Wird vom Audio-Recording-Mechanismus (den du implementieren musst) aufgerufen,
     * wenn neue Audio-Samples vom Mikrofon verfügbar sind.
     */
    fun onNewAudioSamplesFromMicrophone(samples: FloatArray, actualSampleRate: Int) {
        // Verarbeite nur, wenn die Quelle Mikrofon ist und Aufnahme aktiv ist
        if (_uiState.value.signalSource == AudioSource.MICROPHONE && _uiState.value.isRecording) {
            viewModelScope.launch(Dispatchers.IO) { // Audioverarbeitung im Hintergrund-Thread
                val effectiveTimestamp = System.currentTimeMillis() + _uiState.value.manualTimeOffsetMs
                Log.d("MainViewModel", "Sending audio chunk to C++. Size: ${samples.size}, SR: $actualSampleRate, EffTS: $effectiveTimestamp")
                audioProcessor.processAudioChunk(samples, actualSampleRate.toFloat(), effectiveTimestamp)
            }
        }
    }

    /**
     * Wird von der UI aufgerufen, um den manuellen Zeitoffset anzupassen.
     */
    fun setManualTimeOffset(offsetMs: Int) {
        // Begrenze den Offset auf einen sinnvollen Bereich (z.B. +/- 5 Sekunden)
        val clampedOffset = offsetMs.coerceIn(-5000, 5000)
        _uiState.update { it.copy(manualTimeOffsetMs = clampedOffset) }
        Log.d("MainViewModel", "Manual time offset set to: $clampedOffset ms")
    }

    /**
     * Wird von der UI aufgerufen, um die Audio-Signalquelle zu ändern.
     */
    fun setSignalSource(source: AudioSource) {
        _uiState.update { it.copy(signalSource = source) }
        if (source == AudioSource.MICROPHONE) {
            // Wenn auf Mikrofon umgeschaltet wird, könnte man hier die Aufnahme automatisch starten wollen
            // startRecording() // Dies hängt von deiner gewünschten UX ab
        } else {
            stopRecording() // Wenn von Mikrofon weggeschaltet wird, Aufnahme stoppen
        }
    }

    /**
     * Startet die Audio-Aufnahme vom Mikrofon (Beispielimplementierung).
     * Du musst hier deine tatsächliche AudioRecord-Logik integrieren.
     */
    fun startRecording() {
        if (!_uiState.value.isRecording && _uiState.value.signalSource == AudioSource.MICROPHONE) {
            _uiState.update { it.copy(isRecording = true, decodedMessages = emptyList(), lastError = null) }
            // TODO: Implementiere hier das Starten deines AudioRecord-Mechanismus.
            // Dieser Mechanismus muss dann `onNewAudioSamplesFromMicrophone` mit den Daten aufrufen.
            Log.i("MainViewModel", "Audio Recording START requested (actual recording logic needed).")
        }
    }

    /**
     * Stoppt die Audio-Aufnahme vom Mikrofon (Beispielimplementierung).
     */
    fun stopRecording() {
        if (_uiState.value.isRecording) {
            _uiState.update { it.copy(isRecording = false) }
            // TODO: Implementiere hier das Stoppen deines AudioRecord-Mechanismus.
            Log.i("MainViewModel", "Audio Recording STOP requested (actual recording logic needed).")
        }
    }

    /**
     * Verarbeitet eine vom Benutzer ausgewählte WAV-Datei.
     * Wird aufgerufen, nachdem der filePickerLauncher eine URI zurückgegeben hat.
     */
    fun processWavFile(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) { // Datei-I/O und Verarbeitung im Hintergrund
            _uiState.update { it.copy(isLoading = true, decodedMessages = emptyList(), lastError = null) }
            try {
                application.contentResolver.openInputStream(uri)?.use { inputStream ->
                    // ACHTUNG: Die folgende WAV-Lese-Logik ist sehr rudimentär und dient nur als Platzhalter!
                    // Für eine robuste Lösung solltest du eine dedizierte WAV-Parsing-Bibliothek verwenden
                    // oder eine detaillierte Implementierung erstellen, die den WAV-Header korrekt interpretiert
                    // (Samplerate, Kanäle, Bittiefe etc.).
                    val audioBytes = inputStream.readBytes() // Liest die gesamte Datei! Nicht für sehr große Dateien empfohlen.

                    // Beispielhafte, stark vereinfachte Konvertierung (Annahme: 16-bit Mono PCM, Header = 44 Bytes)
                    // Die SampleRate MUSS aus dem WAV-Header gelesen werden!
                    val sampleRateFromWav = parseSampleRateFromWavHeader(audioBytes) // Dummy-Funktion, muss implementiert werden
                    if (sampleRateFromWav == -1) throw IOException("Konnte SampleRate aus WAV-Header nicht lesen.")

                    val floatSamples = convertPcm16BitMonoBytesToFloatArray(audioBytes, 44) // 44 ist typische Headergröße

                    if (floatSamples.isNotEmpty()) {
                        Log.d("MainViewModel", "Processing WAV file from URI. Samples: ${floatSamples.size}, SR from WAV: $sampleRateFromWav")
                        // Für WAV-Dateien wird aktuell kein Zeitstempel an decodeWavData übergeben,
                        // da die Dekodierung relativ zum Dateianfang erfolgt. Wenn Delta T auch für WAV-Dateien
                        // präzise benötigt wird, müsste hier ein Referenzzeitstempel (z.B. 0 oder ein
                        // fiktiver Startzeitpunkt der Aufnahme) an eine angepasste decodeWavData-Methode
                        // in AudioProcessor.kt und C++ übergeben werden.
                        audioProcessor.decodeWavData(floatSamples, sampleRateFromWav.toFloat())
                    } else {
                        throw IOException("Konnte keine Audio-Samples aus der WAV-Datei extrahieren (nach Konvertierung).")
                    }
                } ?: throw IOException("Konnte WAV-Datei nicht öffnen (InputStream war null).")
            } catch (e: Exception) {
                Log.e("MainViewModel", "Fehler bei der Verarbeitung der WAV-Datei", e)
                viewModelScope.launch { // UI-Update für Fehler im Main Thread
                    _uiState.update { it.copy(isLoading = false, lastError = "WAV-Fehler: ${e.localizedMessage}") }
                }
            } finally {
                // Der isLoading-Status wird durch onProcessingFinished oder onProcessingError vom Listener gehandhabt.
                // Ein explizites Setzen hier könnte zu früh sein.
            }
        }
    }

    // PLATZHALTER - Du musst dies durch eine korrekte WAV-Header-Parsing-Logik ersetzen!
    private fun parseSampleRateFromWavHeader(bytes: ByteArray): Int {
        if (bytes.size < 28) return -1 // SampleRate ist bei Byte 24-27
        // Annahme: Little Endian
        return try {
            ((bytes[27].toInt() and 0xFF) shl 24) or
                    ((bytes[26].toInt() and 0xFF) shl 16) or
                    ((bytes[25].toInt() and 0xFF) shl 8) or
                    (bytes[24].toInt() and 0xFF)
        } catch (e: Exception) {
            Log.e("MainViewModel", "Fehler beim Parsen der SampleRate aus WAV", e)
            -1
        }
    }

    // PLATZHALTER - Ersetze dies durch robustes WAV-Sample-Parsing und -Konvertierung!
    private fun convertPcm16BitMonoBytesToFloatArray(bytes: ByteArray, headerOffset: Int): FloatArray {
        if (headerOffset >= bytes.size || (bytes.size - headerOffset) % 2 != 0) {
            Log.w("MainViewModel", "Ungültige PCM-Datenlänge oder Header-Offset für Konvertierung.")
            return floatArrayOf()
        }
        val numSamples = (bytes.size - headerOffset) / 2
        if (numSamples <= 0) return floatArrayOf()

        val floatArray = FloatArray(numSamples)
        var byteIndex = headerOffset
        for (i in 0 until numSamples) {
            // Sicherstellen, dass wir nicht über das Array-Ende hinauslesen
            if (byteIndex + 1 < bytes.size) {
                // Little Endian: LSB first, MSB second
                val lsb = bytes[byteIndex].toInt() and 0xFF
                val msb = bytes[byteIndex + 1].toInt() // .toShort() würde Vorzeichenerweiterung machen
                val sampleShort = ((msb shl 8) or lsb).toShort() // Korrekte Zusammensetzung zu Short
                floatArray[i] = sampleShort / 32768.0f // Normalisieren auf -1.0 bis 1.0
                byteIndex += 2
            } else {
                Log.w("MainViewModel", "Unerwartetes Ende der Byte-Daten bei Sample-Konvertierung.")
                // Ggf. das Array bis hierhin zurückgeben oder Fehler behandeln
                return floatArray.sliceArray(0 until i) // Nur die bisher konvertierten zurückgeben
            }
        }
        return floatArray
    }

    /**
     * Aktualisiert den UI-State für den Fortschrittsbalken des Zeitfensters.
     * Diese Funktion wird periodisch aufgerufen.
     */
    private fun updateWindowProgress() {
        val effectiveTimestamp = System.currentTimeMillis() + _uiState.value.manualTimeOffsetMs
        val periodDurationMs = 15000L // Für FT8 (15 Sekunden). Passe dies für FT4 an, falls nötig.

        val timeIntoCycleMs = effectiveTimestamp % periodDurationMs
        val progressPercent = ((timeIntoCycleMs * 100L) / periodDurationMs).toInt() // Long für Multiplikation verwenden

        // Logik zur Bestimmung des aktuellen Fenstertyps (RX/TX/IDLE)
        // Dies ist eine sehr vereinfachte Darstellung für FT8.
        // In einer echten FT8-App hängt dies von der gewählten TX-Sequenz (erste/zweite) ab.
        // Für reinen Empfang könnten wir immer "RX" anzeigen oder die Slots genauer benennen.
        val slotIndicator = (effectiveTimestamp / 7500L) % 2 // 0 für ersten 7.5s Slot, 1 für zweiten 7.5s Slot im 15s Zyklus
        val currentWindowType: String

        // Annahme: Die App ist primär im Empfangsmodus.
        // Der Statusbalken zeigt den Fortschritt im 15s-Zyklus.
        // Die Unterscheidung RX1/RX2 dient nur der Anzeige, dass sich etwas ändert.
        // Wenn du später Senden implementierst, muss diese Logik komplexer werden.
        currentWindowType = if (slotIndicator == 0L) "RX Slot 1/2" else "RX Slot 2/2" // Einfache Anzeige

        _uiState.update {
            it.copy(
                windowProgressPercent = progressPercent,
                windowIsActive = true, // Für die Demo ist das Fenster immer "aktiv"
                windowType = currentWindowType
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioProcessor.release() // Wichtig: Native C++ Ressourcen freigeben!
        Log.d("MainViewModel", "ViewModel onCleared: AudioProcessor released.")
    }
}
