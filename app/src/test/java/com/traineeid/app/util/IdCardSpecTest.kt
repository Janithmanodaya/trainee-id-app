package com.traineeid.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdCardSpecTest {

    @Test
    fun sriLankanIdCardStandardDimensionsAreExact() {
        // ISO/IEC 7810 ID-1 (Standard Sri Lankan NIC size) in portrait orientation
        assertEquals(53.98f, IdCardSpec.CARD_WIDTH_MM, 0.001f)
        assertEquals(85.60f, IdCardSpec.CARD_HEIGHT_MM, 0.001f)
    }

    @Test
    fun a4SheetFitsTenCardsWithSafePrinterMarginsAndNoOverlap() {
        assertEquals(10, IdCardSpec.CARDS_PER_A4_PAGE)
        assertEquals(5, IdCardSpec.GRID_COLUMNS)
        assertEquals(2, IdCardSpec.GRID_ROWS)

        // Ensure margins exceed typical 5 mm printer non-printable margin
        assertTrue("Horizontal margin should be >= 5 mm", IdCardSpec.PAGE_MARGIN_X_MM >= 5f)
        assertTrue("Vertical margin should be >= 5 mm", IdCardSpec.PAGE_MARGIN_Y_MM >= 5f)

        // Verify all 10 slots stay cleanly inside the 297 x 210 mm A4 landscape page
        val slots = (0 until IdCardSpec.CARDS_PER_A4_PAGE).map { IdCardSpec.cardSlotMm(it) }
        slots.forEach { slot ->
            assertTrue(slot.leftMm >= 0f)
            assertTrue(slot.topMm >= 0f)
            assertTrue(slot.rightMm <= IdCardSpec.A4_LANDSCAPE_WIDTH_MM)
            assertTrue(slot.bottomMm <= IdCardSpec.A4_LANDSCAPE_HEIGHT_MM)
        }

        // Verify adjacent slots have exact cutting gaps and never overlap
        val slot0 = slots[0]
        val slot1 = slots[1]
        assertEquals(IdCardSpec.CARD_GAP_X_MM, slot1.leftMm - slot0.rightMm, 0.01f)

        val row2Slot0 = slots[5]
        assertEquals(IdCardSpec.CARD_GAP_Y_MM, row2Slot0.topMm - slot0.bottomMm, 0.01f)
    }

    @Test
    fun pageCountCalculationIsAccurate() {
        assertEquals(0, IdCardSpec.pageCountForCards(0))
        assertEquals(1, IdCardSpec.pageCountForCards(1))
        assertEquals(1, IdCardSpec.pageCountForCards(10))
        assertEquals(2, IdCardSpec.pageCountForCards(11))
        assertEquals(3, IdCardSpec.pageCountForCards(25))
    }

    @Test
    fun qrCodeMatrixEncodesTraineeId() {
        val matrix = QrCodeGenerator.encodeMatrix("TV2023")
        assertTrue("QR matrix width should be >= 21 modules", matrix.width >= 21)
        assertEquals(matrix.width, matrix.height)
    }
}
