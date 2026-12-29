package com.traineeid.app.util

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * Generates QR code matrices encoding the trainee ID number.
 * Returning the raw BitMatrix allows razor-sharp vector drawing in PDFs and crisp bitmap rendering.
 */
object QrCodeGenerator {

    fun encodeMatrix(content: String): BitMatrix {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 0,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        // Passing 0x0 asks ZXing for the minimal exact module grid (e.g. 21x21 for Version 1)
        return QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
    }
}
