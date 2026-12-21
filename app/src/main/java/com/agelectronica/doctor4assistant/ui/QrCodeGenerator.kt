package com.agelectronica.doctor4assistant.ui

import android.graphics.Bitmap
import android.graphics.Color
import com.agelectronica.doctor4assistant.domain.model.ProductRecord
import com.agelectronica.doctor4assistant.domain.model.ProductValidationStatus
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter

object QrCodeGenerator {

    fun generateBitmap(text: String, width: Int = 400, height: Int = 400): Bitmap? {
        if (text.isBlank()) return null
        return try {
            val bitMatrix = MultiFormatWriter().encode(text, BarcodeFormat.QR_CODE, width, height)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            for (x in 0 until width) {
                for (y in 0 until height) {
                    bitmap.setPixel(x, y, if (bitMatrix[x, y]) Color.BLACK else Color.WHITE)
                }
            }
            bitmap
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Retorna la URL del producto solo si está validado como existente en el catálogo.
     * Si es NOT_FOUND o FUZZY_MATCH de baja confianza, retorna null para no generar QR incorrecto.
     */
    fun productUrl(product: ProductRecord): String? {
        val validStatuses = setOf(
            ProductValidationStatus.EXACT_MATCH,
            ProductValidationStatus.PREFIX_MATCH,
            ProductValidationStatus.FTS5_MATCH
        )
        return if (product.validationStatus in validStatuses) {
            product.catalogUrl
        } else {
            null
        }
    }
}
