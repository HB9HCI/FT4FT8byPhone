package com.ft4ft8byphone.audio

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Signal source enumeration
 */
enum class AudioSource {
    MICROPHONE,
    FILE
}

/**
 * Audio engine for FT4/FT8 signal processing
 * Handles microphone input and WAV file playback for digital modes
 */
class AudioEngine {

    companion object {
        const val SAMPLE_RATE = 12000 // Standard for FT4/FT8
        const val CHANNEL_CONFIG_IN = AudioFormat.CHANNEL_IN_MONO
        const val CHANNEL_CONFIG_OUT = AudioFormat.CHANNEL_OUT_MONO
        const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        const val BUFFER_SIZE_FACTOR = 4
    }

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var mediaPlayer: MediaPlayer? = null
    private var isRecording = false
    private var isPlaying = false
    private var currentAudioSource = AudioSource.MICROPHONE
    private var currentFileUri: Uri? = null
    private var context: Context? = null

    private val _audioData = MutableStateFlow<ShortArray?>(null)
    val audioData: StateFlow<ShortArray?> = _audioData

    private val _isRecordingState = MutableStateFlow(false)
    val isRecordingState: StateFlow<Boolean> = _isRecordingState

    private val _currentSource = MutableStateFlow(AudioSource.MICROPHONE)
    val currentSource: StateFlow<AudioSource> = _currentSource

    private val bufferSize = AudioRecord.getMinBufferSize(
        SAMPLE_RATE,
        CHANNEL_CONFIG_IN,
        AUDIO_FORMAT
    ) * BUFFER_SIZE_FACTOR

    /**
     * Initialize audio components
     */
    fun initialize(context: Context): Boolean {
        this.context = context
        println("DEBUG AudioEngine: Starting initialization...")
        return try {
            println("DEBUG AudioEngine: Initializing AudioRecord...")
            initializeAudioRecord()
            println("DEBUG AudioEngine: Initializing AudioTrack...")
            initializeAudioTrack()
            println("DEBUG AudioEngine: Initialization completed successfully")
            true
        } catch (e: Exception) {
            println("DEBUG AudioEngine: Initialization failed: ${e.message}")
            e.printStackTrace()
            false
        }
    }

    /**
     * Set audio source (microphone or file)
     */
    fun setAudioSource(source: AudioSource, fileUri: Uri? = null) {
        // Stop current recording/playback
        stopRecording()

        currentAudioSource = source
        currentFileUri = fileUri
        _currentSource.value = source

        when (source) {
            AudioSource.MICROPHONE -> {
                releaseMediaPlayer()
            }
            AudioSource.FILE -> {
                if (fileUri != null && context != null) {
                    initializeMediaPlayer(context!!, fileUri)
                }
            }
        }
    }

    private fun initializeAudioRecord() {
        try {
            println("DEBUG AudioEngine: Creating AudioRecord with bufferSize: $bufferSize")
            val minBufferSize = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                CHANNEL_CONFIG_IN,
                AUDIO_FORMAT
            )
            println("DEBUG AudioEngine: Min buffer size: $minBufferSize, using: $bufferSize")

            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                CHANNEL_CONFIG_IN,
                AUDIO_FORMAT,
                bufferSize
            )

            println("DEBUG AudioEngine: AudioRecord created, state: ${audioRecord?.state}")

            // Überprüfe ob AudioRecord korrekt initialisiert wurde
            audioRecord?.let { record ->
                if (record.state != AudioRecord.STATE_INITIALIZED) {
                    println("DEBUG AudioEngine: AudioRecord initialization failed! State: ${record.state}")
                    throw IllegalStateException("AudioRecord not initialized properly")
                }
            }
        } catch (e: Exception) {
            println("DEBUG AudioEngine: Failed to initialize AudioRecord: ${e.message}")
            e.printStackTrace()
            throw e
        }
    }

    private fun initializeAudioTrack() {
        audioTrack = AudioTrack(
            AudioManager.STREAM_MUSIC,
            SAMPLE_RATE,
            CHANNEL_CONFIG_OUT,
            AUDIO_FORMAT,
            bufferSize,
            AudioTrack.MODE_STREAM
        )
    }

    private fun initializeMediaPlayer(context: Context, uri: Uri) {
        try {
            releaseMediaPlayer()
            mediaPlayer = MediaPlayer().apply {
                setDataSource(context, uri)
                prepareAsync()
                setOnPreparedListener {
                    // MediaPlayer is ready for file playback
                }
                setOnErrorListener { _, _, _ ->
                    // Handle error
                    false
                }
            }
        } catch (e: IOException) {
            // Handle initialization error
        }
    }

    private fun releaseMediaPlayer() {
        mediaPlayer?.release()
        mediaPlayer = null
    }

    /**
     * Start recording/playing audio based on current source
     */
    fun startRecording(scope: CoroutineScope) {
        if (isRecording) return

        when (currentAudioSource) {
            AudioSource.MICROPHONE -> startMicrophoneRecording(scope)
            AudioSource.FILE -> startFilePlayback(scope)
        }
    }

    private fun startMicrophoneRecording(scope: CoroutineScope) {
        println("DEBUG AudioEngine: Starting microphone recording...")
        audioRecord?.let { record ->
            println("DEBUG AudioEngine: AudioRecord state: ${record.state}")
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                println("DEBUG AudioEngine: AudioRecord not initialized properly!")
                return
            }

            try {
                record.startRecording()
                println("DEBUG AudioEngine: AudioRecord.startRecording() called successfully")
                isRecording = true
                _isRecordingState.value = true

                scope.launch(Dispatchers.IO) {
                    val buffer = ShortArray(bufferSize)
                    println("DEBUG AudioEngine: Starting recording loop with buffer size: $bufferSize")

                    while (isRecording) {
                        val bytesRead = record.read(buffer, 0, buffer.size)
                        if (bytesRead > 0) {
                            println("DEBUG AudioEngine: Read $bytesRead audio samples from microphone")
                            val audioData = buffer.copyOf(bytesRead)
                            withContext(Dispatchers.Main) {
                                _audioData.value = audioData
                            }
                        } else {
                            println("DEBUG AudioEngine: No audio data read (bytesRead: $bytesRead)")
                        }
                    }
                }
            } catch (e: Exception) {
                println("DEBUG AudioEngine: Error starting microphone recording: ${e.message}")
                e.printStackTrace()
            }
        } ?: run {
            println("DEBUG AudioEngine: AudioRecord is null, cannot start recording!")
        }
    }

    private fun startFilePlayback(scope: CoroutineScope) {
        if (currentFileUri == null || context == null) {
            println("DEBUG: No file URI or context available for playback")
            return
        }

        isRecording = true
        _isRecordingState.value = true

        scope.launch(Dispatchers.IO) {
            try {
                // Lese WAV-Datei direkt für Verarbeitung
                context?.contentResolver?.openInputStream(currentFileUri!!)?.use { inputStream ->
                    println("DEBUG: Starting WAV file processing from ${currentFileUri}")

                    // Lese WAV-Header (vereinfacht - nimm an dass es 16-bit PCM ist)
                    val headerBuffer = ByteArray(44)
                    inputStream.read(headerBuffer)

                    // Parse WAV header um Samplerate und Format zu bestätigen
                    val sampleRate = bytesToInt(headerBuffer, 24)
                    val bitsPerSample = bytesToShort(headerBuffer, 34).toInt()
                    val channels = bytesToShort(headerBuffer, 22).toInt()

                    println("DEBUG: WAV file - Sample rate: $sampleRate, Bits: $bitsPerSample, Channels: $channels")

                    // Lese Audio-Daten in Chunks
                    val chunkSize = bufferSize * 2 // 2 bytes per sample für 16-bit
                    val byteBuffer = ByteArray(chunkSize)

                    while (isRecording) {
                        val bytesRead = inputStream.read(byteBuffer)
                        if (bytesRead <= 0) {
                            println("DEBUG: End of WAV file reached")
                            break
                        }

                        // Konvertiere bytes zu shorts für Audio-Verarbeitung
                        val audioSamples = ShortArray(bytesRead / 2)
                        for (i in audioSamples.indices) {
                            val byteIndex = i * 2
                            if (byteIndex + 1 < bytesRead) {
                                // Little-endian 16-bit samples
                                audioSamples[i] = ((byteBuffer[byteIndex + 1].toInt() shl 8) or
                                        (byteBuffer[byteIndex].toInt() and 0xFF)).toShort()
                            }
                        }

                        // Sende echte Audio-Daten zur Verarbeitung
                        withContext(Dispatchers.Main) {
                            _audioData.value = audioSamples
                        }

                        // Simuliere Echtzeit-Wiedergabe basierend auf Sample-Rate
                        val delayMs = (audioSamples.size * 1000L) / sampleRate
                        kotlinx.coroutines.delay(delayMs)
                    }
                }
            } catch (e: Exception) {
                println("DEBUG: Error processing WAV file: ${e.message}")
                e.printStackTrace()
            } finally {
                withContext(Dispatchers.Main) {
                    isRecording = false
                    _isRecordingState.value = false
                    println("DEBUG: WAV file playback finished")
                }
            }
        }
    }

    /**
     * Stop recording audio
     */
    fun stopRecording() {
        if (!isRecording) return

        isRecording = false
        _isRecordingState.value = false
        audioRecord?.stop()
    }

    /**
     * Play audio through speaker
     */
    fun playAudio(audioData: ShortArray) {
        audioTrack?.let { track ->
            if (!isPlaying) {
                isPlaying = true
                track.play()
                track.write(audioData, 0, audioData.size)
                track.stop()
                isPlaying = false
            }
        }
    }

    /**
     * Release audio resources
     */
    fun release() {
        stopRecording()
        audioRecord?.release()
        audioTrack?.release()
        audioRecord = null
        audioTrack = null
    }

    /**
     * Get current audio level for VU meter
     */
    fun getAudioLevel(audioData: ShortArray): Float {
        if (audioData.isEmpty()) return 0f

        var sum = 0.0
        for (sample in audioData) {
            sum += sample * sample
        }
        val rms = kotlin.math.sqrt(sum / audioData.size)
        return (rms / Short.MAX_VALUE).toFloat()
    }

    // Hilfsfunktionen für WAV-Header-Parsing
    private fun bytesToInt(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun bytesToShort(bytes: ByteArray, offset: Int): Short {
        return ((bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8)).toShort()
    }
}
