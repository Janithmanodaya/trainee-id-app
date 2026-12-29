package com.traineeid.app.util

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Physical dimensions and layout constants for:
 * - Standard Sri Lankan National ID Card (ISO/IEC 7810 ID-1 / CR80): 53.98 mm x 85.60 mm (portrait)
 * - Standard ISO A4 Landscape Print Sheet: 297.0 mm x 210.0 mm
 *
 * A4 Landscape fits a maximum uniform grid of 5 columns x 2 rows = 10 upright ID cards per page
 * with comfortable printer margins (8.55 mm L/R, 17.40 mm T/B) and dedicated cutting gaps.
 */
object IdCardSpec {
    const val MM_PER_INCH = 25.4f
    const val PDF_POINTS_PER_INCH = 72f

    // ISO/IEC 7810 ID-1 (Standard Sri Lankan NIC card size) in portrait orientation
    const val CARD_WIDTH_MM = 53.98f
    const val CARD_HEIGHT_MM = 85.60f

    // Portrait photo box dimensions inside the ID card (mm)
    const val PHOTO_WIDTH_MM = 34.0f
    const val PHOTO_HEIGHT_MM = 41.5f
    const val PHOTO_ASPECT_RATIO = PHOTO_WIDTH_MM / PHOTO_HEIGHT_MM

    // 300 DPI raster dimensions for crisp PNG export & preview (~638 x 1011 px)
    const val RENDER_DPI = 300f
    val CARD_WIDTH_PX: Int = mmToPixels(CARD_WIDTH_MM, RENDER_DPI)
    val CARD_HEIGHT_PX: Int = mmToPixels(CARD_HEIGHT_MM, RENDER_DPI)

    // Standard ISO A4 Landscape dimensions in mm (fits 10 upright portrait ID cards)
    const val A4_LANDSCAPE_WIDTH_MM = 297.0f
    const val A4_LANDSCAPE_HEIGHT_MM = 210.0f

    // A4 Landscape dimensions in PDF points (1/72 inch)
    val A4_PAGE_WIDTH_PT: Int = mmToPoints(A4_LANDSCAPE_WIDTH_MM).roundToInt()   // 842 pt
    val A4_PAGE_HEIGHT_PT: Int = mmToPoints(A4_LANDSCAPE_HEIGHT_MM).roundToInt() // 595 pt

    // Maximum uniform grid on A4: 5 columns x 2 rows = 10 cards per page
    const val GRID_COLUMNS = 5
    const val GRID_ROWS = 2
    const val CARDS_PER_A4_PAGE = GRID_COLUMNS * GRID_ROWS

    // Spacing between cards for clean cutting (mm)
    const val CARD_GAP_X_MM = 2.5f
    const val CARD_GAP_Y_MM = 4.0f

    // Derived centered page margins (mm)
    val TOTAL_GRID_WIDTH_MM: Float =
        GRID_COLUMNS * CARD_WIDTH_MM + (GRID_COLUMNS - 1) * CARD_GAP_X_MM
    val TOTAL_GRID_HEIGHT_MM: Float =
        GRID_ROWS * CARD_HEIGHT_MM + (GRID_ROWS - 1) * CARD_GAP_Y_MM

    val PAGE_MARGIN_X_MM: Float = (A4_LANDSCAPE_WIDTH_MM - TOTAL_GRID_WIDTH_MM) / 2f
    val PAGE_MARGIN_Y_MM: Float = (A4_LANDSCAPE_HEIGHT_MM - TOTAL_GRID_HEIGHT_MM) / 2f

    data class CardSlotMm(
        val column: Int,
        val row: Int,
        val leftMm: Float,
        val topMm: Float,
        val widthMm: Float = CARD_WIDTH_MM,
        val heightMm: Float = CARD_HEIGHT_MM
    ) {
        val rightMm: Float get() = leftMm + widthMm
        val bottomMm: Float get() = topMm + heightMm
    }

    fun mmToPoints(mm: Float): Float = (mm / MM_PER_INCH) * PDF_POINTS_PER_INCH

    fun mmToPixels(mm: Float, dpi: Float = RENDER_DPI): Int =
        ((mm / MM_PER_INCH) * dpi).roundToInt()

    fun pageCountForCards(cardCount: Int): Int {
        if (cardCount <= 0) return 0
        return ceil(cardCount.toDouble() / CARDS_PER_A4_PAGE.toDouble()).toInt()
    }

    /**
     * Returns the exact physical position (in mm) of the [indexOnPage]-th card (0..9) on an A4 page.
     */
    fun cardSlotMm(indexOnPage: Int): CardSlotMm {
        require(indexOnPage in 0 until CARDS_PER_A4_PAGE) {
            "indexOnPage must be in 0..${CARDS_PER_A4_PAGE - 1}, got $indexOnPage"
        }
        val row = indexOnPage / GRID_COLUMNS
        val col = indexOnPage % GRID_COLUMNS
        val leftMm = PAGE_MARGIN_X_MM + col * (CARD_WIDTH_MM + CARD_GAP_X_MM)
        val topMm = PAGE_MARGIN_Y_MM + row * (CARD_HEIGHT_MM + CARD_GAP_Y_MM)
        return CardSlotMm(
            column = col,
            row = row,
            leftMm = leftMm,
            topMm = topMm
        )
    }
}
