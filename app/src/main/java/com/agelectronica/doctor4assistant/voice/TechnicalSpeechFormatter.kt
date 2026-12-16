package com.agelectronica.doctor4assistant.voice

object TechnicalSpeechFormatter {

    fun formatForSpeech(rawText: String): String {
        var text = rawText
            .replace(Regex("https?://\\S+"), "nuestro sitio web agelectronica punto com")
            .replace(Regex("[*#_`~>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val replacements = listOf(
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*[uµ]F\\b", RegexOption.IGNORE_CASE) to "$1 microfaradios",
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*nF\\b", RegexOption.IGNORE_CASE) to "$1 nanofaradios",
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*pF\\b", RegexOption.IGNORE_CASE) to "$1 picofaradios",
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*VAC\\b", RegexOption.IGNORE_CASE) to "$1 volts de corriente alterna",
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*VDC\\b", RegexOption.IGNORE_CASE) to "$1 volts de corriente directa",
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*V\\b") to "$1 volts",
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*mA\\b") to "$1 miliamperes",
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*A\\b") to "$1 amperes",
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*kΩ|\\b(\\d+(?:\\.\\d+)?)\\s*KOHMS?\\b", RegexOption.IGNORE_CASE) to "$1 kilohms",
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*Ω|\\b(\\d+(?:\\.\\d+)?)\\s*OHMS?\\b", RegexOption.IGNORE_CASE) to "$1 ohms",
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*MHz\\b", RegexOption.IGNORE_CASE) to "$1 megahertz",
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*GHz\\b", RegexOption.IGNORE_CASE) to "$1 gigahertz",
            Regex("\\b(\\d+(?:\\.\\d+)?)\\s*kHz\\b", RegexOption.IGNORE_CASE) to "$1 kilohertz",
            Regex("\\bAG\\s+Electrónica\\b", RegexOption.IGNORE_CASE) to "A G Electrónica",
            Regex("\\bS\\.A\\.P\\.I\\.\\s*de\\s*C\\.V\\.\\b", RegexOption.IGNORE_CASE) to "SAPI de C V",
            Regex("\\bSAPI\\s*de\\s*C\\.?V\\.?\\b", RegexOption.IGNORE_CASE) to "SAPI de C V",
            Regex("\\bPCB\\b") to "P C B",
            Regex("\\bSMD\\b") to "S M D",
            Regex("\\bGPIO\\b") to "G P I O",
            Regex("\\bSBC\\b") to "S B C",
            Regex("\\bIoT\\b") to "I o T",
            Regex("\\bLiDAR\\b", RegexOption.IGNORE_CASE) to "Láidar",
            Regex("\\bNIM\\b") to "Nim",
            Regex("\\bIA\\b") to "inteligencia artificial"
        )

        for ((pattern, repl) in replacements) {
            text = pattern.replace(text, repl)
        }
        return text.replace(Regex("\\s+"), " ").trim()
    }
}
