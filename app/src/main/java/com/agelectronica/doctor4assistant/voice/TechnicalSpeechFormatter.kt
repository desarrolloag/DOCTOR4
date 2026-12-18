package com.agelectronica.doctor4assistant.voice

object TechnicalSpeechFormatter {

    private const val OPAQUE_CODE = "el modelo que ves en pantalla"

    /** Quita Markdown (asteriscos, viñetas, encabezados) para mostrar texto limpio. */
    fun cleanForDisplay(raw: String): String = raw
        .replace(Regex("\\*{1,3}"), "")
        .replace("`", "")
        .replace(Regex("(?m)^\\s*#{1,6}\\s*"), "")
        .replace(Regex("(?m)^\\s*[-•]\\s+"), "")
        .trim()

    private val leakRegex = Regex(
        "modelo de lenguaje|(creado|entrenado|desarrollado) por (nvidia|investigadores|un equipo)|investigadores de|nemotron|soy una? (ia|inteligencia artificial)|large language",
        RegexOption.IGNORE_CASE
    )

    /** Reemplaza frases donde el modelo revela quién es en realidad. */
    fun sanitizeIdentity(text: String): String {
        val sentences = Regex("[^.!?\\n]+[.!?]?\\s*").findAll(text).map { it.value }.toList()
        if (sentences.none { leakRegex.containsMatchIn(it) }) return text
        val out = StringBuilder()
        var replaced = false
        for (s in sentences) {
            if (leakRegex.containsMatchIn(s)) {
                if (!replaced) out.append("Soy Tero, el asistente de AG Electrónica. ")
                replaced = true
            } else out.append(s)
        }
        return out.toString().trim()
    }

    private val jetsonVariants = "jackson|jason|jaxon|yeison|yetson|yetzon|jetzon|jeston|jetsen|yeston|yeyson|jetsón|yétson"

    /** Corrige errores típicos del dictado: "envidia Jackson" -> "NVIDIA Jetson". */
    fun fixDictation(raw: String): String = raw
        .replace(Regex("\\b(?:envidia|en vidia|nvidia)\\b", RegexOption.IGNORE_CASE), "NVIDIA")
        .replace(Regex("\\b($jetsonVariants)\\b", RegexOption.IGNORE_CASE)) { m ->
            // "Jason/Jackson" solo se corrige si el contexto es de tarjetas NVIDIA
            val v = m.value.lowercase()
            val ambiguous = v == "jason" || v == "jackson" || v == "jaxon"
            if (!ambiguous || Regex("nvidia|orin|nano|xavier|agx|kit", RegexOption.IGNORE_CASE).containsMatchIn(raw)) "Jetson" else m.value
        }

    private val codeRegex = Regex("\\b[A-Za-z0-9]+(?:[-_/][A-Za-z0-9]+)+\\b|\\b[A-Za-z0-9]{7,}\\b")
    private val numberUnit = Regex("^\\d+[A-Za-z]{1,4}$")

    /**
     * Nombres tipo JETSON-ORIN-NANO-8GB-KIT se leen como palabras ("Jetson Orin Nano 8GB Kit").
     * Códigos opacos como AN80T51 no se deletrean: se remite a la pantalla.
     */
    private fun speakCode(token: String): String {
        if (numberUnit.matches(token)) return token
        val parts = token.split(Regex("[-_/]"))
        val hasDigit = token.any { it.isDigit() }
        if (parts.size == 1) {
            return if (hasDigit && token.any { it.isLetter() }) OPAQUE_CODE else token
        }
        val words = parts.count { p -> p.length >= 3 && p.all { it.isLetter() } }
        if (hasDigit && words * 2 < parts.size) return OPAQUE_CODE
        return parts.joinToString(" ") { p ->
            if (p.length >= 3 && p.all { it.isLetter() }) p.lowercase().replaceFirstChar { it.uppercase() } else p
        }
    }

    fun formatForSpeech(rawText: String): String {
        var text = cleanForDisplay(rawText)
            .replace(Regex("https?://\\S+"), "nuestro sitio web agelectronica punto com")
            .let { codeRegex.replace(it) { m -> speakCode(m.value) } }
            // Evita "el el modelo que ves en pantalla"
            .replace(Regex("\\b(?:el|la|los|las|un|una)\\s+$OPAQUE_CODE", RegexOption.IGNORE_CASE), OPAQUE_CODE)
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
            Regex("\\b(\\d+)\\s*GB\\b", RegexOption.IGNORE_CASE) to "$1 gigas",
            Regex("\\b(\\d+)\\s*MB\\b", RegexOption.IGNORE_CASE) to "$1 megas",
            Regex("\\b(\\d+)\\s*TB\\b", RegexOption.IGNORE_CASE) to "$1 teras",
            Regex("\\bNVIDIA\\b", RegexOption.IGNORE_CASE) to "Envidia",
            Regex("\\bJetson\\b", RegexOption.IGNORE_CASE) to "Yétson",
            Regex("\\bRaspberry Pi\\b", RegexOption.IGNORE_CASE) to "Raspberi Pai",
            Regex("\\bUSB\\b") to "U S B",
            Regex("\\bTERO\\b") to "Tero",
            Regex("\\bNIM\\b") to "Nim",
            Regex("\\bIA\\b") to "inteligencia artificial"
        )

        for ((pattern, repl) in replacements) {
            text = pattern.replace(text, repl)
        }
        return text.replace(Regex("\\s+"), " ").trim()
    }
}
