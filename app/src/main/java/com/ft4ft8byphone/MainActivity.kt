package com.ft4ft8byphone

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ft4ft8byphone.audio.AudioEngine
import com.ft4ft8byphone.audio.AudioSource
import com.ft4ft8byphone.ft4decoder.FT4Decoder
import com.ft4ft8byphone.ft4encoder.FT4Encoder
import com.ft4ft8byphone.ft8decoder.FT8Decoder
import com.ft4ft8byphone.ft8encoder.FT8Encoder
import com.ft4ft8byphone.protocol.*
import com.ft4ft8byphone.ui.*
import com.ft4ft8byphone.featuremain.waterfall.WaterfallProcessor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: FT4FT8ViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.RECORD_AUDIO] == true) {
            viewModel.initializeAudio(this@MainActivity)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize ViewModel with context for SharedPreferences
        viewModel.initialize(this)

        // Check and request permissions
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
        } else {
            viewModel.initializeAudio(this)
        }

        setContent {
            FT4FT8Theme {
                FT4FT8Screen(viewModel = viewModel)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        viewModel.cleanup()
    }
}

@Composable
fun FT4FT8Screen(viewModel: FT4FT8ViewModel) {
    val uiState by viewModel.uiState.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Configuration Panel
        ConfigurationPanel(
            myCallsign = uiState.myCallsign,
            onCallsignChange = viewModel::updateCallsign,
            myGrid = uiState.myGrid,
            onGridChange = viewModel::updateGrid,
            frequency = uiState.frequency,
            onFrequencyChange = viewModel::updateFrequency,
            signalSource = uiState.audioSource,
            onSignalSourceChange = { source ->
                if (source == AudioSource.FILE) {
                    // File will be selected via launcher in ConfigurationPanel
                    viewModel.setAudioSource(source)
                } else {
                    viewModel.setAudioSource(source)
                }
            },
            selectedFilePath = uiState.selectedFilePath,
            onFileSelected = { filePath ->
                viewModel.setAudioSource(AudioSource.FILE, filePath)
            },
            modifier = Modifier.fillMaxWidth()
        )

        // Audio Level Monitor
        VUMeter(
            level = uiState.audioLevel,
            modifier = Modifier.fillMaxWidth()
        )

        // Waterfall Display
        WaterfallDisplay(
            spectrumData = uiState.spectrumHistory,
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
        )

        // UMGESTELLT: Decoded Messages Display direkt unter dem Wasserfall
        MessageDisplay(
            messages = uiState.decodedMessages,
            onClearMessages = viewModel::clearMessages, // HINZUGEFÜGT: Callback zum Löschen der Nachrichten
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
        )

        // Transmission Controls am Ende
        TransmissionControls(
            selectedMode = uiState.selectedMode,
            onModeChange = viewModel::selectMode,
            message = uiState.transmitMessage,
            onMessageChange = viewModel::updateTransmitMessage,
            onTransmit = viewModel::transmitMessage,
            isTransmitting = uiState.isTransmitting,
            nextTransmissionTime = uiState.nextTransmissionTime,
            myCallsign = uiState.myCallsign,
            myGrid = uiState.myGrid,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun FT4FT8Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(),
        content = content
    )
}

// ViewModel for managing app state and business logic
class FT4FT8ViewModel : ViewModel() {

    private lateinit var audioEngine: AudioEngine
    private lateinit var ft4Decoder: FT4Decoder
    private lateinit var ft8Decoder: FT8Decoder
    private lateinit var ft4Encoder: FT4Encoder
    private lateinit var ft8Encoder: FT8Encoder
    private lateinit var waterfallProcessor: WaterfallProcessor

    private val _uiState = MutableStateFlow(FT4FT8UiState())
    val uiState: StateFlow<FT4FT8UiState> = _uiState.asStateFlow()

    // SharedPreferences für persistente Speicherung
    private var sharedPreferences: android.content.SharedPreferences? = null

    init {
        // Überwache Spektrum-Historie vom WaterfallProcessor
        // Zugriff auf waterfallProcessor hier ist erst nach initialize() sicher.
        // Wir verschieben diesen launch-Block in die initialize() Methode.
    }

    fun initialize(context: android.content.Context) {
        audioEngine = AudioEngine()
        ft4Decoder = FT4Decoder()
        ft8Decoder = FT8Decoder() // Assuming this needs context based on previous errors
        ft4Encoder = FT4Encoder()
        ft8Encoder = FT8Encoder(context)   // This was the original error source
        waterfallProcessor = WaterfallProcessor() // Assuming no context needed

        // Jetzt, da waterfallProcessor initialisiert ist, können wir den Collector starten.
        viewModelScope.launch {
            waterfallProcessor.spectrumHistory.collect { history ->
                _uiState.value = _uiState.value.copy(spectrumHistory = history)
            }
        }

        println("DEBUG ViewModel: Initializing with context...")
        sharedPreferences = context.getSharedPreferences("ft4ft8_prefs", android.content.Context.MODE_PRIVATE)
        loadSettings()

        // KRITISCH: Starte Audio-Initialisierung automatisch
        println("DEBUG ViewModel: Auto-starting audio initialization...")
        initializeAudio(context)
    }

    private fun loadSettings() {
        sharedPreferences?.let { prefs ->
            val savedCallsign = prefs.getString("callsign", "DE1234") ?: "DE1234"
            val savedGrid = prefs.getString("grid", "JO65") ?: "JO65"
            val savedFrequency = prefs.getFloat("frequency", 14.074f).toDouble()
            val savedModeOrdinal = prefs.getInt("mode", DigitalMode.FT8.ordinal)
            val savedMode = DigitalMode.values().getOrElse(savedModeOrdinal) { DigitalMode.FT8 }

            _uiState.value = _uiState.value.copy(
                myCallsign = savedCallsign,
                myGrid = savedGrid,
                frequency = savedFrequency,
                selectedMode = savedMode
            )
        }
    }

    private fun saveSettings() {
        sharedPreferences?.edit()?.apply {
            putString("callsign", _uiState.value.myCallsign)
            putString("grid", _uiState.value.myGrid)
            putFloat("frequency", _uiState.value.frequency.toFloat())
            putInt("mode", _uiState.value.selectedMode.ordinal)
            apply()
        }
    }

    fun initializeAudio(context: android.content.Context) {
        println("DEBUG: Initializing audio engine...")
        if (audioEngine.initialize(context)) {
            println("DEBUG: Audio engine initialized successfully")
            startAudioMonitoring()
        } else {
            println("DEBUG: Failed to initialize audio engine!")
        }
    }

    /**
     * Set audio source (microphone or file)
     */
    fun setAudioSource(source: AudioSource, fileUri: String? = null) {
        val uri = fileUri?.let { Uri.parse(it) }
        audioEngine.setAudioSource(source, uri)

        _uiState.value = _uiState.value.copy(
            audioSource = source,
            selectedFilePath = fileUri
        )

        // Save settings
        sharedPreferences?.edit()?.apply {
            putInt("audio_source", source.ordinal)
            putString("selected_file", fileUri)
            apply()
        }

        // Restart audio monitoring with new source
        if (source == AudioSource.FILE && uri != null) {
            println("DEBUG: Switched to file source: $fileUri")
        } else {
            println("DEBUG: Switched to microphone source")
        }

        startAudioMonitoring()
    }

    private fun startAudioMonitoring() {
        println("DEBUG: Starting audio monitoring...")
        viewModelScope.launch {
            println("DEBUG: Calling audioEngine.startRecording...")
            audioEngine.startRecording(viewModelScope)

            println("DEBUG: Setting up audioData collection...")
            // Monitor audio data
            audioEngine.audioData.collect { audioData ->
                audioData?.let { data ->
                    println("DEBUG: Received audio data: ${data.size} samples")
                    // Update audio level
                    val level = audioEngine.getAudioLevel(data)
                    _uiState.value = _uiState.value.copy(audioLevel = level)

                    // Process for decoding
                    processAudioForDecoding(data)
                } ?: run {
                    println("DEBUG: Received null audio data")
                }
            }
        }
    }

    private suspend fun processAudioForDecoding(audioData: ShortArray) {
        val currentState = _uiState.value

        // DEBUG: Prüfe eingehende Audio-Daten
        if (audioData.isNotEmpty()) {
            val audioLevel = audioData.maxByOrNull { kotlin.math.abs(it.toInt()) }?.let { kotlin.math.abs(it.toInt()) } ?: 0
            println("DEBUG: Audio processing - ${audioData.size} samples, max level: $audioLevel")
        }

        // VEREINFACHT: Nutze WaterfallProcessor für alle Spektrum-Funktionen
        waterfallProcessor.processAudioForWaterfall(audioData)

        // Hole gefilterte Audio-Daten für Dekodierung
        val filteredAudioData = waterfallProcessor.getFilteredAudioForDecoding(audioData)

        // DEBUG: Prüfe gefilterte Audio-Daten
        if (filteredAudioData.isNotEmpty()) {
            val filteredLevel = filteredAudioData.maxByOrNull { kotlin.math.abs(it.toInt()) }?.let { kotlin.math.abs(it.toInt()) } ?: 0
            println("DEBUG: Filtered audio - ${filteredAudioData.size} samples, max level: $filteredLevel")
        }

        val baseFrequency = currentState.frequency * 1_000_000 // Convert MHz to Hz
        println("DEBUG: Decoding at frequency: ${baseFrequency}Hz, mode: ${currentState.selectedMode}")

        // KORRIGIERT: Dekodiere nur den aktuell ausgewählten Modus
        val allNewMessages = when (currentState.selectedMode) {
            DigitalMode.FT8 -> {
                println("DEBUG: Decoding FT8 signals only")
                ft8Decoder.decodeSignals(filteredAudioData, baseFrequency)
            }
            DigitalMode.FT4 -> {
                println("DEBUG: Decoding FT4 signals only")
                ft4Decoder.decodeSignals(filteredAudioData, baseFrequency)
            }
        }

        println("DEBUG: Decoded ${currentState.selectedMode.name} messages: ${allNewMessages.size}")

        // Update UI with new messages
        if (allNewMessages.isNotEmpty()) {
            println("DEBUG: Adding ${allNewMessages.size} new ${currentState.selectedMode.name} messages to UI")
            _uiState.value = currentState.copy(
                decodedMessages = (currentState.decodedMessages + allNewMessages).takeLast(100)
            )
        }
    }

    fun updateCallsign(callsign: String) {
        _uiState.value = _uiState.value.copy(myCallsign = callsign.uppercase())
        saveSettings()
    }

    fun updateGrid(grid: String) {
        _uiState.value = _uiState.value.copy(myGrid = grid.uppercase())
        saveSettings()
    }

    fun updateFrequency(frequency: Double) {
        _uiState.value = _uiState.value.copy(frequency = frequency)
        saveSettings()
    }

    fun selectMode(mode: DigitalMode) {
        val currentState = _uiState.value
        val newFrequency = when (mode) {
            DigitalMode.FT8 -> 14.074 // Standard FT8 Frequenz (MHz)
            DigitalMode.FT4 -> 14.080 // Standard FT4 Frequenz (MHz)
        }
        _uiState.value = currentState.copy(
            selectedMode = mode,
            frequency = newFrequency
        )
        saveSettings()
    }

    fun updateTransmitMessage(message: String) {
        _uiState.value = _uiState.value.copy(transmitMessage = message.uppercase())
    }

    fun transmitMessage() {
        val currentState = _uiState.value
        if (currentState.isTransmitting || currentState.transmitMessage.isBlank()) return

        viewModelScope.launch {
            _uiState.value = currentState.copy(isTransmitting = true)

            try {
                val audioData = when (currentState.selectedMode) {
                    DigitalMode.FT8 -> ft8Encoder.encodeMessage(
                        currentState.transmitMessage,
                        1500.0 // Base audio frequency
                    )
                    DigitalMode.FT4 -> ft4Encoder.encodeMessage(
                        currentState.transmitMessage,
                        1500.0
                    )
                }

                // Play encoded audio
                audioEngine.playAudio(audioData)

            } finally {
                _uiState.value = _uiState.value.copy(isTransmitting = false)
            }
        }
    }

    /**
     * Clear all decoded messages
     */
    fun clearMessages() {
        println("DEBUG: Clearing all decoded messages")
        _uiState.value = _uiState.value.copy(decodedMessages = emptyList())
    }

    fun cleanup() {
        audioEngine.release()
    }
}

// UI State data class
data class FT4FT8UiState(
    val myCallsign: String = "DE1234",
    val myGrid: String = "JO65",
    val frequency: Double = 14.074, // MHz
    val selectedMode: DigitalMode = DigitalMode.FT8,
    val transmitMessage: String = "",
    val isTransmitting: Boolean = false,
    val audioLevel: Float = 0f,
    val decodedMessages: List<DigitalMessage> = emptyList(),
    val spectrumHistory: List<DoubleArray> = emptyList(),
    val nextTransmissionTime: Long = System.currentTimeMillis() + 15000,
    val audioSource: AudioSource = AudioSource.MICROPHONE,
    val selectedFilePath: String? = null
)
