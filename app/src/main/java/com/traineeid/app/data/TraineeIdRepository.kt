package com.traineeid.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.traineeid.app.model.TraineeIdCard
import com.traineeid.app.util.A4PdfGenerator
import com.traineeid.app.util.IdCardRenderer
import com.traineeid.app.util.ImageHelper
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PdfExportResult(
    val internalFile: File,
    val contentUri: Uri,
    val fileName: String,
    val savedToDownloads: Boolean
)

/**
 * Handles saving captured trainee photos by their validated ID name (e.g. TV2023.jpg),
 * generating & persisting 300 DPI Sri Lankan ID card PNGs, loading existing cards,
 * and exporting all ID cards to an A4 multi-card PDF file.
 */
class TraineeIdRepository(private val context: Context) {

    private val photosDir: File
        get() = File(context.filesDir, "photos").apply { mkdirs() }

    private val cardsDir: File
        get() = File(context.filesDir, "cards").apply { mkdirs() }

    private val exportsDir: File
        get() = File(context.filesDir, "exports").apply { mkdirs() }

    private val cameraCacheDir: File
        get() = File(context.cacheDir, "camera").apply { mkdirs() }

    val authority: String
        get() = "${context.packageName}.fileprovider"

    fun createTempCameraCapture(): Pair<File, Uri> {
        val file = File(cameraCacheDir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, authority, file)
        return file to uri
    }

    fun getUriForFile(file: File): Uri =
        FileProvider.getUriForFile(context, authority, file)

    fun loadAllCards(): List<TraineeIdCard> {
        val cardFiles = cardsDir.listFiles { file ->
            file.isFile && file.name.endsWith("_ID.png")
        } ?: return emptyList()

        return cardFiles.mapNotNull { cardFile ->
            val idNumber = cardFile.name.removeSuffix("_ID.png")
            val photoFile = File(photosDir, "$idNumber.jpg")
            if (photoFile.exists()) {
                TraineeIdCard(
                    idNumber = idNumber,
                    photoFile = photoFile,
                    cardFile = cardFile,
                    createdAtMillis = cardFile.lastModified()
                )
            } else {
                null
            }
        }.sortedByDescending { it.createdAtMillis }
    }

    /**
     * Saves the trainee photo as `<idNumber>.jpg` (both in app storage and device Gallery
     * under `Pictures/TraineeID/`), automatically renders the Sri Lankan ID card image
     * (`<idNumber>_ID.png`), and returns the created [TraineeIdCard].
     */
    fun savePhotoAndGenerateCard(
        idNumber: String,
        sourceFile: File? = null,
        sourceUri: Uri? = null
    ): TraineeIdCard {
        val orientedBitmap = when {
            sourceFile != null -> ImageHelper.decodeOrientedBitmap(sourceFile)
            sourceUri != null -> ImageHelper.decodeOrientedBitmap(context, sourceUri)
            else -> null
        } ?: throw IllegalStateException("Could not decode the captured photo.")

        try {
            // 1. Save photo named exactly by the trainee ID (e.g., TV2023.jpg)
            val savedPhotoFile = File(photosDir, "$idNumber.jpg")
            FileOutputStream(savedPhotoFile).use { fos ->
                orientedBitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }

            // Also mirror the photo into the phone's Pictures/TraineeID gallery folder
            savePhotoToGallery(idNumber, savedPhotoFile)

            // 2. Automatically generate the standard Sri Lankan ID card image (300 DPI PNG)
            val cardBitmap = IdCardRenderer.renderCardBitmap(idNumber, orientedBitmap)
            val savedCardFile = File(cardsDir, "${idNumber}_ID.png")
            try {
                FileOutputStream(savedCardFile).use { fos ->
                    cardBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
            } finally {
                cardBitmap.recycle()
            }

            return TraineeIdCard(
                idNumber = idNumber,
                photoFile = savedPhotoFile,
                cardFile = savedCardFile,
                createdAtMillis = savedCardFile.lastModified()
            )
        } finally {
            orientedBitmap.recycle()
        }
    }

    fun deleteCard(card: TraineeIdCard) {
        if (card.photoFile.exists()) card.photoFile.delete()
        if (card.cardFile.exists()) card.cardFile.delete()
    }

    fun exportAllToA4Pdf(cards: List<TraineeIdCard>): PdfExportResult {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "Trainee_IDs_A4_$timestamp.pdf"
        val internalFile = File(exportsDir, fileName)

        // Sort alphabetically by trainee ID number in the PDF sheet for easy office distribution
        val orderedCards = cards.sortedBy { it.idNumber }
        A4PdfGenerator.generatePdf(orderedCards, internalFile)

        val savedToDownloads = copyPdfToPublicDownloads(fileName, internalFile)
        val contentUri = getUriForFile(internalFile)

        return PdfExportResult(
            internalFile = internalFile,
            contentUri = contentUri,
            fileName = fileName,
            savedToDownloads = savedToDownloads
        )
    }

    private fun savePhotoToGallery(idNumber: String, photoFile: File) {
        runCatching {
            val fileName = "$idNumber.jpg"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/TraineeID"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return

            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(photoFile).use { input ->
                    input.copyTo(out)
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val completeValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, completeValues, null, null)
            }
        }
    }

    private fun copyPdfToPublicDownloads(fileName: String, sourcePdf: File): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(
                        MediaStore.Downloads.RELATIVE_PATH,
                        "${Environment.DIRECTORY_DOWNLOADS}/TraineeID"
                    )
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return false

                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourcePdf).use { input ->
                        input.copyTo(out)
                    }
                }

                val completeValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(uri, completeValues, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                )
                val targetDir = File(downloadsDir, "TraineeID").apply { mkdirs() }
                val targetFile = File(targetDir, fileName)
                FileInputStream(sourcePdf).use { input ->
                    FileOutputStream(targetFile).use { out ->
                        input.copyTo(out)
                    }
                }
                true
            }
        }.getOrDefault(false)
    }
}
