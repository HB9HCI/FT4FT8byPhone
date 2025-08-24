package com.ft4ft8byphone.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ft4ft8byphone.protocol.DigitalMessage
import com.ft4ft8byphone.protocol.DigitalMode
import com.ft4ft8byphone.audio.AudioSource
import android.net.Uri
import java.text.SimpleDateFormat
import java.util.*

/**
 * Waterfall spectrum display component - ÜBERARBEITET für FT4/FT8
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaterfallDisplay(
    spectrumData: List<DoubleArray>,
    modifier: Modifier = Modifier,
    frequencyRange: Pair<Double, Double> = Pair(200.0, 3000.0)
) {
    var sensitivity by remember { mutableFloatStateOf(0.2f) } // Reduzierte Grundempfindlichkeit auf 20%

    Card(
        modifier = modifier,
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(8.dp)
        ) {
            // Header mit Empfindlichkeitsregler
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Waterfall",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.width(80.dp) // BEGRENZT: Feste Breite für Text
                )

                // Empfindlichkeitsregler (0-100%) - MAXIMAL BREITER
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp) // REDUZIERT: war 8.dp
                ) {
                    Slider(
                        value = sensitivity,
                        onValueChange = { sensitivity = it },
                        valueRange = 0.0f..1.0f,
                        modifier = Modifier.weight(1f) // DYNAMISCH: Nutzt verfügbaren Platz maximal
                    )
                    Text(
                        text = "${(sensitivity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.width(30.dp) // VERKÜRZT: war 35.dp
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(Color.Black)
            ) {
                if (spectrumData.isNotEmpty()) {
                    drawWaterfall(
                        spectrumData = spectrumData,
                        frequencyRange = frequencyRange,
                        sensitivity = sensitivity * 0.2f // Weitere Reduzierung um Faktor 5
                    )
                }
            }

            // Frequenz-Skala
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${frequencyRange.first.toInt()} Hz", fontSize = 10.sp, color = Color.White)
                Text("${((frequencyRange.first + frequencyRange.second) / 2).toInt()} Hz", fontSize = 10.sp, color = Color.White)
                Text("${frequencyRange.second.toInt()} Hz", fontSize = 10.sp, color = Color.White)
            }
        }
    }
}

private fun DrawScope.drawWaterfall(
    spectrumData: List<DoubleArray>,
    frequencyRange: Pair<Double, Double>,
    sensitivity: Float = 1.0f
) {
    val width = size.width
    val height = size.height

    // DEBUG: Prüfe ob Spektrumdaten ankommen
    if (spectrumData.isEmpty()) {
        println("DEBUG Waterfall: NO SPECTRUM DATA")
        return
    }

    println("DEBUG Waterfall: ${spectrumData.size} time slices, first slice size: ${spectrumData.firstOrNull()?.size ?: 0}")

    // Prüfe Spektrumdaten-Inhalt
    val firstSpectrum = spectrumData.firstOrNull()
    if (firstSpectrum != null) {
        val maxValue = firstSpectrum.maxOrNull() ?: 0.0
        val avgValue = firstSpectrum.average()
        println("DEBUG Waterfall: First spectrum - max=$maxValue, avg=$avgValue")

        // KORRIGIERT: Verwende die tatsächliche FFT-Größe aus den Daten
        val actualFftSize = firstSpectrum.size * 2 // Spektrum ist die Hälfte der FFT-Größe
        val sampleRate = 12000.0

        println("DEBUG Waterfall: Using FFT size: $actualFftSize, Sample rate: $sampleRate")

        // Berechne Frequenz-Bins für den interessanten Bereich (200-3000 Hz)
        val minFreqBin = ((frequencyRange.first / sampleRate) * actualFftSize).toInt()
        val maxFreqBin = ((frequencyRange.second / sampleRate) * actualFftSize).toInt().coerceAtMost(firstSpectrum.size - 1)
        val usefulBins = maxFreqBin - minFreqBin

        println("DEBUG Waterfall: Freq bins - min: $minFreqBin, max: $maxFreqBin, useful: $usefulBins")

        if (usefulBins <= 0) {
            println("DEBUG Waterfall: Invalid frequency range, drawing test pattern")
            drawTestPattern(width, height)
            return
        }
    }

    // Zeige nur die letzten N Zeitscheiben für Echtzeitverhalten
    val maxTimeSlices = 100
    val displayData = if (spectrumData.size > maxTimeSlices) {
        spectrumData.takeLast(maxTimeSlices)
    } else {
        spectrumData
    }

    if (displayData.isEmpty()) return

    // KORRIGIERT: Verwende tatsächliche Spektrumgröße
    val displaySpectrum = displayData.first()
    val actualFftSize = displaySpectrum.size * 2
    val sampleRate = 12000.0

    // Berechne Frequenz-Bins für den interessanten Bereich
    val minFreqBin = ((frequencyRange.first / sampleRate) * actualFftSize).toInt()
    val maxFreqBin = ((frequencyRange.second / sampleRate) * actualFftSize).toInt().coerceAtMost(displaySpectrum.size - 1)
    val usefulBins = (maxFreqBin - minFreqBin).coerceAtLeast(1)

    // Berechne globale Normalisierung über alle relevanten Daten
    // KORRIGIERT: Da WaterfallProcessor bereits auf 0.0-1.0 normalisiert,
    // keine weitere Normalisierung durch globalMax nötig
    val globalMax = 1.0  // Spektrumdaten sind bereits normalisiert

    println("DEBUG Waterfall: Using pre-normalized spectrum data (globalMax = $globalMax)")

    val timeStepHeight = height / displayData.size.coerceAtLeast(1)
    val freqStepWidth = width / usefulBins.coerceAtLeast(1)

    displayData.forEachIndexed { timeIndex, spectrum ->
        val y = height - (timeIndex + 1) * timeStepHeight

        // Nur den relevanten Frequenzbereich zeichnen (oder ganzes Spektrum wenn Bereich ungültig)
        val startBin = if (minFreqBin < spectrum.size) minFreqBin else 0
        val endBin = if (maxFreqBin < spectrum.size) maxFreqBin else spectrum.size - 1

        for (binIndex in startBin..endBin) {
            val freqIndex = binIndex - startBin
            val x = (freqIndex * freqStepWidth).toFloat()

            // KORRIGIERT: Verwende Spektrumwerte OHNE AGC - natürliche Magnitude-Werte
            val rawValue = spectrum[binIndex]
            val normalizedMagnitude = rawValue.coerceIn(0.0, 1.0)

            // DEBUG: Zeige tatsächliche Werte an (nur für erste paar Bins des ersten Zeitindexes)
            if (timeIndex == 0 && freqIndex < 5) {
                println("DEBUG Waterfall (REDUCED SENSITIVITY): timeIndex=$timeIndex, binIndex=$binIndex, freqIndex=$freqIndex, raw=$rawValue, normalized=$normalizedMagnitude, sensitivity=$sensitivity")
            }

            // KORRIGIERT: Nochmals reduzierte Empfindlichkeit - alle Schwellenwerte mit 5 multipliziert + Empfindlichkeitsregler
            val baseSensitivity = 1.0 / sensitivity.toDouble()
            val color = when {
                normalizedMagnitude > (1.0 * baseSensitivity) -> Color.Red     // Sehr starke Signale (war 0.2)
                normalizedMagnitude > (0.5 * baseSensitivity) -> Color.Yellow  // Starke Signale (war 0.1)
                normalizedMagnitude > (0.2 * baseSensitivity) -> Color.Green   // Mittlere Signale (war 0.04)
                normalizedMagnitude > (0.1 * baseSensitivity) -> Color.Cyan    // Schwache Signale (war 0.02)
                normalizedMagnitude > (0.05 * baseSensitivity) -> Color.Blue   // Sehr schwache Signale (war 0.01)
                normalizedMagnitude > (0.01 * baseSensitivity) -> Color.Gray   // Minimum sichtbare Signale (war 0.002)
                else -> Color.Black                                             // Kein Signal
            }

            // KORRIGIERT: Angepasste Alpha-Verstärkung mit Empfindlichkeitsregler
            val alpha = (normalizedMagnitude * 10.0 * sensitivity.toDouble()).coerceIn(0.0, 1.0).toFloat()

            if (alpha > 0.005f) {
                drawRect(
                    color = color.copy(alpha = alpha),
                    topLeft = Offset(x, y.toFloat()),
                    size = androidx.compose.ui.geometry.Size(
                        width = freqStepWidth.toFloat().coerceAtLeast(1f),
                        height = timeStepHeight.toFloat().coerceAtLeast(1f)
                    )
                )
            }
        }
    }

    // Zeichne Frequenz-Markierungen
    drawFrequencyMarkers(frequencyRange, width, height)
}

private fun DrawScope.drawFrequencyMarkers(
    frequencyRange: Pair<Double, Double>,
    width: Float,
    height: Float
) {
    // Typische FT8/FT4 Frequenzen markieren
    val commonFreqs = listOf(1000.0, 1500.0, 2000.0, 2500.0)

    commonFreqs.forEach { freq ->
        if (freq >= frequencyRange.first && freq <= frequencyRange.second) {
            val x = ((freq - frequencyRange.first) /
                    (frequencyRange.second - frequencyRange.first) * width).toFloat()

            drawLine(
                color = Color.White.copy(alpha = 0.3f),
                start = Offset(x, 0f),
                end = Offset(x, height),
                strokeWidth = 1f
            )
        }
    }
}

/**
 * Decoded messages display component
 */
@Composable
fun MessageDisplay(
    messages: List<DigitalMessage>,
    onClearMessages: () -> Unit = {}, // HINZUGEFÜGT: Callback zum Löschen der Nachrichten
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Decoded Messages",
                    style = MaterialTheme.typography.titleMedium
                )

                IconButton(onClick = onClearMessages) { // IMPLEMENTIERT: Ruft den Callback auf
                    Icon(Icons.Default.Clear, contentDescription = "Clear Messages")
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(messages) { message ->
                    MessageItem(message = message)
                }
            }
        }
    }
}

@Composable
private fun MessageItem(message: DigitalMessage) {
    val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    val backgroundColor = when (message.mode) {
        DigitalMode.FT8 -> MaterialTheme.colorScheme.primaryContainer
        DigitalMode.FT4 -> MaterialTheme.colorScheme.secondaryContainer
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(backgroundColor)
            .padding(8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = when (message) {
                    is com.ft4ft8byphone.protocol.CQMessage -> "CQ ${message.callsign} ${message.grid}"
                    is com.ft4ft8byphone.protocol.SignalReportMessage -> "${message.toCallsign} ${message.callsign} ${message.report}"
                    is com.ft4ft8byphone.protocol.Message73 -> "${message.toCallsign} ${message.callsign} 73"
                    else -> message.toString()
                },
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = timeFormat.format(Date(message.timestamp)),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                Text(
                    text = "${message.frequency.toInt()} Hz",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                Text(
                    text = if (message.snr >= 0) "+${message.snr} dB" else "${message.snr} dB",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                Text(
                    text = message.mode.name,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
            }
        }
    }
}

/**
 * Transmission controls component
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransmissionControls(
    selectedMode: DigitalMode,
    onModeChange: (DigitalMode) -> Unit,
    message: String,
    onMessageChange: (String) -> Unit,
    onTransmit: () -> Unit,
    isTransmitting: Boolean,
    nextTransmissionTime: Long,
    myCallsign: String,
    myGrid: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Transmission",
                style = MaterialTheme.typography.titleMedium
            )

            // Mode selection
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    onClick = { onModeChange(DigitalMode.FT8) },
                    label = { Text("FT8") },
                    selected = selectedMode == DigitalMode.FT8
                )
                FilterChip(
                    onClick = { onModeChange(DigitalMode.FT4) },
                    label = { Text("FT4") },
                    selected = selectedMode == DigitalMode.FT4
                )
            }

            // Message input
            OutlinedTextField(
                value = message,
                onValueChange = onMessageChange,
                label = { Text("Message") },
                placeholder = { Text("CQ $myCallsign $myGrid") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = { onMessageChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear")
                    }
                }
            )

            // Quick message buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { onMessageChange("CQ $myCallsign $myGrid") },
                    label = { Text("CQ") }
                )
                AssistChip(
                    onClick = { onMessageChange("$myCallsign DL9ABC +05") },
                    label = { Text("Report") }
                )
                AssistChip(
                    onClick = { onMessageChange("DL9ABC $myCallsign 73") },
                    label = { Text("73") }
                )
            }

            // Transmission button and timing
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onTransmit,
                    enabled = !isTransmitting && message.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isTransmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(if (isTransmitting) "Transmitting..." else "Transmit")
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Next TX:",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                    Text(
                        text = "${(nextTransmissionTime - System.currentTimeMillis()) / 1000}s",
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

/**
 * VU Meter component for audio level display
 */
@Composable
fun VUMeter(
    level: Float,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Audio Level",
                style = MaterialTheme.typography.labelMedium
            )

            LinearProgressIndicator(
                progress = level.coerceIn(0f, 1f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = when {
                    level > 0.8f -> Color.Red
                    level > 0.6f -> Color.Yellow
                    else -> Color.Green
                }
            )

            Text(
                text = "${(level * 100).toInt()}%",
                fontSize = 10.sp
            )
        }
    }
}

/**
 * Configuration panel component
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigurationPanel(
    myCallsign: String,
    onCallsignChange: (String) -> Unit,
    myGrid: String,
    onGridChange: (String) -> Unit,
    frequency: Double,
    onFrequencyChange: (Double) -> Unit,
    signalSource: AudioSource = AudioSource.MICROPHONE,
    onSignalSourceChange: (AudioSource) -> Unit = {},
    selectedFilePath: String? = null,
    onFileSelected: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Dateiauswahl-Launcher
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            onFileSelected(it.toString())
        }
    }

    Card(
        modifier = modifier,
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Configuration",
                style = MaterialTheme.typography.titleMedium
            )

            // Signalquelle-Auswahl
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Signalquelle:",
                    style = MaterialTheme.typography.labelMedium
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        onClick = { onSignalSourceChange(AudioSource.MICROPHONE) },
                        label = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("Mikrofon")
                            }
                        },
                        selected = signalSource == AudioSource.MICROPHONE
                    )
                    FilterChip(
                        onClick = {
                            onSignalSourceChange(AudioSource.FILE)
                            filePickerLauncher.launch("audio/*")
                        },
                        label = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("Datei")
                            }
                        },
                        selected = signalSource == AudioSource.FILE
                    )
                }

                // Zeige ausgewählte Datei an
                if (signalSource == AudioSource.FILE && selectedFilePath != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.AudioFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Ausgewählte Datei:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = selectedFilePath.substringAfterLast("/"),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1
                                )
                            }
                            IconButton(
                                onClick = { filePickerLauncher.launch("audio/*") },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.FolderOpen,
                                    contentDescription = "Andere Datei wählen",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = myCallsign,
                onValueChange = onCallsignChange,
                label = { Text("Callsign") },
                placeholder = { Text("DE1234") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = myGrid,
                onValueChange = onGridChange,
                label = { Text("Grid Square") },
                placeholder = { Text("JO65") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = frequency.toString(),
                onValueChange = {
                    it.toDoubleOrNull()?.let { freq -> onFrequencyChange(freq) }
                },
                label = { Text("Frequency (MHz)") },
                placeholder = { Text("14.074") },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun DrawScope.drawTestPattern(width: Float, height: Float) {
    // Zeichne ein buntes Testmuster um zu beweisen, dass die Darstellung funktioniert
    val colors = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta)

    for (i in 0 until 10) {
        val y = (i * height / 10).toFloat()
        val color = colors[i % colors.size]

        drawRect(
            color = color,
            topLeft = Offset(0f, y),
            size = androidx.compose.ui.geometry.Size(width, height / 10)
        )
    }

    // Zeichne weiße Frequenz-Linien
    for (i in 1 until 4) {
        val x = (i * width / 4).toFloat()
        drawLine(
            color = Color.White,
            start = Offset(x, 0f),
            end = Offset(x, height),
            strokeWidth = 2f
        )
    }
}
