package com.ft4ft8byphone.protocol

import android.content.Context

// Der Context wird hier übergeben, falls er später für z.B. String-Ressourcen
// oder andere Android-spezifische Dinge innerhalb der Nachrichten-Generierung
// benötigt wird. Wenn nicht, kann er auch entfernt werden.
class MessageGenerator(private val context: Context?) {

    fun cqMessage(myCallsign: String, myGrid: String): String {
        // Beispielformat: "CQ K1ABC FN42"
        return "CQ $myCallsign $myGrid"
    }

    fun responseMessage(hisCallsign: String, myCallsign: String, myGrid: String): String {
        // Beispielformat: "W9XYZ K1ABC FN42"
        return "$hisCallsign $myCallsign $myGrid"
    }

    // Für Signal Reports, typischerweise SNR-Werte
    fun reportMessage(hisCallsign: String, myCallsign: String, report: String): String {
        // Beispielformat: "W9XYZ K1ABC -12"
        // 'report' ist hier ein String, z.B. "-10", "+05"
        return "$hisCallsign $myCallsign $report"
    }

    // Für "Roger Roger 73"
    fun rr73Message(hisCallsign: String, myCallsign: String): String {
        // Beispielformat: "W9XYZ K1ABC RR73"
        return "$hisCallsign $myCallsign RR73"
    }

    // Für "Roger Roger Roger"
    fun rrrMessage(hisCallsign: String, myCallsign: String): String {
        // Beispielformat: "W9XYZ K1ABC RRR"
        return "$hisCallsign $myCallsign RRR"
    }
    
    // Für das finale "73"
    fun final73Message(hisCallsign: String, myCallsign: String): String {
        // Beispielformat: "W9XYZ K1ABC 73"
        return "$hisCallsign $myCallsign 73"
    }
}
