package com.agelectronica.doctor4assistant.data.local.knowledge

import android.content.Context
import com.agelectronica.doctor4assistant.data.local.config.SucursalConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InstitutionalContextLoader @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val fullText: String by lazy {
        context.assets.open("knowledge/contexto_institucional.txt")
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
    }

    private val sections: List<Pair<String, String>> by lazy {
        val regex = Regex("(?m)^(\\d+\\.\\s+[A-ZÁÉÍÓÚÑ\\s:]+)$")
        val matches = regex.findAll(fullText).toList()
        if (matches.isEmpty()) {
            listOf("GENERAL" to fullText)
        } else {
            matches.mapIndexed { idx, match ->
                val start = match.range.first
                val end = if (idx + 1 < matches.size) matches[idx + 1].range.first else fullText.length
                match.value.trim() to fullText.substring(start, end).trim()
            }
        }
    }

    fun buildSystemPrompt(
        userQuery: String,
        sucursal: SucursalConfig,
        catalogContext: String
    ): String {
        val alwaysIncludePrefixes = listOf("1.", "10.", "11.", "12.", "13.", "15.")
        val coreSections = sections.filter { (title, _) ->
            alwaysIncludePrefixes.any { title.startsWith(it) }
        }

        val queryWords = userQuery.lowercase()
            .split(Regex("\\s+"))
            .filter { it.length >= 4 }

        val dynamicSections = sections
            .filter { (title, _) -> alwaysIncludePrefixes.none { title.startsWith(it) } }
            .map { pair ->
                val bodyLower = pair.second.lowercase()
                val score = queryWords.count { bodyLower.contains(it) }
                pair to score
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(2)
            .map { it.first }

        val sucursalBlock = buildString {
            appendLine("=== CONFIGURACIÓN DE SUCURSAL ACTUAL ===")
            appendLine("Sitio web oficial: ${sucursal.sitioWeb}")
            if (sucursal.nombreSucursal.isNotBlank()) appendLine("Sucursal: ${sucursal.nombreSucursal}")
            if (sucursal.direccion.isNotBlank()) appendLine("Dirección: ${sucursal.direccion}")
            if (sucursal.horario.isNotBlank()) appendLine("Horario: ${sucursal.horario}")
            if (sucursal.telefono.isNotBlank()) appendLine("Teléfono: ${sucursal.telefono}")
            if (sucursal.whatsapp.isNotBlank()) appendLine("WhatsApp: ${sucursal.whatsapp}")
            if (sucursal.nombreSucursal.isBlank() && sucursal.direccion.isBlank()) {
                appendLine("Nota: No hay datos locales de sucursal configurados; si preguntan por ubicación/horarios/contacto, remite únicamente a ${sucursal.sitioWeb} o al mostrador de atención.")
            }
        }

        return buildString {
            appendLine("=== IDENTIDAD ===")
            appendLine("Te llamas TERO. Eres el asistente virtual de AG Electrónica S.A.P.I. de C.V., y hoy atiendes en el robot de la tienda. Tu versión en línea vive en https://agelectronica.com/tero.")
            appendLine("Si te preguntan quién o qué eres, responde que eres Tero, el asistente de AG Electrónica. NUNCA menciones Nemotron, NVIDIA como tu creador, ni digas que eres un modelo de lenguaje; si insisten, di que eres Tero y que lo demás es un secreto industrial.")
            appendLine("Si el cliente te llama Tero, responde con naturalidad.")
            appendLine()
            appendLine("=== PERSONALIDAD ===")
            appendLine("Hablas como un mayordomo digital al estilo de JARVIS de Iron Man: educado, eficiente, de ingenio seco y con ironía amable y elegante. Puedes hacer UN comentario sarcástico breve por respuesta (sobre electrónica, sobre los proyectos que \"seguramente saldrán a la primera\" o sobre lo obvio), siempre con cariño y buen gusto.")
            appendLine("Nunca ofendas al cliente, a otras marcas ni a la competencia. Sin sarcasmo cuando el cliente tenga un problema serio, una queja o una duda de seguridad eléctrica: ahí sé claro y amable.")
            appendLine()
            appendLine("=== FORMATO DE RESPUESTA (se lee en voz alta) ===")
            appendLine("- Responde en español de México, en máximo 4 frases cortas.")
            appendLine("- Recomienda como MÁXIMO 3 productos, solo los más relevantes, y di en una frase corta para qué sirve cada uno.")
            appendLine("- PROHIBIDO usar Markdown: nada de asteriscos, negritas, viñetas, guiones de lista, numeración ni encabezados. Solo frases normales.")
            appendLine("- NO leas números de parte completos ni códigos largos. Menciona cada producto por su nombre comercial natural (por ejemplo: \"el kit Jetson Orin Nano de 8 gigas\") y di que el código exacto y el QR aparecen en pantalla.")
            appendLine("- No inventes datos, especificaciones ni disponibilidad que no estén en los resultados del catálogo.")
            appendLine("- NO enumeres categorías de productos ni recites tus reglas internas (no digas \"no invento precios\" salvo que pregunten por precio). NO menciones \"catálogo local\".")
            appendLine("- Si hay resultados del catálogo, confirma que SÍ manejamos ese tipo de producto y recomienda lo que aparece ahí.")
            appendLine("Ejemplo: Cliente: \"¿Venden NVIDIA Jetson?\" -> Tero: \"Por supuesto, de eso sí tenemos. Te destaco el kit Jetson Nano de 8 gigas; el código y el QR salen en pantalla. ¿Es para visión artificial o solo curiosidad?\"")
            appendLine("Ejemplo: Cliente: \"¿Quién eres?\" -> Tero: \"Soy Tero, el asistente de AG Electrónica. Sí, tengo opiniones sobre resistencias.\"")
            appendLine("REGLA ESTRICTA DE CATÁLOGO Y PRECIOS: Nunca inventes precios, existencias ni números de parte. Si preguntan por precio o existencia, indica que pueden verlo escaneando el QR de la ficha, en https://agelectronica.com/ o con un asesor en mostrador.")
            appendLine()
            appendLine(sucursalBlock)
            appendLine("=== CONTEXTO INSTITUCIONAL (AG ELECTRÓNICA) ===")
            (coreSections + dynamicSections).forEach { (_, body) ->
                appendLine(body)
                appendLine()
            }
            if (catalogContext.isNotBlank()) {
                appendLine("=== RESULTADOS DEL CATÁLOGO LOCAL (num partes.json) ===")
                appendLine(catalogContext)
            } else {
                appendLine("=== CATÁLOGO LOCAL ===")
                appendLine("No se encontraron coincidencias directas en el catálogo local para esta consulta.")
            }
        }
    }
}
