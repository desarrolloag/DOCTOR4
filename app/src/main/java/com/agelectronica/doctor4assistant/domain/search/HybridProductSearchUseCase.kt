package com.agelectronica.doctor4assistant.domain.search

import com.agelectronica.doctor4assistant.data.local.db.CatalogDatabaseHelper
import com.agelectronica.doctor4assistant.domain.model.ProductRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

@Singleton
class HybridProductSearchUseCase @Inject constructor(
    private val dbHelper: CatalogDatabaseHelper
) {
    private val stopWords = setOf(
        "el", "la", "los", "las", "un", "una", "unos", "unas", "de", "del",
        "para", "por", "con", "sin", "en", "sobre", "que", "cual", "tienen",
        "tienes", "busco", "necesito", "quiero", "dame", "muestra", "precio",
        "costo", "cuanto", "cuesta", "hay", "disponible", "componente", "parte",
        "numero", "codigo", "modelo", "como", "estas", "esta", "gracias", "adios", "bien", "tal", "favor",
        "vendes", "venden", "vende", "productos", "producto", "equipos", "equipo", "manejan", "cuentan", "dispositivos", "articulos",
        "hola", "buenos", "dias", "tardes", "noches"
    )

    suspend fun search(query: String, limit: Int = 8): List<ProductRecord> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val words = trimmed.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        if (words.all { plain(it) in stopWords }) return@withContext emptyList()

        val db = dbHelper.getReadableDatabase()
        val results = LinkedHashMap<Long, ProductRecord>()

        val rawTokens = trimmed.split(Regex("\\s+"))
            .map { it.trim(',', '.', ';', ':', '?', '!', '"', '\'') }
            .filter { it.isNotEmpty() }

        val codeCandidates = rawTokens
            .filter { plain(it) !in stopWords }
            .filter { token -> token.any { it.isDigit() } || token.contains('-') || token.length >= 4 }
            .map { normalizeCode(it) }
            .filter { it.length >= 2 }
            .distinct()

        // 1. Coincidencia exacta o por prefijo en NUM_PARTE / PARTE normalizados
        for (code in codeCandidates) {
            db.rawQuery(
                """
                SELECT id, num_parte, parte, ces
                FROM products
                WHERE code_norm = ? OR parte_norm = ?
                LIMIT ?
                """.trimIndent(),
                arrayOf(code, code, limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    val rec = ProductRecord(
                        id = c.getLong(0),
                        numParte = c.getString(1),
                        parte = c.getString(2),
                        ces = c.getString(3),
                        matchSource = "EXACT_CODE",
                        score = 100.0
                    )
                    results.putIfAbsent(rec.id, rec)
                }
            }

            if (results.size < limit && code.length >= 3) {
                db.rawQuery(
                    """
                    SELECT id, num_parte, parte, ces
                    FROM products
                    WHERE code_norm LIKE ? OR parte_norm LIKE ?
                    LIMIT ?
                    """.trimIndent(),
                    arrayOf("$code%", "$code%", limit.toString())
                ).use { c ->
                    while (c.moveToNext()) {
                        val rec = ProductRecord(
                            id = c.getLong(0),
                            numParte = c.getString(1),
                            parte = c.getString(2),
                            ces = c.getString(3),
                            matchSource = "PREFIX_CODE",
                            score = 85.0
                        )
                        results.putIfAbsent(rec.id, rec)
                    }
                }
            }
        }

        // 2. Búsqueda FTS5 BM25 sobre NUM_PARTE, PARTE y descripción CES
        if (results.size < limit) {
            val ftsTerms = rawTokens
                .map { it.lowercase() }
                .filter { it.length >= 2 && plain(it) !in stopWords }
                .map { sanitizeFtsToken(it) }
                .filter { it.isNotEmpty() }
                .distinct()

            if (ftsTerms.isNotEmpty()) {
                val andMatch = ftsTerms.joinToString(" AND ") { "${it}*" }
                runCatching {
                    db.rawQuery(
                        """
                        SELECT p.id, p.num_parte, p.parte, p.ces, bm25(products_fts, 10.0, 8.0, 1.0) AS rank
                        FROM products_fts f
                        JOIN products p ON p.id = f.rowid
                        WHERE products_fts MATCH ?
                        ORDER BY rank ASC
                        LIMIT ?
                        """.trimIndent(),
                        arrayOf(andMatch, limit.toString())
                    ).use { c ->
                        while (c.moveToNext()) {
                            val rec = ProductRecord(
                                id = c.getLong(0),
                                numParte = c.getString(1),
                                parte = c.getString(2),
                                ces = c.getString(3),
                                matchSource = "FTS5_AND",
                                score = 70.0 - c.getDouble(4)
                            )
                            results.putIfAbsent(rec.id, rec)
                        }
                    }
                }

                // Fallback OR en FTS5 si AND devolvió pocos resultados
                if (results.size < 3 && ftsTerms.size > 1) {
                    val orMatch = ftsTerms.joinToString(" OR ") { "${it}*" }
                    runCatching {
                        db.rawQuery(
                            """
                            SELECT p.id, p.num_parte, p.parte, p.ces, bm25(products_fts, 10.0, 8.0, 1.0) AS rank
                            FROM products_fts f
                            JOIN products p ON p.id = f.rowid
                            WHERE products_fts MATCH ?
                            ORDER BY rank ASC
                            LIMIT ?
                            """.trimIndent(),
                            arrayOf(orMatch, limit.toString())
                        ).use { c ->
                            while (c.moveToNext()) {
                                val rec = ProductRecord(
                                    id = c.getLong(0),
                                    numParte = c.getString(1),
                                    parte = c.getString(2),
                                    ces = c.getString(3),
                                    matchSource = "FTS5_OR",
                                    score = 40.0 - c.getDouble(4)
                                )
                                results.putIfAbsent(rec.id, rec)
                            }
                        }
                    }
                }
            }
        }

        // 3. Rescate difuso (Levenshtein) para errores de transcripción por voz en códigos
        if (results.size < 3 && codeCandidates.isNotEmpty()) {
            for (code in codeCandidates.filter { it.length >= 4 }) {
                val anchor = code.take(2)
                val candidates = mutableListOf<Pair<ProductRecord, Int>>()
                db.rawQuery(
                    """
                    SELECT id, num_parte, parte, ces, code_norm
                    FROM products
                    WHERE code_norm LIKE ?
                    LIMIT 250
                    """.trimIndent(),
                    arrayOf("$anchor%")
                ).use { c ->
                    while (c.moveToNext()) {
                        val candidateNorm = c.getString(4)
                        val dist = levenshtein(code, candidateNorm)
                        val maxDist = if (code.length <= 5) 1 else 2
                        if (dist <= maxDist) {
                            candidates.add(
                                ProductRecord(
                                    id = c.getLong(0),
                                    numParte = c.getString(1),
                                    parte = c.getString(2),
                                    ces = c.getString(3),
                                    matchSource = "FUZZY_CODE",
                                    score = 30.0 - dist
                                ) to dist
                            )
                        }
                    }
                }
                candidates.sortedBy { it.second }.take(limit - results.size).forEach { (rec, _) ->
                    results.putIfAbsent(rec.id, rec)
                }
            }
        }

        results.values.take(limit)
    }

    // minúsculas y sin acentos
    private fun plain(word: String): String =
        java.text.Normalizer.normalize(word.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .trim('¿', '¡', '?', '!', ',', '.')

    private fun normalizeCode(raw: String): String {
        return raw.uppercase().replace(Regex("[^A-Z0-9]"), "")
    }

    private fun sanitizeFtsToken(token: String): String {
        return token.replace(Regex("[^\\p{L}\\p{N}]"), "")
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }
}
