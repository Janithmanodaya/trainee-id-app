package com.traineeid.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Safely decodes camera/gallery images (JPEG, PNG, WebP, HEIC/HEIF) with memory-friendly
 * downsampling and automatic EXIF orientation correction.
 *
 * Uses Android's ImageDecoder on API 28+ (software allocator so Canvas/PDF rendering works
 * reliably) with a BitmapFactory + ExifInterface fallback for API 26-27 or unusual streams.
 */
object ImageHelper {

    private const val MAX_PHOTO_DIMENSION_PX = 1600

    fun decodeOrientedBitmap(file: File, maxDimensionPx: Int = MAX_PHOTO_DIMENSION_PX): Bitmap? {
        if (!file.exists() || file.length() <= 0L) return null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                val source = ImageDecoder.createSource(file)
                decodeWithImageDecoder(source, maxDimensionPx)
            }.getOrNull()
            if (decoded != null) return decoded
        }

        return decodeWithBitmapFactory(
            openStream = { FileInputStream(file) },
            readExifOrientation = {
                runCatching {
                    ExifInterface(file.absolutePath).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            },
            maxDimensionPx = maxDimensionPx
        )
    }

    fun decodeOrientedBitmap(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = MAX_PHOTO_DIMENSION_PX
    ): Bitmap? {
        // Prefer ImageDecoder directly on ContentResolver (single read, handles HEIC + EXIF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val directDecoded = runCatching {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                decodeWithImageDecoder(source, maxDimensionPx)
            }.getOrNull()
            if (directDecoded != null) return directDecoded
        }

        // Copy URI bytes once to a temp cache file to avoid providers that fail on repeated opens
        val tempFile = copyUriToTempFile(context, uri)
        if (tempFile != null) {
            return try {
                decodeOrientedBitmap(tempFile, maxDimensionPx)
            } finally {
                tempFile.delete()
            }
        }

        return decodeWithBitmapFactory(
            openStream = { context.contentResolver.openInputStream(uri) },
            readExifOrientation = {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        ExifInterface(stream).getAttributeInt(
                            ExifInterface.TAG_ORIENTATION,
                            ExifInterface.ORIENTATION_NORMAL
                        )
                    } ?: ExifInterface.ORIENTATION_NORMAL
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            },
            maxDimensionPx = maxDimensionPx
        )
    }

    /**
     * Copies a content URI into a local cache file in a single stream read so subsequent
     * processing and decoding never fail on one-shot ContentProvider streams.
     */
    fun copyUriToTempFile(context: Context, uri: Uri): File? {
        return runCatching {
            val cacheDir = File(context.cacheDir, "camera").apply { mkdirs() }
            val tempFile = File(cacheDir, "import_${System.currentTimeMillis()}.tmp")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            if (tempFile.exists() && tempFile.length() > 0L) {
                tempFile
            } else {
                tempFile.delete()
                null
            }
        }.getOrNull()
    }

    /**
     * Crops a captured portrait photo to match the exact ID portrait guide frame shown on screen
     * (34.0 : 41.5 aspect ratio) and optionally mirrors horizontally for front-camera shots.
     */
    fun cropToPortraitGuide(
        source: Bitmap,
        guideRectNormalized: NormalizedRect,
        previewWidth: Int,
        previewHeight: Int,
        mirrorHorizontally: Boolean
    ): Bitmap {
        val working = if (mirrorHorizontally) {
            val matrix = Matrix().apply { postScale(-1f, 1f) }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true).also {
                if (it !== source) source.recycle()
            }
        } else {
            source
        }

        if (previewWidth <= 0 || previewHeight <= 0) {
            return cropCenterToAspectRatio(working, IdCardSpec.PHOTO_ASPECT_RATIO)
        }

        // PreviewView uses FILL_CENTER: compute the sub-region of `working` visible in the preview
        val imgW = working.width.toFloat()
        val imgH = working.height.toFloat()
        val imgAspect = imgW / imgH
        val previewAspect = previewWidth.toFloat() / previewHeight.toFloat()

        val visibleLeft: Float
        val visibleTop: Float
        val visibleWidth: Float
        val visibleHeight: Float

        if (imgAspect > previewAspect) {
            // Image is wider than preview -> left and right edges are clipped by FILL_CENTER
            visibleHeight = imgH
            visibleWidth = imgH * previewAspect
            visibleLeft = (imgW - visibleWidth) / 2f
            visibleTop = 0f
        } else {
            // Image is taller than preview -> top and bottom edges are clipped by FILL_CENTER
            visibleWidth = imgW
            visibleHeight = imgW / previewAspect
            visibleLeft = 0f
            visibleTop = (imgH - visibleHeight) / 2f
        }

        val cropLeft = (visibleLeft + guideRectNormalized.left * visibleWidth)
            .roundToInt().coerceIn(0, working.width - 1)
        val cropTop = (visibleTop + guideRectNormalized.top * visibleHeight)
            .roundToInt().coerceIn(0, working.height - 1)
        val cropRight = (visibleLeft + guideRectNormalized.right * visibleWidth)
            .roundToInt().coerceIn(cropLeft + 1, working.width)
        val cropBottom = (visibleTop + guideRectNormalized.bottom * visibleHeight)
            .roundToInt().coerceIn(cropTop + 1, working.height)

        val cropW = (cropRight - cropLeft).coerceAtLeast(1)
        val cropH = (cropBottom - cropTop).coerceAtLeast(1)

        val cropped = Bitmap.createBitmap(working, cropLeft, cropTop, cropW, cropH)
        if (cropped !== working) {
            working.recycle()
        }
        return cropped
    }

    private fun cropCenterToAspectRatio(source: Bitmap, targetAspect: Float): Bitmap {
        val srcRect = IdCardRenderer.computeCenterCropRect(
            srcWidth = source.width,
            srcHeight = source.height,
            dstAspectRatio = targetAspect
        )
        val cropped = Bitmap.createBitmap(
            source,
            srcRect.left,
            srcRect.top,
            srcRect.width().coerceAtLeast(1),
            srcRect.height().coerceAtLeast(1)
        )
        if (cropped !== source) {
            source.recycle()
        }
        return cropped
    }

    data class NormalizedRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    )

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(
        source: ImageDecoder.Source,
        maxDimensionPx: Int
    ): Bitmap {
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val srcW = info.size.width
            val srcH = info.size.height
            val largest = max(srcW, srcH)
            if (largest > maxDimensionPx && srcW > 0 && srcH > 0) {
                val scale = maxDimensionPx.toFloat() / largest.toFloat()
                val targetW = (srcW * scale).roundToInt().coerceAtLeast(1)
                val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)
                decoder.setTargetSize(targetW, targetH)
            }
        }
    }

    private fun decodeWithBitmapFactory(
        openStream: () -> InputStream?,
        readExifOrientation: () -> Int,
        maxDimensionPx: Int
    ): Bitmap? {
        val orientation = readExifOrientation()
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        openStream()?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        } ?: return null

        val rawWidth = boundsOptions.outWidth
        val rawHeight = boundsOptions.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) return null

        var sampleSize = 1
        val largestSide = max(rawWidth, rawHeight)
        while (largestSide / (sampleSize * 2) >= maxDimensionPx) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = openStream()?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        return applyExifOrientation(decoded, orientation)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }

        val rotated = Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            true
        )
        if (rotated !== bitmap) {
            bitmap.recycle()
        }
        return rotated
    }
}
