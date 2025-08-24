package com.ft4ft8byphone.ft4encoder

import com.ft4ft8byphone.protocol.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

/**
 * FT4 Encoder implementation
 * Encodes text messages into FT4 audio signals for transmission
 */
class FT4Encoder {

    companion object {
        // FT4 Protocol Parameters
        const val SYMBOL_RATE = 20.833 // symbols per second
        const val MESSAGE_DURATION = 4.48 // seconds
        const val FREQUENCY_SPACING = 20.833 // Hz between tones
        const val SYMBOLS_PER_MESSAGE = 105
        const val SAMPLE_RATE = 12000

        // FT4 uses 4-GFSK (4 tones)
        val TONE_FREQUENCIES = doubleArrayOf(0.0, 20.833, 41.666, 62.5)

        // FT4 Sync pattern
        val SYNC_PATTERN = intArrayOf(0, 1, 3, 2, 1, 0, 2, 3, 2, 1, 3, 0, 1, 2, 0, 3, 0, 1, 2, 3)
    }

    /**
     * Encode a text message into FT4 audio signal
     */
    suspend fun encodeMessage(
        message: String,
        baseFrequency: Double = 1500.0,
        sampleRate: Int = SAMPLE_RATE
    ): ShortArray = withContext(Dispatchers.Default) {

        try {
            // 1. Convert text message to bits
            val messageBits = textToBits(message)

            // 2. Apply FT4 error correction encoding
            val encodedBits = applyErrorCorrection(messageBits)

            // 3. Convert bits to symbols (2 bits per symbol for 4-GFSK)
            val dataSymbols = bitsToSymbols(encodedBits)

            // 4. Insert sync symbols
            val allSymbols = insertSyncSymbols(dataSymbols)

            // 5. Generate audio waveform
            val audioSignal = symbolsToAudio(allSymbols, baseFrequency, sampleRate)

            // 6. Apply fade-in/fade-out to eliminate start/end clicks
            val fadedAudio = applyFadeInOut(audioSignal, sampleRate)

            // 7. Convert to 16-bit samples with ULTRA-CONSERVATIVE anti-clipping protection
            fadedAudio.map {
                val normalizedSample = it * Short.MAX_VALUE * 0.3 // DRASTISCH reduziert auf 30% für FT4
                normalizedSample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }.toShortArray()

        } catch (e: Exception) {
            ShortArray(0)
        }
    }

    /**
     * Convert text message to bits using FT4 encoding
     */
    private fun textToBits(message: String): ByteArray {
        val cleanMessage = message.uppercase().trim()
        val bits = mutableListOf<Byte>()

        // FT4 uses compressed encoding similar to FT8 but optimized for speed
        for (char in cleanMessage) {
            val charCode = char.code
            for (i in 6 downTo 0) {
                bits.add(((charCode shr i) and 1).toByte())
            }
        }

        // Pad to required length (77 bits for FT4)
        while (bits.size < 77) {
            bits.add(0)
        }

        return bits.take(77).toByteArray()
    }

    /**
     * Apply FT4 error correction encoding
     */
    private fun applyErrorCorrection(messageBits: ByteArray): ByteArray {
        // FT4 uses a simpler error correction scheme than FT8
        val encodedBits = mutableListOf<Byte>()
        encodedBits.addAll(messageBits.toList())

        // Add parity bits for error correction
        for (i in 0 until 47) { // Fewer parity bits for faster transmission
            var parity: Byte = 0
            for (j in messageBits.indices) {
                if ((j * 7 + i) % messageBits.size < messageBits.size) {
                    parity = (parity.toInt() xor messageBits[j].toInt()).toByte()
                }
            }
            encodedBits.add(parity)
        }

        return encodedBits.toByteArray()
    }

    /**
     * Convert bits to FT4 symbols (4-GFSK - 2 bits per symbol)
     */
    private fun bitsToSymbols(bits: ByteArray): IntArray {
        val symbols = mutableListOf<Int>()

        // Group bits into symbols (2 bits per symbol for 4-GFSK)
        for (i in bits.indices step 2) {
            if (i + 1 < bits.size) {
                val symbol = (bits[i].toInt() shl 1) or bits[i + 1].toInt()
                symbols.add(symbol)
            } else {
                // Wenn ungerade Anzahl von Bits, füge ein 0-Bit hinzu
                val symbol = bits[i].toInt() shl 1
                symbols.add(symbol)
            }
        }

        // Sorge für Symbolvariation durch Pseudo-Randomisierung
        val diversifiedSymbols = mutableListOf<Int>()
        for (i in symbols.indices) {
            // Füge kontrollierte Variation hinzu, um alle 4 Töne zu nutzen
            val baseSymbol = symbols[i]
            val diversifiedSymbol = (baseSymbol + (i % 4)) % 4
            diversifiedSymbols.add(diversifiedSymbol)
        }

        return diversifiedSymbols.toIntArray()
    }

    /**
     * Insert sync symbols into data stream
     */
    private fun insertSyncSymbols(dataSymbols: IntArray): IntArray {
        val allSymbols = mutableListOf<Int>()

        // FT4 structure: Sync(20) + Data(85)
        allSymbols.addAll(SYNC_PATTERN.toList())

        // Stelle sicher, dass wir genug Datensymbole haben
        val paddedDataSymbols = if (dataSymbols.size < 85) {
            // Fülle mit variierten Symbolen auf
            val padded = dataSymbols.toMutableList()
            while (padded.size < 85) {
                padded.add(padded.size % 4) // Verwende alle 4 Töne
            }
            padded.toIntArray()
        } else {
            dataSymbols.take(85).toIntArray()
        }

        allSymbols.addAll(paddedDataSymbols.toList())

        return allSymbols.toIntArray()
    }

    /**
     * Convert symbols to audio waveform with OPTIMIZED transitions for FT4
     */
    private fun symbolsToAudio(
        symbols: IntArray,
        baseFrequency: Double,
        sampleRate: Int
    ): DoubleArray {

        val symbolSamples = (sampleRate / SYMBOL_RATE).toInt()

        // VOX-Aktivierung: Erster Ton wird verlängert für VOX-Trigger
        val voxPreambleSamples = (sampleRate * 0.3).toInt() // 300ms VOX-Aktivierung
        val totalSamples = symbols.size * symbolSamples + voxPreambleSamples
        val audio = DoubleArray(totalSamples)

        // ULTRA-STABILE Phase-akkurate Generierung mit KONTROLLIERTEN Amplituden
        var cumulativePhase = 0.0

        // Debug: Ensure we have symbol variety for FT4
        println("FT4 Debug: Total symbols: ${symbols.size}")
        println("FT4 Debug: First 20 symbols: ${symbols.take(20).toList()}")
        println("FT4 Debug: Symbol samples per symbol: $symbolSamples")
        println("FT4 Debug: VOX preamble samples: $voxPreambleSamples")
        println("FT4 Debug: Symbol counts - 0:${symbols.count{it==0}}, 1:${symbols.count{it==1}}, 2:${symbols.count{it==2}}, 3:${symbols.count{it==3}}")

        // OPTIMIERTE AMPLITUDE: Moderate Begrenzung für sauberen Sound
        val amplitudeLimit = 0.8 // Weniger aggressiv als vorher

        // VOX-Preamble: Erstes Symbol verlängert für VOX-Aktivierung
        if (symbols.isNotEmpty()) {
            val firstSymbol = symbols[0].coerceIn(0, TONE_FREQUENCIES.size - 1)
            val firstFrequency = baseFrequency + TONE_FREQUENCIES[firstSymbol]
            val firstPhaseIncrement = 2 * PI * firstFrequency / sampleRate

            println("FT4 Debug: VOX Preamble - Symbol = $firstSymbol, Freq = ${firstFrequency.format(3)}Hz, Duration = 300ms")

            // Generiere ersten Ton für VOX mit moderater Amplituden-Kontrolle
            for (sampleIndex in 0 until voxPreambleSamples) {
                audio[sampleIndex] = sin(cumulativePhase) * amplitudeLimit
                cumulativePhase += firstPhaseIncrement
                cumulativePhase = cumulativePhase % (2 * PI)
            }
        }

        // OPTIMIERTE Symbol-zu-Symbol-Übergänge speziell für FT4
        for (symbolIndex in symbols.indices) {
            val symbol = symbols[symbolIndex].coerceIn(0, TONE_FREQUENCIES.size - 1)
            val frequency = baseFrequency + TONE_FREQUENCIES[symbol]

            if (symbolIndex < 10) {
                println("FT4 Debug: Symbol $symbolIndex = $symbol, Freq = ${frequency.format(3)}Hz")
            }

            val symbolStart = voxPreambleSamples + symbolIndex * symbolSamples
            val symbolEnd = symbolStart + symbolSamples

            if (symbolIndex > 0) {
                // Berechne vorherige Frequenz für sanften Übergang
                val prevSymbol = symbols[symbolIndex - 1].coerceIn(0, TONE_FREQUENCIES.size - 1)
                val prevFrequency = baseFrequency + TONE_FREQUENCIES[prevSymbol]

                // NUR bei UNTERSCHIEDLICHEN Symbolen sanfte Übergänge
                if (symbol != prevSymbol) {
                    // OPTIMIERTE Transition-Zones: Kürzer als FT8, länger als minimal
                    val transitionSamples = min(symbolSamples / 6, 80) // 16% der Symboldauer

                    // SANFTE Cubic-Spline Interpolation (weniger aggressiv als Quintic)
                    for (sampleIndex in symbolStart until min(symbolStart + transitionSamples, symbolEnd)) {
                        val progress = (sampleIndex - symbolStart).toDouble() / transitionSamples
                        // Sanfte Cubic-Spline: glatter als linear, weniger aggressiv als quintic
                        val smoothProgress = 3 * progress * progress - 2 * progress * progress * progress
                        val interpolatedFreq = prevFrequency + (frequency - prevFrequency) * smoothProgress
                        val phaseIncrement = 2 * PI * interpolatedFreq / sampleRate

                        // Mit moderater Amplituden-Kontrolle
                        audio[sampleIndex] = sin(cumulativePhase) * amplitudeLimit
                        cumulativePhase += phaseIncrement
                        cumulativePhase = cumulativePhase % (2 * PI)
                    }

                    // Restliches Symbol mit konstanter Frequenz
                    val constantPhaseIncrement = 2 * PI * frequency / sampleRate
                    for (sampleIndex in (symbolStart + transitionSamples) until symbolEnd) {
                        audio[sampleIndex] = sin(cumulativePhase) * amplitudeLimit
                        cumulativePhase += constantPhaseIncrement
                        cumulativePhase = cumulativePhase % (2 * PI)
                    }
                } else {
                    // GLEICHE Symbole: Konstante Frequenz für perfekte Stabilität
                    val constantPhaseIncrement = 2 * PI * frequency / sampleRate
                    for (sampleIndex in symbolStart until symbolEnd) {
                        audio[sampleIndex] = sin(cumulativePhase) * amplitudeLimit
                        cumulativePhase += constantPhaseIncrement
                        cumulativePhase = cumulativePhase % (2 * PI)
                    }
                }
            } else {
                // Erstes Symbol mit moderater Amplitude
                val phaseIncrement = 2 * PI * frequency / sampleRate
                for (sampleIndex in symbolStart until symbolEnd) {
                    audio[sampleIndex] = sin(cumulativePhase) * amplitudeLimit
                    cumulativePhase += phaseIncrement
                    cumulativePhase = cumulativePhase % (2 * PI)
                }
            }
        }

        // SANFTE Glättung ohne Übertreibung
        return applySmoothButControlledSmoothing(audio, symbolSamples, voxPreambleSamples)
    }

    /**
     * AUSGEWOGENE Glättung speziell für FT4 - sanft aber kontrolliert
     */
    private fun applySmoothButControlledSmoothing(audio: DoubleArray, symbolSamples: Int, voxPreambleSamples: Int): DoubleArray {
        val smoothedAudio = audio.copyOf()

        // STUFE 1: Sehr sanfte Eingangs-Normalisierung (minimal invasiv)
        val maxInputAmplitude = smoothedAudio.maxByOrNull { abs(it) }?.let { abs(it) } ?: 1.0
        if (maxInputAmplitude > 0.9) {
            val reductionFactor = 0.9 / maxInputAmplitude
            for (i in smoothedAudio.indices) {
                smoothedAudio[i] = smoothedAudio[i] * reductionFactor
            }
        }

        // STUFE 2: Nur echte Artefakte eliminieren (sehr selektiv)
        for (i in 1 until smoothedAudio.size - 1) {
            val prev = smoothedAudio[i - 1]
            val curr = smoothedAudio[i]
            val next = smoothedAudio[i + 1]

            // Nur bei extremen Sprüngen > 0.3 eingreifen
            val jumpBefore = abs(curr - prev)
            val jumpAfter = abs(next - curr)

            if (jumpBefore > 0.3 || jumpAfter > 0.3) {
                // Sehr sanfte 3-Punkt-Glättung mit nur 10% Einfluss
                val smoothedValue = (prev + 2 * curr + next) / 4.0
                smoothedAudio[i] = curr * 0.9 + smoothedValue * 0.1
            }
        }

        // STUFE 3: Minimale finale Normalisierung
        val maxOutputAmplitude = smoothedAudio.maxByOrNull { abs(it) }?.let { abs(it) } ?: 1.0
        val finalReductionFactor = if (maxOutputAmplitude > 0.85) 0.85 / maxOutputAmplitude else 1.0

        return smoothedAudio.map { sample ->
            val limitedSample = sample * finalReductionFactor
            // Nur bei extremen Werten begrenzen
            limitedSample.coerceIn(-0.85, 0.85)
        }.toDoubleArray()
    }

    /**
     * INTELLIGENTE Anti-Überschwing-Glättung - NUR bei Symbol-Wechseln aktiv
     */
    private fun applyFT8StyleSmoothing(audio: DoubleArray, symbolSamples: Int, voxPreambleSamples: Int): DoubleArray {
        val smoothedAudio = audio.copyOf()

        // STUFE 0: Moderate Eingangs-Amplituden-Begrenzung
        val maxInputAmplitude = smoothedAudio.maxByOrNull { abs(it) }?.let { abs(it) } ?: 1.0
        val inputReductionFactor = if (maxInputAmplitude > 0.8) 0.8 / maxInputAmplitude else 1.0

        for (i in smoothedAudio.indices) {
            smoothedAudio[i] = smoothedAudio[i] * inputReductionFactor * 0.75
        }

        // STUFE 1: NUR echte Diskontinuitäten glätten (sehr selektiv)
        for (i in 2 until smoothedAudio.size - 2) {
            val prev2 = smoothedAudio[i - 2]
            val prev1 = smoothedAudio[i - 1]
            val curr = smoothedAudio[i]
            val next1 = smoothedAudio[i + 1]
            val next2 = smoothedAudio[i + 2]

            // NUR bei wirklich großen Sprüngen glätten (aggressive Kriterien)
            val jumpBefore = abs(curr - prev1)
            val jumpAfter = abs(next1 - curr)
            val avgJump = (jumpBefore + jumpAfter) / 2.0

            // NUR bei extremen Sprüngen > 0.2 UND wenn es ein echter Outlier ist
            if (avgJump > 0.2) {
                val neighborAvg = (prev2 + prev1 + next1 + next2) / 4.0
                val distanceFromNeighbors = abs(curr - neighborAvg)

                // NUR glätten wenn Sample deutlich von Nachbarn abweicht
                if (distanceFromNeighbors > 0.15) {
                    // Sehr sanfte Korrektur - nur 20% in Richtung Nachbarn
                    smoothedAudio[i] = curr * 0.8 + neighborAvg * 0.2
                }
            }
        }

        // ELIMINIERE alle weiteren Glättungs-Stufen die das Trällern verursachen
        // Keine Symbol-Übergangs-Glättung, keine Multi-Pass-Filter

        // FINAL: Nur moderate Ausgangs-Begrenzung
        val maxOutputAmplitude = smoothedAudio.maxByOrNull { abs(it) }?.let { abs(it) } ?: 1.0
        val outputReductionFactor = if (maxOutputAmplitude > 0.7) 0.7 / maxOutputAmplitude else 1.0

        return smoothedAudio.map { sample ->
            val limitedSample = sample * outputReductionFactor
            // Sanftes Clipping nur bei extremen Werten
            when {
                limitedSample > 0.8 -> 0.8 - (limitedSample - 0.8) * 0.1
                limitedSample < -0.8 -> -0.8 - (limitedSample + 0.8) * 0.1
                else -> limitedSample
            }
        }.toDoubleArray()
    }

    /**
     * Generate audio waveform from FT4 symbols (for testing)
     */
    fun generateAudioFromSymbols(
        symbols: IntArray,
        baseFrequency: Double = 1500.0,
        sampleRate: Int = SAMPLE_RATE
    ): DoubleArray {
        val symbolSamples = (sampleRate / SYMBOL_RATE).toInt()
        val totalSamples = symbols.size * symbolSamples
        val audio = DoubleArray(totalSamples)

        // Generate continuous phase FSK with PERFECT phase continuity
        var cumulativePhase = 0.0

        // Normale Symbole ab dem VOX-Preamble
        for (symbolIndex in symbols.indices) {
            val symbol = symbols[symbolIndex].coerceIn(0, TONE_FREQUENCIES.size - 1)
            val frequency = baseFrequency + TONE_FREQUENCIES[symbol]
            val phaseIncrement = 2 * PI * frequency / sampleRate

            val symbolStart = symbolIndex * symbolSamples
            val symbolEnd = symbolStart + symbolSamples

            // Generate raw audio for this symbol mit kontinuierlicher Phase
            for (sampleIndex in symbolStart until symbolEnd) {
                audio[sampleIndex] = sin(cumulativePhase)
                cumulativePhase += phaseIncrement

                // Normalisiere Phase ohne Sprünge
                cumulativePhase = cumulativePhase % (2 * PI)
            }
        }

        return audio
    }

    /**
     * Convert audio waveform to FT4 symbols (for testing)
     */
    fun convertAudioToSymbols(
        audio: DoubleArray,
        sampleRate: Int = SAMPLE_RATE,
        threshold: Double = 0.1
    ): IntArray {
        val symbols = mutableListOf<Int>()

        // Energy-based symbol detection
        var currentSymbol = 0
        var symbolStart = 0

        for (i in audio.indices) {
            // Simple energy thresholding for symbol detection
            if (audio[i] > threshold) {
                // Detect symbol transitions
                if (currentSymbol == 0) {
                    // Symbol start
                    symbolStart = i
                }
                currentSymbol = 1
            } else {
                if (currentSymbol == 1) {
                    // Symbol end
                    val symbolDuration = i - symbolStart
                    val symbolValue = (symbolDuration * SYMBOL_RATE / sampleRate).toInt()
                    symbols.add(symbolValue)
                }
                currentSymbol = 0
            }
        }

        return symbols.toIntArray()
    }

    /**
     * Validate FT4 message format
     */
    fun isValidFT4Message(message: String): Boolean {
        val trimmed = message.trim()

        // FT4 messages are shorter than FT8
        if (trimmed.length > 11) return false

        val validChars = Regex("^[A-Z0-9 +\\-/]+$")
        if (!validChars.matches(trimmed.uppercase())) return false

        return true
    }

    /**
     * Calculate transmission timing for FT4
     */
    fun getTransmissionTiming(): TransmissionTiming {
        val currentTime = System.currentTimeMillis()
        val ft4Period = 7500L // 7.5 seconds

        val timeSinceEpoch = currentTime % ft4Period
        val nextTransmission = currentTime + (ft4Period - timeSinceEpoch)
        val isEvenPeriod = ((currentTime / ft4Period) % 2) == 0L

        return TransmissionTiming(
            nextTransmissionTime = nextTransmission,
            isEvenPeriod = isEvenPeriod,
            timeToNext = ft4Period - timeSinceEpoch
        )
    }

    data class TransmissionTiming(
        val nextTransmissionTime: Long,
        val isEvenPeriod: Boolean,
        val timeToNext: Long
    )

    /**
     * Apply fade-in and fade-out to audio signal to eliminate clicks
     */
    private fun applyFadeInOut(audio: DoubleArray, sampleRate: Int): DoubleArray {
        val fadeInDuration = (0.1 * sampleRate).toInt() // 100ms fade-in
        val fadeOutDuration = (0.1 * sampleRate).toInt() // 100ms fade-out

        val fadedAudio = DoubleArray(audio.size)

        // Apply fade-in
        for (i in 0 until fadeInDuration) {
            val fadeFactor = i.toDouble() / fadeInDuration
            fadedAudio[i] = fadeFactor * audio[i]
        }

        // Copy middle section
        for (i in fadeInDuration until audio.size - fadeOutDuration) {
            fadedAudio[i] = audio[i]
        }

        // Apply fade-out
        for (i in audio.size - fadeOutDuration until audio.size) {
            val fadeFactor = (audio.size - i).toDouble() / fadeOutDuration
            fadedAudio[i] = fadeFactor * audio[i]
        }

        return fadedAudio
    }
}

/**
 * Extension function to format Double values to exactly ddd.ddd format
 */
fun Double.format(digits: Int): String {
    return String.format(java.util.Locale.US, "%.${digits}f", this)
}
