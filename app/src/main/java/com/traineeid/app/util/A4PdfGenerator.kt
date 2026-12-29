package com.traineeid.app.util

import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.traineeid.app.model.TraineeIdCard
import java.io.File
import java.io.FileOutputStream

/**
 * Generates an ISO A4 Landscape PDF sheet containing all trainee ID cards at exact
 * standard Sri Lankan ID card dimensions (53.98 mm x 85.60 mm), fitting the maximum
 * uniform grid of 10 cards per A4 page (5 columns x 2 rows) with dashed cut borders
 * and corner crop marks.
 */
object A4PdfGenerator {

    private val FOOTER_TEXT_COLOR = Color.parseColor("#64748B")

    fun generatePdf(cards: List<TraineeIdCard>, outputFile: File): File {
        require(cards.isNotEmpty()) { "Cannot generate PDF with no ID cards." }

        val document = PdfDocument()
        try {
            val pages = cards.chunked(IdCardSpec.CARDS_PER_A4_PAGE)
            val totalPages = pages.size

            pages.forEachIndexed { pageIndex, pageCards ->
                val pageNumber = pageIndex + 1
                val pageInfo = PdfDocument.PageInfo.Builder(
                    IdCardSpec.A4_PAGE_WIDTH_PT,
                    IdCardSpec.A4_PAGE_HEIGHT_PT,
                    pageNumber
                ).create()

                val page = document.startPage(pageInfo)
                val canvas = page.canvas

                // Pure white A4 sheet background
                canvas.drawColor(Color.WHITE)

                pageCards.forEachIndexed { slotIndex, card ->
                    val slotMm = IdCardSpec.cardSlotMm(slotIndex)
                    val cardBoundsPt = RectF(
                        IdCardSpec.mmToPoints(slotMm.leftMm),
                        IdCardSpec.mmToPoints(slotMm.topMm),
                        IdCardSpec.mmToPoints(slotMm.rightMm),
                        IdCardSpec.mmToPoints(slotMm.bottomMm)
                    )

                    val photoBitmap = ImageHelper.decodeOrientedBitmap(
                        file = card.photoFile,
                        maxDimensionPx = 1000
                    )
                    try {
                        IdCardRenderer.drawCard(
                            canvas = canvas,
                            bounds = cardBoundsPt,
                            idNumber = card.idNumber,
                            photoBitmap = photoBitmap,
                            drawCutBorder = true
                        )
                    } finally {
                        photoBitmap?.recycle()
                    }
                }

                // Subtle print-scale guide footer inside bottom margin
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = FOOTER_TEXT_COLOR
                    textAlign = Paint.Align.CENTER
                    textSize = 7.5f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                }
                val footerText =
                    "Trainee ID Sheet  •  Page $pageNumber of $totalPages  •  " +
                        "Standard Sri Lankan ID Size (53.98 × 85.60 mm)  •  Print at 100% Actual Size"
                val footerY = IdCardSpec.A4_PAGE_HEIGHT_PT - IdCardSpec.mmToPoints(5.5f)
                canvas.drawText(
                    footerText,
                    IdCardSpec.A4_PAGE_WIDTH_PT / 2f,
                    footerY,
                    footerPaint
                )

                document.finishPage(page)
            }

            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { fos ->
                document.writeTo(fos)
            }
            return outputFile
        } finally {
            document.close()
        }
    }
}
