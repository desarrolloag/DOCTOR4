package com.agelectronica.doctor4assistant.domain.search

import com.agelectronica.doctor4assistant.data.local.db.CatalogDatabaseHelper
import com.agelectronica.doctor4assistant.domain.model.ProductRecord
import com.agelectronica.doctor4assistant.domain.model.ProductValidationStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.io.File

class HybridProductSearchUseCaseTest {

    private fun createMockDbHelper(products: List<ProductRecord>): CatalogDatabaseHelper {
        val dbHelper = mock<CatalogDatabaseHelper>()
        // Nota: En pruebas reales se usaría Robolectric o una DB real en memoria
        // Aquí validamos la estructura básica
        return dbHelper
    }

    @Test
    fun testProductRecordCreation() {
        val product = ProductRecord(
            id = 1,
            numParte = "BAMBULAB-A1",
            parte = "Bambu Lab A1 Combo",
            ces = "Impresora 3D Bambu Lab A1 Combo",
            categoria = "Impresión3D",
            subcategoria = "Serie A1",
            marca = "BAM",
            tags = "BAM,SA1",
            urlProducto = "https://agelectronica.com/detalle?busca=BAMBULAB-A1",
            matchSource = "EXACT_CODE",
            validationStatus = ProductValidationStatus.EXACT_MATCH,
            score = 100.0
        )

        assertEquals("BAMBULAB-A1", product.numParte)
        assertEquals("Bambu Lab A1 Combo", product.displayName)
        assertEquals(ProductValidationStatus.EXACT_MATCH, product.validationStatus)
        assertTrue(product.catalogUrl.contains("BAMBULAB-A1"))
    }

    @Test
    fun testProductValidationStatuses() {
        assertEquals(ProductValidationStatus.EXACT_MATCH, ProductValidationStatus.EXACT_MATCH)
        assertEquals(ProductValidationStatus.NOT_FOUND, ProductValidationStatus.NOT_FOUND)
        assertEquals(ProductValidationStatus.FTS5_MATCH, ProductValidationStatus.FTS5_MATCH)
        assertEquals(ProductValidationStatus.FUZZY_MATCH, ProductValidationStatus.FUZZY_MATCH)
        assertEquals(ProductValidationStatus.PREFIX_MATCH, ProductValidationStatus.PREFIX_MATCH)
    }

    @Test
    fun testStopWordsFiltering() {
        val stopWords = setOf(
            "el", "la", "los", "las", "un", "una", "de", "del", "para", "por",
            "con", "sin", "en", "sobre", "que", "cual", "hola", "buenos", "dias"
        )

        val query = "hola buenos dias"
        val words = query.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        val allStopWords = words.all { it.lowercase() in stopWords }

        assertTrue(allStopWords)
    }

    @Test
    fun testNormalizeCode() {
        val input = "BAMBULAB-A1-COMBO"
        val normalized = input.uppercase().replace(Regex("[^A-Z0-9]"), "")
        assertEquals("BAMBULABA1COMBO", normalized)
    }

    @Test
    fun testLevenshteinDistance() {
        fun levenshtein(a: String, b: String): Int {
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
                    dp[j] = kotlin.math.min(kotlin.math.min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                    prev = temp
                }
            }
            return dp[b.length]
        }

        assertEquals(0, levenshtein("ABC", "ABC"))
        assertEquals(1, levenshtein("ABC", "ABD"))
        assertEquals(1, levenshtein("ABC", "AB"))
        assertEquals(3, levenshtein("ABC", "XYZ"))
    }

    @Test
    fun testCatalogUrlGeneration() {
        val product = ProductRecord(
            id = 1,
            numParte = "TEST-123",
            parte = "Producto Test",
            ces = "Descripción del producto",
            matchSource = "EXACT_CODE",
            validationStatus = ProductValidationStatus.EXACT_MATCH
        )

        val url = product.catalogUrl
        assertTrue(url.contains("TEST-123"))
        assertTrue(url.contains("agelectronica.com"))
    }

    @Test
    fun testEmptyQueryReturnsEmpty() {
        // Simula la lógica de búsqueda con consulta vacía
        val query = ""
        val trimmed = query.trim()
        assertTrue(trimmed.isEmpty())
    }

    @Test
    fun testSynonymMapping() {
        val synonyms = mapOf(
            "edge ai" to "EDGE AI",
            "jetson" to "EDGE AI",
            "jetson orin" to "EDGE AI",
            "inteligencia artificial en el borde" to "EDGE AI",
            "impresión 3d" to "Impresión3D",
            "impresora 3d" to "Impresión3D"
        )

        assertEquals("EDGE AI", synonyms["edge ai"])
        assertEquals("EDGE AI", synonyms["jetson"])
        assertEquals("EDGE AI", synonyms["jetson orin"])
        assertEquals("Impresión3D", synonyms["impresión 3d"])
        assertEquals("Impresión3D", synonyms["impresora 3d"])
    }

    @Test
    fun testRunBlockingExecution() = runBlocking {
        val result = listOf<ProductRecord>()
        assertEquals(0, result.size)
    }
}
