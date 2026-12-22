package com.agelectronica.doctor4assistant.ui

import com.agelectronica.doctor4assistant.domain.model.ProductRecord
import com.agelectronica.doctor4assistant.domain.model.ProductValidationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeGeneratorTest {

    @Test
    fun testGenerateBitmapWithValidText() {
        val bitmap = QrCodeGenerator.generateBitmap("https://agelectronica.com/detalle?busca=TEST123", 200, 200)
        assertNotNull(bitmap)
        assertEquals(200, bitmap.width)
        assertEquals(200, bitmap.height)
    }

    @Test
    fun testGenerateBitmapWithEmptyText() {
        val bitmap = QrCodeGenerator.generateBitmap("")
        assertNull(bitmap)
    }

    @Test
    fun testGenerateBitmapWithBlankText() {
        val bitmap = QrCodeGenerator.generateBitmap("   ")
        assertNull(bitmap)
    }

    @Test
    fun testGenerateBitmapDefaultSize() {
        val bitmap = QrCodeGenerator.generateBitmap("TEST")
        assertNotNull(bitmap)
        assertEquals(400, bitmap.width)
        assertEquals(400, bitmap.height)
    }

    @Test
    fun testProductUrlWithExactMatch() {
        val product = ProductRecord(
            id = 1,
            numParte = "BAMBULAB-A1",
            parte = "Bambu Lab A1",
            ces = "Impresora 3D",
            categoria = "Impresión3D",
            marca = "BAM",
            tags = "BAM,SA1",
            urlProducto = "https://agelectronica.com/detalle?busca=BAMBULAB-A1",
            matchSource = "EXACT_CODE",
            validationStatus = ProductValidationStatus.EXACT_MATCH,
            score = 100.0
        )

        val url = QrCodeGenerator.productUrl(product)
        assertNotNull(url)
        assertEquals("https://agelectronica.com/detalle?busca=BAMBULAB-A1", url)
    }

    @Test
    fun testProductUrlWithNotFound() {
        val product = ProductRecord(
            id = 1,
            numParte = "NO-EXISTE",
            parte = "Producto Inexistente",
            ces = "No existe",
            matchSource = "NOT_FOUND",
            validationStatus = ProductValidationStatus.NOT_FOUND,
            score = 0.0
        )

        val url = QrCodeGenerator.productUrl(product)
        assertNull(url)
    }

    @Test
    fun testProductUrlWithFuzzyMatch() {
        val product = ProductRecord(
            id = 1,
            numParte = "TEST-123",
            parte = "Producto Test",
            ces = "Descripción",
            matchSource = "FUZZY_CODE",
            validationStatus = ProductValidationStatus.FUZZY_MATCH,
            score = 25.0
        )

        val url = QrCodeGenerator.productUrl(product)
        // FUZZY_MATCH no debería generar QR (baja confianza)
        assertNull(url)
    }

    @Test
    fun testProductUrlWithFts5Match() {
        val product = ProductRecord(
            id = 1,
            numParte = "JETSON-ORIN",
            parte = "NVIDIA Jetson Orin Nano",
            ces = "Computadora Edge AI",
            categoria = "EDGE AI",
            marca = "NVIDIA",
            tags = "EDGE,AI,JETSON",
            urlProducto = "https://agelectronica.com/detalle?busca=JETSON-ORIN",
            matchSource = "FTS5_AND",
            validationStatus = ProductValidationStatus.FTS5_MATCH,
            score = 65.0
        )

        val url = QrCodeGenerator.productUrl(product)
        assertNotNull(url)
        assertTrue(url.contains("JETSON-ORIN"))
    }

    @Test
    fun testProductUrlWithPrefixMatch() {
        val product = ProductRecord(
            id = 1,
            numParte = "RASPBERRY-PI-5",
            parte = "Raspberry Pi 5",
            ces = "Computadora SBC",
            matchSource = "PREFIX_CODE",
            validationStatus = ProductValidationStatus.PREFIX_MATCH,
            score = 85.0
        )

        val url = QrCodeGenerator.productUrl(product)
        assertNotNull(url)
    }

    @Test
    fun testProductUrlWithoutUrlProducto() {
        val product = ProductRecord(
            id = 1,
            numParte = "TEST-001",
            parte = "Producto Test",
            ces = "Descripción",
            urlProducto = "",
            matchSource = "EXACT_CODE",
            validationStatus = ProductValidationStatus.EXACT_MATCH,
            score = 100.0
        )

        val url = QrCodeGenerator.productUrl(product)
        // Cuando urlProducto está vacío, usa la URL por defecto con URLEncoder
        assertNotNull(url)
        assertTrue(url.contains("TEST-001"))
    }

    @Test
    fun testValidStatusesSet() {
        val validStatuses = setOf(
            ProductValidationStatus.EXACT_MATCH,
            ProductValidationStatus.PREFIX_MATCH,
            ProductValidationStatus.FTS5_MATCH
        )

        assertTrue(ProductValidationStatus.EXACT_MATCH in validStatuses)
        assertTrue(ProductValidationStatus.PREFIX_MATCH in validStatuses)
        assertTrue(ProductValidationStatus.FTS5_MATCH in validStatuses)
        assertTrue(ProductValidationStatus.NOT_FOUND !in validStatuses)
        assertTrue(ProductValidationStatus.FUZZY_MATCH !in validStatuses)
    }
}
