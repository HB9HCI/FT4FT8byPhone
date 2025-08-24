package com.ft4ft8byphone.protocol

import java.util.*

/**
 * Common protocol definitions for FT4 and FT8 digital modes
 */

/**
 * Base class for FT4/FT8 messages
 */
sealed class DigitalMessage {
    abstract val callsign: String
    abstract val timestamp: Long
    abstract val frequency: Double
    abstract val snr: Int
    abstract val mode: DigitalMode
}

/**
 * Digital mode types
 */
enum class DigitalMode {
    FT4, FT8
}

/**
 * CQ message for calling CQ
 */
data class CQMessage(
    override val callsign: String,
    val grid: String,
    override val timestamp: Long = System.currentTimeMillis(),
    override val frequency: Double,
    override val snr: Int,
    override val mode: DigitalMode
) : DigitalMessage()

/**
 * Response to CQ call
 */
data class CQResponseMessage(
    val callingCallsign: String,
    override val callsign: String,
    val grid: String,
    override val timestamp: Long = System.currentTimeMillis(),
    override val frequency: Double,
    override val snr: Int,
    override val mode: DigitalMode
) : DigitalMessage()

/**
 * Signal report message
 */
data class SignalReportMessage(
    val toCallsign: String,
    override val callsign: String,
    val report: String, // e.g., "+05", "-12"
    override val timestamp: Long = System.currentTimeMillis(),
    override val frequency: Double,
    override val snr: Int,
    override val mode: DigitalMode
) : DigitalMessage()

/**
 * 73 message (end of QSO)
 */
data class Message73(
    val toCallsign: String,
    override val callsign: String,
    override val timestamp: Long = System.currentTimeMillis(),
    override val frequency: Double,
    override val snr: Int,
    override val mode: DigitalMode
) : DigitalMessage()

/**
 * Raw decoded message
 */
data class RawMessage(
    val text: String,
    override val callsign: String = "",
    override val timestamp: Long = System.currentTimeMillis(),
    override val frequency: Double,
    override val snr: Int,
    override val mode: DigitalMode
) : DigitalMessage()

/**
 * Protocol constants and utilities
 */
object ProtocolConstants {

    // FT4 specific constants
    const val FT4_SYMBOL_RATE = 20.833 // symbols per second
    const val FT4_MESSAGE_LENGTH = 15.0 // seconds
    const val FT4_SYNC_PERIOD = 7.5 // seconds
    const val FT4_FREQUENCY_SPACING = 20.833 // Hz

    // FT8 specific constants
    const val FT8_SYMBOL_RATE = 6.25 // symbols per second
    const val FT8_MESSAGE_LENGTH = 12.64 // seconds
    const val FT8_SYNC_PERIOD = 15.0 // seconds
    const val FT8_FREQUENCY_SPACING = 6.25 // Hz

    // Common constants
    const val MAX_DRIFT = 10.0 // Hz/minute
    const val MIN_SNR = -30 // dB
    const val MAX_SNR = 50 // dB

    /**
     * Standard frequency bands for FT4/FT8
     */
    val STANDARD_FREQUENCIES = mapOf(
        "160m" to 1.840,
        "80m" to 3.573,
        "60m" to 5.357,
        "40m" to 7.074,
        "30m" to 10.136,
        "20m" to 14.074,
        "17m" to 18.100,
        "15m" to 21.074,
        "12m" to 24.915,
        "10m" to 28.074,
        "6m" to 50.313,
        "4m" to 70.091,
        "2m" to 144.174,
        "1.25m" to 222.065,
        "70cm" to 432.065
    )
}

/**
 * Message parser for decoding FT4/FT8 text
 */
class MessageParser {

    companion object {
        private val CQ_PATTERN = Regex("CQ\\s+(\\w+)\\s+(\\w{4})")
        private val CQ_RESPONSE_PATTERN = Regex("(\\w+)\\s+(\\w+)\\s+(\\w{4})")
        private val REPORT_PATTERN = Regex("(\\w+)\\s+(\\w+)\\s+([+-]\\d{2})")
        private val CONFIRM_PATTERN = Regex("(\\w+)\\s+(\\w+)\\s+R([+-]\\d{2})")
        private val SEVENTY_THREE_PATTERN = Regex("(\\w+)\\s+(\\w+)\\s+73")
    }

    fun parseMessage(
        text: String,
        frequency: Double,
        snr: Int,
        mode: DigitalMode
    ): DigitalMessage {
        val trimmed = text.trim()

        // Try to parse different message types
        CQ_PATTERN.find(trimmed)?.let { match ->
            val callsign = match.groupValues[1]
            val grid = match.groupValues[2]
            return CQMessage(callsign, grid, frequency = frequency, snr = snr, mode = mode)
        }

        REPORT_PATTERN.find(trimmed)?.let { match ->
            val toCallsign = match.groupValues[1]
            val fromCallsign = match.groupValues[2]
            val report = match.groupValues[3]
            return SignalReportMessage(
                toCallsign, fromCallsign, report,
                frequency = frequency, snr = snr, mode = mode
            )
        }

        SEVENTY_THREE_PATTERN.find(trimmed)?.let { match ->
            val toCallsign = match.groupValues[1]
            val fromCallsign = match.groupValues[2]
            return Message73(
                toCallsign, fromCallsign,
                frequency = frequency, snr = snr, mode = mode
            )
        }

        CQ_RESPONSE_PATTERN.find(trimmed)?.let { match ->
            val callingCallsign = match.groupValues[1]
            val respondingCallsign = match.groupValues[2]
            val grid = match.groupValues[3]
            return CQResponseMessage(
                callingCallsign, respondingCallsign, grid,
                frequency = frequency, snr = snr, mode = mode
            )
        }

        // If no pattern matches, return as raw message
        return RawMessage(
            text = trimmed,
            frequency = frequency,
            snr = snr,
            mode = mode
        )
    }
}

/**
 * Callsign validation utilities
 */
object CallsignValidator {

    private val CALLSIGN_PATTERN = Regex("^[A-Z0-9]{1,3}[0-9][A-Z0-9]{0,3}[A-Z]$")

    fun isValidCallsign(callsign: String): Boolean {
        return CALLSIGN_PATTERN.matches(callsign.uppercase())
    }

    fun formatCallsign(callsign: String): String {
        return callsign.uppercase().trim()
    }
}

/**
 * Grid square utilities for location encoding
 */
object GridSquareUtils {

    private val GRID_PATTERN = Regex("^[A-R]{2}[0-9]{2}([A-X]{2})?$")

    fun isValidGrid(grid: String): Boolean {
        return GRID_PATTERN.matches(grid.uppercase())
    }

    fun formatGrid(grid: String): String {
        return grid.uppercase().trim()
    }

    /**
     * Calculate distance between two grid squares (simplified)
     */
    fun calculateDistance(grid1: String, grid2: String): Double {
        // Simplified distance calculation
        // In a real implementation, this would use proper great circle distance
        return 0.0 // Placeholder
    }
}
