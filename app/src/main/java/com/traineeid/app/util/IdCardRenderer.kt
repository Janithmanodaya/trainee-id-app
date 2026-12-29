package com.traineeid.app.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.min

/**
 * Renders a Trainee ID card at exact Sri Lankan ID card (ISO/IEC 7810 ID-1) proportions:
 * - Top center: Trainee ID number (e.g., TV2023)
 * - Middle: Center-cropped trainee photo
 * - Bottom center: Compact, scannable QR code encoding the trainee ID number
 *
 * Uses millimeter-relative coordinates so the card looks identical at 300 DPI PNG
 * and inside vector-crisp A4 PDF sheets.
 */
object IdCardRenderer {

    private val ACCENT_NAVY = Color.parseColor("#1E3A8A")
    private val TEXT_DARK = Color.parseColor("#0F172A")
    private val DIVIDER_GRAY = Color.parseColor("#CBD5E1")
    private val PHOTO_BORDER = Color.parseColor("#94A3B8")
    private val PHOTO_PLACEHOLDER_BG = Color.parseColor("#F1F5F9")
    private val CUT_BORDER_COLOR = Color.parseColor("#475569")

    /**
     * Renders a standalone 300 DPI PNG-ready Bitmap (638 x 1011 px) for a single ID card.
     */
    fun renderCardBitmap(idNumber: String, photoBitmap: Bitmap): Bitmap {
        val width = IdCardSpec.CARD_WIDTH_PX
        val height = IdCardSpec.CARD_HEIGHT_PX
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawCard(
            canvas = canvas,
            bounds = RectF(0f, 0f, width.toFloat(), height.toFloat()),
            idNumber = idNumber,
            photoBitmap = photoBitmap,
            drawCutBorder = false
        )
        return bitmap
    }

    /**
     * Draws a complete ID card inside [bounds] on [canvas].
     * When [drawCutBorder] is true (used in A4 PDF export), draws a dashed cutting border
     * along the exact 53.98 mm x 85.60 mm perimeter plus corner crop marks.
     */
    fun drawCard(
        canvas: Canvas,
        bounds: RectF,
        idNumber: String,
        photoBitmap: Bitmap?,
        drawCutBorder: Boolean
    ) {
        val scale = bounds.width() / IdCardSpec.CARD_WIDTH_MM // canvas units per mm
        fun mm(value: Float): Float = value * scale

        val left = bounds.left
        val top = bounds.top
        val right = bounds.right
        val bottom = bounds.bottom
        val centerX = bounds.centerX()

        // 1. White card background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawRect(bounds, bgPaint)

        // 2. Subtle top accent bar (1.8 mm)
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ACCENT_NAVY
            style = Paint.Style.FILL
        }
        canvas.drawRect(left, top, right, top + mm(1.8f), accentPaint)

        // 3. Top center ID number (e.g., TV2023)
        val idTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = mm(6.6f)
            letterSpacing = 0.06f
        }
        val fontMetrics = idTextPaint.fontMetrics
        val headerTop = top + mm(2.2f)
        val headerBottom = top + mm(15.2f)
        val textBaselineY = (headerTop + headerBottom) / 2f - (fontMetrics.ascent + fontMetrics.descent) / 2f
        canvas.drawText(idNumber, centerX, textBaselineY, idTextPaint)

        // Subtle divider line below header
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DIVIDER_GRAY
            strokeWidth = mm(0.30f)
            style = Paint.Style.STROKE
        }
        canvas.drawLine(
            left + mm(4.5f),
            top + mm(15.6f),
            right - mm(4.5f),
            top + mm(15.6f),
            dividerPaint
        )

        // 4. Middle trainee photo (34.0 mm wide x 41.5 mm tall, centered)
        val photoWidth = mm(34.0f)
        val photoHeight = mm(41.5f)
        val photoLeft = centerX - photoWidth / 2f
        val photoTop = top + mm(18.2f)
        val photoRect = RectF(photoLeft, photoTop, photoLeft + photoWidth, photoTop + photoHeight)

        val photoBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PHOTO_PLACEHOLDER_BG
            style = Paint.Style.FILL
        }
        canvas.drawRect(photoRect, photoBgPaint)

        if (photoBitmap != null && !photoBitmap.isRecycled) {
            val srcRect = computeCenterCropRect(
                srcWidth = photoBitmap.width,
                srcHeight = photoBitmap.height,
                dstAspectRatio = photoRect.width() / photoRect.height()
            )
            val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(photoBitmap, srcRect, photoRect, bitmapPaint)
        }

        val photoBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PHOTO_BORDER
            strokeWidth = mm(0.35f)
            style = Paint.Style.STROKE
        }
        canvas.drawRect(photoRect, photoBorderPaint)

        // 5. Bottom small QR code (18.0 mm x 18.0 mm, centered below photo)
        val qrSize = mm(18.0f)
        val qrLeft = centerX - qrSize / 2f
        val qrTop = top + mm(62.8f)
        val qrRect = RectF(qrLeft, qrTop, qrLeft + qrSize, qrTop + qrSize)
        drawVectorQrCode(canvas, idNumber, qrRect)

        // 6. Subtle bottom accent line (1.0 mm)
        canvas.drawRect(left, bottom - mm(1.0f), right, bottom, accentPaint)

        // 7. Card outline or dashed cut border + corner crop marks
        if (drawCutBorder) {
            drawCutGuides(canvas, bounds, scale)
        } else {
            val cardOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = DIVIDER_GRAY
                strokeWidth = mm(0.35f)
                style = Paint.Style.STROKE
            }
            val inset = mm(0.18f)
            canvas.drawRect(
                left + inset,
                top + inset,
                right - inset,
                bottom - inset,
                cardOutlinePaint
            )
        }
    }

    /**
     * Draws QR code modules directly as crisp rectangles on the Canvas (infinite resolution in PDF).
     */
    private fun drawVectorQrCode(canvas: Canvas, content: String, targetRect: RectF) {
        val matrix = QrCodeGenerator.encodeMatrix(content)
        val matrixWidth = matrix.width
        val matrixHeight = matrix.height
        if (matrixWidth <= 0 || matrixHeight <= 0) return

        // Add a 1-module white quiet zone inside targetRect for reliable scanning
        val quietModules = 1f
        val totalModules = maxOf(matrixWidth, matrixHeight) + quietModules * 2f
        val moduleSize = min(targetRect.width(), targetRect.height()) / totalModules
        val offsetX = targetRect.left + (targetRect.width() - totalModules * moduleSize) / 2f + quietModules * moduleSize
        val offsetY = targetRect.top + (targetRect.height() - totalModules * moduleSize) / 2f + quietModules * moduleSize

        val whitePaint = Paint().apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawRect(targetRect, whitePaint)

        val modulePaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
        }

        // Tiny overlap (0.04 of module) avoids hairline subpixel seams in some PDF viewers
        val overlap = moduleSize * 0.04f
        for (y in 0 until matrixHeight) {
            for (x in 0 until matrixWidth) {
                if (matrix.get(x, y)) {
                    val ml = offsetX + x * moduleSize
                    val mt = offsetY + y * moduleSize
                    canvas.drawRect(
                        ml,
                        mt,
                        ml + moduleSize + overlap,
                        mt + moduleSize + overlap,
                        modulePaint
                    )
                }
            }
        }
    }

    /**
     * Draws a dashed cutting border along the exact card edge plus short corner crop marks
     * extending slightly outside the card so scissors or a paper trimmer can align precisely.
     */
    private fun drawCutGuides(canvas: Canvas, bounds: RectF, scalePerMm: Float) {
        fun mm(value: Float): Float = value * scalePerMm

        val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = CUT_BORDER_COLOR
            style = Paint.Style.STROKE
            strokeWidth = mm(0.22f)
            pathEffect = DashPathEffect(floatArrayOf(mm(1.2f), mm(0.9f)), 0f)
        }
        canvas.drawRect(bounds, dashedPaint)

        // Solid corner crop marks just outside each corner (within the 2.5 mm / 4.0 mm gap)
        val cropPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = mm(0.25f)
        }
        val markGap = mm(0.3f)
        val markLen = mm(1.0f)

        val l = bounds.left
        val t = bounds.top
        val r = bounds.right
        val b = bounds.bottom

        // Top-left corner
        canvas.drawLine(l - markGap - markLen, t, l - markGap, t, cropPaint)
        canvas.drawLine(l, t - markGap - markLen, l, t - markGap, cropPaint)
        // Top-right corner
        canvas.drawLine(r + markGap, t, r + markGap + markLen, t, cropPaint)
        canvas.drawLine(r, t - markGap - markLen, r, t - markGap, cropPaint)
        // Bottom-left corner
        canvas.drawLine(l - markGap - markLen, b, l - markGap, b, cropPaint)
        canvas.drawLine(l, b + markGap, l, b + markGap + markLen, cropPaint)
        // Bottom-right corner
        canvas.drawLine(r + markGap, b, r + markGap + markLen, b, cropPaint)
        canvas.drawLine(r, b + markGap, r, b + markGap + markLen, cropPaint)
    }

    /**
     * Computes a center-crop source rectangle from a photo so it fills [dstAspectRatio]
     * cleanly without stretching. Biases vertical crop slightly toward the upper portion
     * (40% from top) so portrait faces stay well-framed.
     */
    internal fun computeCenterCropRect(
        srcWidth: Int,
        srcHeight: Int,
        dstAspectRatio: Float
    ): Rect {
        val srcAspect = srcWidth.toFloat() / srcHeight.toFloat()
        return if (srcAspect > dstAspectRatio) {
            // Source is wider than destination -> crop left & right evenly
            val croppedWidth = (srcHeight * dstAspectRatio).toInt().coerceIn(1, srcWidth)
            val left = (srcWidth - croppedWidth) / 2
            Rect(left, 0, left + croppedWidth, srcHeight)
        } else {
            // Source is taller than destination -> crop top & bottom (slightly upper-biased for faces)
            val croppedHeight = (srcWidth / dstAspectRatio).toInt().coerceIn(1, srcHeight)
            val top = ((srcHeight - croppedHeight) * 0.4f).toInt().coerceIn(0, srcHeight - croppedHeight)
            Rect(0, top, srcWidth, top + croppedHeight)
        }
    }
}
