package com.ft4ft8byphone.featuremain.waterfall

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.*

/**
 * Verarbeitet Audio-Signale für das Wasserfall-Display
 * Enthält FFT-Berechnung, Spektrum-Historie und Bandpass-Filterung
 */
class WaterfallProcessor {

    private val _spectrumHistory = MutableStateFlow<List<DoubleArray>>(emptyList())
    val spectrumHistory: StateFlow<List<DoubleArray>> = _spectrumHistory.asStateFlow()

    // HINZUGEFÜGT: Glättung für stabiles Wasserfall-Display
    private var previousSpectrum: DoubleArray? = null
    private var frameCounter = 0

    companion object {
        private const val FFT_SIZE = 512
        private const val MAX_HISTORY_SIZE = 50
        private const val SAMPLE_RATE = 12000.0
        private const val LOW_CUTOFF = 200.0    // 200 Hz Hochpass
        private const val HIGH_CUTOFF = 3000.0  // 3 kHz Tiefpass

        // KORRIGIERT: Reduzierte Glättung um Abklingrate zu vermeiden
        private const val SPECTRUM_SMOOTHING = 0.1  // Viel weniger Glättung (war 0.7)
        private const val UPDATE_RATE_DIVIDER = 1   // Jedes Frame aktualisieren (war 2)
    }

    /**
     * Verarbeitet eingehende Audio-Daten für das Wasserfall-Display
     */
    fun processAudioForWaterfall(audioData: ShortArray) {
        if (audioData.isEmpty()) {
            println("DEBUG WaterfallProcessor: Empty audio data received")
            return
        }

        frameCounter++

        // DEBUG: Prüfe Audio-Eingangsdaten
        val audioLevel = audioData.maxByOrNull { kotlin.math.abs(it.toInt()) }?.let { kotlin.math.abs(it.toInt()) } ?: 0
        if (frameCounter % 30 == 0) {
            println("DEBUG WaterfallProcessor: Frame $frameCounter, Audio samples: ${audioData.size}, max level: $audioLevel")
        }

        // KORRIGIERT: Entferne Anti-Zappel-Logik für sofortige Updates
        // Jedes Frame verarbeiten für Echtzeit-Anzeige

        // 1. Bandpass-Filter anwenden
        val filteredAudio = applyBandpassFilter(audioData)

        // 2. Spektrum berechnen
        val rawSpectrum = computeSpectrum(filteredAudio)

        // 3. Minimale Glättung
        val smoothedSpectrum = smoothSpectrum(rawSpectrum)

        // 4. Historie sofort aktualisieren
        updateSpectrumHistory(smoothedSpectrum)

        // DEBUG: Prüfe berechnetes Spektrum
        if (frameCounter % 60 == 0) {
            val spectrumMax = smoothedSpectrum.maxOrNull() ?: 0.0
            val spectrumAvg = smoothedSpectrum.average()
            println("DEBUG WaterfallProcessor: Spectrum computed - max=$spectrumMax, avg=$spectrumAvg, size=${smoothedSpectrum.size}")
        }
    }

    /**
     * ANTI-ZAPPEL: Glättet Spektrumdaten für stabiles Wasserfall-Display
     */
    private fun smoothSpectrum(newSpectrum: DoubleArray): DoubleArray {
        val previous = previousSpectrum

        val smoothed = if (previous != null && previous.size == newSpectrum.size) {
            // Exponential Moving Average für sanfte Übergänge
            DoubleArray(newSpectrum.size) { i ->
                previous[i] * SPECTRUM_SMOOTHING + newSpectrum[i] * (1.0 - SPECTRUM_SMOOTHING)
            }
        } else {
            // Erstes Spektrum oder Größenänderung
            newSpectrum.copyOf()
        }

        previousSpectrum = smoothed.copyOf()
        return smoothed
    }

    /**
     * Bandpass-Filter 200Hz-3kHz für eingehende Audio-Signale
     * OHNE aggressive AGC/Normalisierung
     */
    private fun applyBandpassFilter(audioData: ShortArray): ShortArray {
        if (audioData.isEmpty()) return audioData

        // Konvertiere ShortArray zu DoubleArray
        val audioDouble = DoubleArray(audioData.size)
        for (i in audioData.indices) {
            audioDouble[i] = audioData[i].toDouble() / Short.MAX_VALUE
        }

        // Berechne Filter-Koeffizienten für Butterworth 2. Ordnung
        val nyquist = SAMPLE_RATE / 2.0
        val lowNorm = LOW_CUTOFF / nyquist
        val highNorm = HIGH_CUTOFF / nyquist

        // Hochpass-Filter Koeffizienten (200Hz)
        val wc_low = tan(PI * lowNorm)
        val k1_low = sqrt(2.0) * wc_low
        val k2_low = wc_low * wc_low
        val denom_low = k2_low + k1_low + 1.0

        val hp_b0 = 1.0 / denom_low
        val hp_b1 = -2.0 / denom_low
        val hp_b2 = 1.0 / denom_low
        val hp_a1 = (2.0 * (k2_low - 1.0)) / denom_low
        val hp_a2 = (k2_low - k1_low + 1.0) / denom_low

        // Tiefpass-Filter Koeffizienten (3kHz)
        val wc_high = tan(PI * highNorm)
        val k1_high = sqrt(2.0) * wc_high
        val k2_high = wc_high * wc_high
        val denom_high = k2_high + k1_high + 1.0

        val lp_b0 = k2_high / denom_high
        val lp_b1 = 2.0 * k2_high / denom_high
        val lp_b2 = k2_high / denom_high
        val lp_a1 = (2.0 * (k2_high - 1.0)) / denom_high
        val lp_a2 = (k2_high - k1_high + 1.0) / denom_high

        val filtered = DoubleArray(audioDouble.size)

        // Zustandsvariablen für die Filter
        var hp_x1 = 0.0; var hp_x2 = 0.0; var hp_y1 = 0.0; var hp_y2 = 0.0
        var lp_x1 = 0.0; var lp_x2 = 0.0; var lp_y1 = 0.0; var lp_y2 = 0.0

        for (i in audioDouble.indices) {
            val input = audioDouble[i]

            // HOCHPASS-FILTER (entfernt Frequenzen unter 200Hz)
            val hp_output = hp_b0 * input + hp_b1 * hp_x1 + hp_b2 * hp_x2 - hp_a1 * hp_y1 - hp_a2 * hp_y2

            // Update Hochpass-Zustand
            hp_x2 = hp_x1; hp_x1 = input
            hp_y2 = hp_y1; hp_y1 = hp_output

            // TIEFPASS-FILTER (entfernt Frequenzen über 3kHz)
            val lp_output = lp_b0 * hp_output + lp_b1 * lp_x1 + lp_b2 * lp_x2 - lp_a1 * lp_y1 - lp_a2 * lp_y2

            // Update Tiefpass-Zustand
            lp_x2 = lp_x1; lp_x1 = hp_output
            lp_y2 = lp_y1; lp_y1 = lp_output

            filtered[i] = lp_output
        }

        // Konvertiere zurück zu ShortArray OHNE Normalisierung
        val filteredShort = ShortArray(audioData.size)
        for (i in filtered.indices) {
            // Direkter Weg ohne AGC - nur Clipping-Schutz
            val sample = filtered[i] * Short.MAX_VALUE
            filteredShort[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        return filteredShort
    }

    /**
     * Spektrum-Berechnung mit korrekter Normalisierung für Wasserfall-Anzeige
     */
    private fun computeSpectrum(audioData: ShortArray): DoubleArray {
        val spectrum = DoubleArray(FFT_SIZE / 2)

        if (audioData.isEmpty()) {
            return spectrum
        }

        // Verwende kleinere Audio-Blöcke
        val audioLength = minOf(audioData.size, FFT_SIZE)
        val audioDouble = DoubleArray(FFT_SIZE)

        // Direkte Konvertierung mit besserer Skalierung
        for (i in 0 until audioLength) {
            audioDouble[i] = audioData[i].toDouble() / Short.MAX_VALUE
        }

        // Hamming-Windowing für bessere Spektrum-Qualität
        if (audioLength >= FFT_SIZE) {
            for (i in 0 until FFT_SIZE) {
                val window = 0.54 - 0.46 * cos(2.0 * PI * i / (FFT_SIZE - 1))
                audioDouble[i] *= window
            }
        }

        // FFT durchführen
        val real = audioDouble.copyOf()
        val imag = DoubleArray(FFT_SIZE)
        performFFT(real, imag, FFT_SIZE)

        // KORRIGIERT: Einfache Power-Spektrum-Berechnung OHNE AGC
        for (k in 0 until spectrum.size) {
            val magnitude = sqrt(real[k] * real[k] + imag[k] * imag[k])
            spectrum[k] = magnitude
        }

        // KEINE AGC: Behalte natürliche Signaldynamik bei
        // Entfernt: Globale Normalisierung die als AGC wirkt

        // Debug-Ausgabe für Spektrum-Werte (nur gelegentlich)
        if (frameCounter % 100 == 0) {
            val maxSpectrum = spectrum.maxOrNull() ?: 0.0
            val avgSpectrum = spectrum.average()
            val nonZeroCount = spectrum.count { it > 0.001 }
            println("Spectrum Debug (NO AGC): max=$maxSpectrum, avg=$avgSpectrum, nonZero=$nonZeroCount/${spectrum.size}")
        }

        return spectrum
    }

    /**
     * Radix-2 FFT Implementation
     */
    private fun performFFT(real: DoubleArray, imag: DoubleArray, n: Int) {
        // Bit-reversal
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit

            if (i < j) {
                // Swap real parts
                val tempReal = real[i]
                real[i] = real[j]
                real[j] = tempReal

                // Swap imaginary parts
                val tempImag = imag[i]
                imag[i] = imag[j]
                imag[j] = tempImag
            }
        }

        // FFT computation
        var length = 2
        while (length <= n) {
            val angle = -2.0 * PI / length
            val wlenReal = cos(angle)
            val wlenImag = sin(angle)

            var i = 0
            while (i < n) {
                var wReal = 1.0
                var wImag = 0.0

                for (j in 0 until length / 2) {
                    val u = i + j
                    val v = i + j + length / 2

                    val uReal = real[u]
                    val uImag = imag[u]
                    val vReal = real[v] * wReal - imag[v] * wImag
                    val vImag = real[v] * wImag + imag[v] * wReal

                    real[u] = uReal + vReal
                    imag[u] = uImag + vImag
                    real[v] = uReal - vReal
                    imag[v] = uImag - vImag

                    val tempReal = wReal * wlenReal - wImag * wlenImag
                    wImag = wReal * wlenImag + wImag * wlenReal
                    wReal = tempReal
                }
                i += length
            }
            length *= 2
        }
    }

    /**
     * Spektrum-Historie-Aktualisierung
     */
    private fun updateSpectrumHistory(newSpectrum: DoubleArray) {
        val currentHistory = _spectrumHistory.value.toMutableList()

        // Füge neues Spektrum hinzu
        currentHistory.add(newSpectrum)

        // Behalte nur die letzten Zeitscheiben für Performance
        while (currentHistory.size > MAX_HISTORY_SIZE) {
            currentHistory.removeAt(0)
        }

        // Aktualisiere State
        _spectrumHistory.value = currentHistory

        // Reduzierte Debug-Ausgaben
        if (currentHistory.size % 20 == 0) {
            println("Waterfall: ${currentHistory.size} slices")
        }
    }

    /**
     * Historie zurücksetzen
     */
    fun clearHistory() {
        _spectrumHistory.value = emptyList()
    }

    /**
     * Gibt die gefilterten Audio-Daten für Decoder zurück
     */
    fun getFilteredAudioForDecoding(audioData: ShortArray): ShortArray {
        return applyBandpassFilter(audioData)
    }
}
