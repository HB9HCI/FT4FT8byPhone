package com.ft4ft8byphone.dsp

import kotlin.math.*

/**
 * Digital Signal Processing core for FT4/FT8
 * Provides FFT, filtering, and signal analysis functions
 */
class DSPCore {

    companion object {
        const val SAMPLE_RATE = 12000
        const val FFT_SIZE = 2048
        const val FT4_SYMBOL_LENGTH = 0.048 // seconds
        const val FT8_SYMBOL_LENGTH = 0.16 // seconds
    }

    /**
     * Fast Fourier Transform implementation
     */
    class FFT(private val n: Int) {
        private val cosTable = DoubleArray(n / 2)
        private val sinTable = DoubleArray(n / 2)

        init {
            for (i in 0 until n / 2) {
                cosTable[i] = cos(2 * PI * i / n)
                sinTable[i] = sin(2 * PI * i / n)
            }
        }

        fun transform(real: DoubleArray, imag: DoubleArray) {
            if (real.size != n || imag.size != n) {
                throw IllegalArgumentException("Array size must be $n")
            }

            // Bit-reversal permutation
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) {
                    j = j xor bit
                    bit = bit shr 1
                }
                j = j xor bit

                if (i < j) {
                    var temp = real[i]; real[i] = real[j]; real[j] = temp
                    temp = imag[i]; imag[i] = imag[j]; imag[j] = temp
                }
            }

            // Cooley-Tukey FFT
            var length = 2
            while (length <= n) {
                val halfLength = length / 2
                for (i in 0 until n step length) {
                    for (j in 0 until halfLength) {
                        val u = real[i + j]
                        val v = imag[i + j]
                        val x = real[i + j + halfLength]
                        val y = imag[i + j + halfLength]

                        val cosVal = cosTable[j * n / length]
                        val sinVal = sinTable[j * n / length]

                        val tReal = x * cosVal + y * sinVal
                        val tImag = -x * sinVal + y * cosVal

                        real[i + j] = u + tReal
                        imag[i + j] = v + tImag
                        real[i + j + halfLength] = u - tReal
                        imag[i + j + halfLength] = v - tImag
                    }
                }
                length *= 2
            }
        }
    }

    /**
     * Window functions for signal processing
     */
    object WindowFunctions {

        fun hamming(size: Int): DoubleArray {
            val window = DoubleArray(size)
            for (i in 0 until size) {
                window[i] = 0.54 - 0.46 * cos(2 * PI * i / (size - 1))
            }
            return window
        }

        fun blackman(size: Int): DoubleArray {
            val window = DoubleArray(size)
            for (i in 0 until size) {
                val factor = 2 * PI * i / (size - 1)
                window[i] = 0.42 - 0.5 * cos(factor) + 0.08 * cos(2 * factor)
            }
            return window
        }
    }

    /**
     * Bandpass filter for FT4/FT8 frequency ranges
     */
    class BandpassFilter(
        private val sampleRate: Int,
        private val lowFreq: Double,
        private val highFreq: Double
    ) {
        private val nyquist = sampleRate / 2.0
        private val lowNorm = lowFreq / nyquist
        private val highNorm = highFreq / nyquist

        fun apply(signal: DoubleArray): DoubleArray {
            val filtered = DoubleArray(signal.size)
            val fft = FFT(signal.size)
            val real = signal.copyOf()
            val imag = DoubleArray(signal.size)

            fft.transform(real, imag)

            // Apply frequency domain filter
            for (i in real.indices) {
                val freq = i.toDouble() / signal.size
                if (freq < lowNorm || freq > highNorm) {
                    real[i] = 0.0
                    imag[i] = 0.0
                }
            }

            // Inverse FFT (conjugate, transform, conjugate, scale)
            for (i in imag.indices) {
                imag[i] = -imag[i]
            }
            fft.transform(real, imag)
            for (i in real.indices) {
                filtered[i] = real[i] / signal.size
            }

            return filtered
        }
    }

    /**
     * Calculate signal power spectrum
     */
    fun powerSpectrum(signal: ShortArray): DoubleArray {
        val n = FFT_SIZE
        val real = DoubleArray(n)
        val imag = DoubleArray(n)

        // Convert and window the signal
        val window = WindowFunctions.hamming(min(signal.size, n))
        for (i in 0 until min(signal.size, n)) {
            real[i] = signal[i].toDouble() * window[i]
        }

        val fft = FFT(n)
        fft.transform(real, imag)

        // Calculate power spectrum
        val spectrum = DoubleArray(n / 2)
        for (i in 0 until n / 2) {
            spectrum[i] = sqrt(real[i] * real[i] + imag[i] * imag[i])
        }

        return spectrum
    }

    /**
     * Detect peaks in frequency spectrum for signal analysis
     */
    fun detectPeaks(spectrum: DoubleArray, threshold: Double): List<Int> {
        val peaks = mutableListOf<Int>()

        for (i in 1 until spectrum.size - 1) {
            if (spectrum[i] > threshold &&
                spectrum[i] > spectrum[i - 1] &&
                spectrum[i] > spectrum[i + 1]) {
                peaks.add(i)
            }
        }

        return peaks
    }

    /**
     * Convert frequency bin to actual frequency
     */
    fun binToFrequency(bin: Int, fftSize: Int = FFT_SIZE): Double {
        return bin * SAMPLE_RATE.toDouble() / fftSize
    }
}
