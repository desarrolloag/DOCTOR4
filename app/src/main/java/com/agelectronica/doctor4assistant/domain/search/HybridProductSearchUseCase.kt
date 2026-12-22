package com.agelectronica.doctor4assistant.domain.search

import android.database.Cursor
import com.agelectronica.doctor4assistant.data.local.db.CatalogDatabaseHelper
import com.agelectronica.doctor4assistant.domain.model.ProductRecord
import com.agelectronica.doctor4assistant.domain.model.ProductValidationStatus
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
        "hola", "buenos", "dias", "tardes", "noches",
        "venden", "tienen", "saben", "conocen", "rastrean", "buscan", "ofrecen", "comercializan"
    )

    data class SearchResult(
        val products: List<ProductRecord>,
        val status: ProductValidationStatus,
        val query: String,
        val exactMatchFound: Boolean
    )

    suspend fun search(query: String, limit: Int = 5): SearchResult = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return@withContext SearchResult(emptyList(), ProductValidationStatus.NOT_FOUND, trimmed, false)
        }

        val words = trimmed.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        if (words.all { plain(it) in stopWords }) {
            return@withContext SearchResult(emptyList(), ProductValidationStatus.NOT_FOUND, trimmed, false)
        }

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

        var exactMatchFound = false

        // 1. EXACTA
        for (code in codeCandidates) {
            db.rawQuery(
                """
                SELECT id, num_parte, parte, ces, categoria, subcategoria, marca, tags, url_producto
                FROM products
                WHERE codigo_norm = ? OR num_parte = ?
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
                        categoria = c.getStringOrNull(4) ?: "",
                        subcategoria = c.getStringOrNull(5) ?: "",
                        marca = c.getStringOrNull(6) ?: "",
                        tags = c.getStringOrNull(7) ?: "",
                        urlProducto = c.getStringOrNull(8) ?: "",
                        matchSource = "EXACT_CODE",
                        validationStatus = ProductValidationStatus.EXACT_MATCH,
                        score = 100.0
                    )
                    results.putIfAbsent(rec.id, rec)
                    exactMatchFound = true
                }
            }
        }

        // 2. PREFIJO
        if (results.size < limit) {
            for (code in codeCandidates.filter { it.length >= 3 }) {
                db.rawQuery(
                    """
                    SELECT id, num_parte, parte, ces, categoria, subcategoria, marca, tags, url_producto
                    FROM products
                    WHERE codigo_norm LIKE ? OR num_parte LIKE ?
                    LIMIT ?
                    """.trimIndent(),
                    arrayOf("$code%", "$code%", limit.toString())
                ).use { c ->
                    while (c.moveToNext()) {
                        if (results.containsKey(c.getLong(0))) continue
                        val rec = ProductRecord(
                            id = c.getLong(0),
                            numParte = c.getString(1),
                            parte = c.getString(2),
                            ces = c.getString(3),
                            categoria = c.getStringOrNull(4) ?: "",
                            subcategoria = c.getStringOrNull(5) ?: "",
                            marca = c.getStringOrNull(6) ?: "",
                            tags = c.getStringOrNull(7) ?: "",
                            urlProducto = c.getStringOrNull(8) ?: "",
                            matchSource = "PREFIX_CODE",
                            validationStatus = ProductValidationStatus.PREFIX_MATCH,
                            score = 85.0
                        )
                        results.putIfAbsent(rec.id, rec)
                    }
                }
            }
        }

        // 3. FTS5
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
                        SELECT p.id, p.num_parte, p.parte, p.ces, p.categoria, p.subcategoria, p.marca, p.tags, p.url_producto,
                               bm25(products_fts, 10.0, 8.0, 1.0) AS rank
                        FROM products_fts f
                        JOIN products p ON p.id = f.rowid
                        WHERE products_fts MATCH ?
                        ORDER BY rank ASC
                        LIMIT ?
                        """.trimIndent(),
                        arrayOf(andMatch, limit.toString())
                    ).use { c ->
                        while (c.moveToNext()) {
                            if (results.containsKey(c.getLong(0))) continue
                            val rec = ProductRecord(
                                id = c.getLong(0),
                                numParte = c.getString(1),
                                parte = c.getString(2),
                                ces = c.getString(3),
                                categoria = c.getStringOrNull(4) ?: "",
                                subcategoria = c.getStringOrNull(5) ?: "",
                                marca = c.getStringOrNull(6) ?: "",
                                tags = c.getStringOrNull(7) ?: "",
                                urlProducto = c.getStringOrNull(8) ?: "",
                                matchSource = "FTS5_AND",
                                validationStatus = ProductValidationStatus.FTS5_MATCH,
                                score = 70.0 - c.getDouble(9)
                            )
                            results.putIfAbsent(rec.id, rec)
                        }
                    }
                }

                if (results.size < 3 && ftsTerms.size > 1) {
                    val orMatch = ftsTerms.joinToString(" OR ") { "${it}*" }
                    runCatching {
                        db.rawQuery(
                            """
                            SELECT p.id, p.num_parte, p.parte, p.ces, p.categoria, p.subcategoria, p.marca, p.tags, p.url_producto,
                                   bm25(products_fts, 10.0, 8.0, 1.0) AS rank
                            FROM products_fts f
                            JOIN products p ON p.id = f.rowid
                            WHERE products_fts MATCH ?
                            ORDER BY rank ASC
                            LIMIT ?
                            """.trimIndent(),
                            arrayOf(orMatch, limit.toString())
                        ).use { c ->
                            while (c.moveToNext()) {
                                if (results.containsKey(c.getLong(0))) continue
                                val rec = ProductRecord(
                                    id = c.getLong(0),
                                    numParte = c.getString(1),
                                    parte = c.getString(2),
                                    ces = c.getString(3),
                                    categoria = c.getStringOrNull(4) ?: "",
                                    subcategoria = c.getStringOrNull(5) ?: "",
                                    marca = c.getStringOrNull(6) ?: "",
                                    tags = c.getStringOrNull(7) ?: "",
                                    urlProducto = c.getStringOrNull(8) ?: "",
                                    matchSource = "FTS5_OR",
                                    validationStatus = ProductValidationStatus.FTS5_MATCH,
                                    score = 40.0 - c.getDouble(9)
                                )
                                results.putIfAbsent(rec.id, rec)
                            }
                        }
                    }
                }
            }
        }

        // 4. DIFUSA (Levenshtein)
        if (results.size < 3 && codeCandidates.isNotEmpty()) {
            for (code in codeCandidates.filter { it.length >= 4 }) {
                val anchor = code.take(2)
                val candidates = mutableListOf<Pair<ProductRecord, Int>>()
                db.rawQuery(
                    """
                    SELECT id, num_parte, parte, ces, categoria, subcategoria, marca, tags, url_producto, codigo_norm
                    FROM products
                    WHERE codigo_norm LIKE ?
                    LIMIT 250
                    """.trimIndent(),
                    arrayOf("$anchor%")
                ).use { c ->
                    while (c.moveToNext()) {
                        val candidateNorm = c.getStringOrNull(10) ?: ""
                        val dist = levenshtein(code, candidateNorm)
                        val maxDist = if (code.length <= 5) 1 else 2
                        if (dist <= maxDist) {
                            candidates.add(
                                ProductRecord(
                                    id = c.getLong(0),
                                    numParte = c.getString(1),
                                    parte = c.getString(2),
                                    ces = c.getString(3),
                                    categoria = c.getStringOrNull(4) ?: "",
                                    subcategoria = c.getStringOrNull(5) ?: "",
                                    marca = c.getStringOrNull(6) ?: "",
                                    tags = c.getStringOrNull(7) ?: "",
                                    urlProducto = c.getStringOrNull(8) ?: "",
                                    matchSource = "FUZZY_CODE",
                                    validationStatus = ProductValidationStatus.FUZZY_MATCH,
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

        val finalStatus = when {
            exactMatchFound -> ProductValidationStatus.EXACT_MATCH
            results.any { it.value.validationStatus == ProductValidationStatus.PREFIX_MATCH } ->
                ProductValidationStatus.PREFIX_MATCH
            results.any { it.value.validationStatus == ProductValidationStatus.FTS5_MATCH } ->
                ProductValidationStatus.FTS5_MATCH
            results.any { it.value.validationStatus == ProductValidationStatus.FUZZY_MATCH } ->
                ProductValidationStatus.FUZZY_MATCH
            else -> ProductValidationStatus.NOT_FOUND
        }

        SearchResult(
            products = results.values.take(limit).toList(),
            status = finalStatus,
            query = trimmed,
            exactMatchFound = exactMatchFound
        )
    }

    private fun Cursor.getStringOrNull(index: Int): String? {
        return if (isNull(index)) null else getString(index)
    }

    private fun plain(word: String): String =
        java.text.Normalizer.normalize(word.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .trim('\u00BF', '\u00A1', '?', '!', ',', '.')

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

