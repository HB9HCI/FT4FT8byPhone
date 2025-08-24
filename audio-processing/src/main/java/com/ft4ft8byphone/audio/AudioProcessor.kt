package com.ft4ft8byphone.audio_processing // Stelle sicher, dass der Paketname korrekt ist

import android.util.Log
import androidx.annotation.Keep

class AudioProcessor {

    interface ProcessingListener {
        /**
         * Aufgerufen, wenn ein Verarbeitungsergebnis (dekodierte Nachricht) vorliegt.
         * @param result Die dekodierte Nachricht.
         * @param deltaTimeSeconds Die Zeitdifferenz des Signalstarts zum idealen Slot-Beginn in Sekunden.
         */
        fun onProcessingResult(result: String, deltaTimeSeconds: Float)

        /**
         * Aufgerufen, wenn ein Verarbeitungsfehler auftritt.
         * @param error Die Fehlermeldung.
         */
        fun onProcessingError(error: String)

        /**
         * Aufgerufen, wenn die gesamte Verarbeitung (eines Blocks oder einer Datei) abgeschlossen ist.
         * Bei kontinuierlicher Mikrofonverarbeitung wird dies möglicherweise seltener aufgerufen.
         */
        fun onProcessingFinished()
    }

    private var listener: ProcessingListener? = null
    private var nativePtr: Long = 0L // Hält den Pointer zur C++ Instanz

    init {
        try {
            System.loadLibrary("audio_processing") // Name deiner .so Datei ohne lib und .so
            nativePtr = nativeInit() // Initialisiert die C++ Seite und gibt den Pointer zurück
            if (nativePtr == 0L) {
                Log.e("AudioProcessor", "Native C++ initialization failed, pointer is 0.")
                // Hier könntest du einen Fehlerstatus setzen oder eine Exception werfen,
                // um die App darüber zu informieren, dass die Audioverarbeitung nicht funktioniert.
            } else {
                Log.d("AudioProcessor", "Native library loaded and C++ side initialized. Pointer: $nativePtr")
            }
        } catch (e: UnsatisfiedLinkError) {
            Log.e("AudioProcessor", "Failed to load native library 'audio_processing'", e)
            // Kritischer Fehler, die App kann so nicht funktionieren.
        } catch (ex: Exception) {
            Log.e("AudioProcessor", "Exception during AudioProcessor initialization", ex)
        }
    }

    fun setProcessingListener(listener: ProcessingListener?) {
        this.listener = listener
    }

    /**
     * Verarbeitet einen Chunk von Audio-Samples vom Mikrofon.
     * @param samples Die rohen Audio-Samples als FloatArray.
     * @param sampleRate Die Abtastrate der Samples.
     * @param timestampMillis Der UTC-Zeitstempel (von System.currentTimeMillis() + manueller Offset)
     *                        des Beginns dieses Audio-Chunks.
     */
    fun processAudioChunk(samples: FloatArray, sampleRate: Float, timestampMillis: Long) {
        if (nativePtr != 0L) {
            nativeProcessAudioChunkInternal(nativePtr, samples, sampleRate, timestampMillis)
        } else {
            Log.w("AudioProcessor", "Native pointer is 0. Cannot process audio chunk.")
        }
    }

    /**
     * Dekodiert eine komplette WAV-Datei (primär für Testzwecke).
     * @param samples Die gesamten Audio-Samples der WAV-Datei.
     * @param sampleRate Die Abtastrate der Samples.
     */
    fun decodeWavData(samples: FloatArray, sampleRate: Float) {
        if (nativePtr != 0L) {
            // Diese Funktion liefert aktuell kein Delta T zurück.
            // Wenn Delta T auch für WAV-Dateien benötigt wird, müsste
            // nativeDecodeWavDataInternal und der zugehörige C++ Code angepasst werden,
            // um den Startzeitpunkt der WAV-Datei (oder einen Referenzpunkt) zu kennen
            // und den onNativeProcessingResult Callback mit deltaTimeSeconds aufzurufen.
            nativeDecodeWavDataInternal(nativePtr, samples, sampleRate)
        } else {
            Log.w("AudioProcessor", "Native pointer is 0. Cannot decode WAV data.")
        }
    }

    /**
     * Gibt die nativen C++ Ressourcen frei. Sollte aufgerufen werden, wenn der Prozessor
     * nicht mehr benötigt wird (z.B. in onCleared() des ViewModels).
     */
    fun release() {
        if (nativePtr != 0L) {
            nativeReleaseInternal(nativePtr)
            nativePtr = 0L
            Log.d("AudioProcessor", "Native C++ resources released.")
        }
    }

    // --- Native Methoden (private, da von den public Wrappers aufgerufen) ---
    private external fun nativeInit(): Long
    private external fun nativeProcessAudioChunkInternal(instancePointer: Long, samples: FloatArray, sampleRate: Float, timestampMillis: Long)
    private external fun nativeDecodeWavDataInternal(instancePointer: Long, samples: FloatArray, sampleRate: Float)
    private external fun nativeReleaseInternal(instancePointer: Long)

    // --- Callbacks, die von C++ aufgerufen werden (müssen @Keep sein) ---
    @Keep
    private fun onNativeProcessingResult(result: String, deltaTimeSeconds: Float) {
        Log.d("AudioProcessor", "C++ Callback: onNativeProcessingResult(result=\"$result\", deltaTimeSeconds=$deltaTimeSeconds)")
        listener?.onProcessingResult(result, deltaTimeSeconds)
    }

    @Keep
    private fun onNativeProcessingError(error: String) {
        Log.d("AudioProcessor", "C++ Callback: onNativeProcessingError(error=\"$error\")")
        listener?.onProcessingError(error)
    }

    @Keep
    private fun onNativeProcessingFinished() {
        Log.d("AudioProcessor", "C++ Callback: onNativeProcessingFinished()")
        listener?.onProcessingFinished()
    }
}
