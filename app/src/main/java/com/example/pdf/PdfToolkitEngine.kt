package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.example.domain.model.ImagePdfPageSize
import com.example.domain.model.ImagePdfQuality
import com.example.domain.model.PdfDocumentInfo
import com.example.domain.model.ToolkitPdfResult
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

class PdfToolkitEngine(
    private val context: Context,
    private val storageManager: PdfStorageManager
) {
    suspend fun mergePdfs(
        documents: List<PdfDocumentInfo>,
        onProgress: (Float) -> Unit
    ): Result<ToolkitPdfResult> = withContext(Dispatchers.IO) {
        if (documents.size < 2) {
            return@withContext Result.failure(IllegalArgumentException("Select at least 2 PDFs to merge."))
        }
        PDFBoxResourceLoader.init(context.applicationContext)

        val tempInputs = mutableListOf<File>()
        val outputFile = storageManager.createWorkFile("merged")
        try {
            val merger = PDFMergerUtility()
            documents.forEachIndexed { index, doc ->
                currentCoroutineContext().ensureActive()
                val tmp = storageManager.createWorkFile("merge_in_$index")
                storageManager.copyUriToFile(Uri.parse(doc.uriString), tmp)
                tempInputs.add(tmp)
                merger.addSource(tmp)
                onProgress(((index + 1).toFloat() / (documents.size + 1).toFloat()) * 0.6f)
            }

            merger.destinationFileName = outputFile.absolutePath
            merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
            onProgress(0.95f)

            val totalPages = PDDocument.load(outputFile, MemoryUsageSetting.setupTempFileOnly()).use { it.numberOfPages }
            val firstBase = documents.first().displayName.removeSuffix(".pdf").removeSuffix(".PDF")
            Result.success(
                ToolkitPdfResult(
                    tempFilePath = outputFile.absolutePath,
                    suggestedName = "${firstBase}_merged.pdf",
                    sizeBytes = outputFile.length(),
                    pageCount = totalPages
                )
            )
        } catch (e: CancellationException) {
            outputFile.delete()
            throw e
        } catch (e: Exception) {
            outputFile.delete()
            Result.failure(IllegalStateException("Could not merge PDFs: ${e.message ?: "Invalid structure"}", e))
        } finally {
            tempInputs.forEach { it.delete() }
        }
    }

    suspend fun extractPages(
        document: PdfDocumentInfo,
        rangeExpression: String,
        onProgress: (Float) -> Unit
    ): Result<ToolkitPdfResult> = withContext(Dispatchers.IO) {
        PDFBoxResourceLoader.init(context.applicationContext)
        val parsedPages = parsePageRanges(rangeExpression, document.pageCount)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Enter valid page numbers between 1 and ${document.pageCount} (e.g. 1-3, 5).")
            )

        val srcFile = storageManager.createWorkFile("split_src")
        val outputFile = storageManager.createWorkFile("split_out")
        try {
            storageManager.copyUriToFile(Uri.parse(document.uriString), srcFile)
            onProgress(0.25f)

            PDDocument.load(srcFile, MemoryUsageSetting.setupTempFileOnly()).use { sourceDoc ->
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { targetDoc ->
                    parsedPages.forEachIndexed { idx, oneBasedPage ->
                        currentCoroutineContext().ensureActive()
                        val page = sourceDoc.getPage(oneBasedPage - 1)
                        targetDoc.importPage(page)
                        onProgress(0.25f + (0.65f * ((idx + 1).toFloat() / parsedPages.size.toFloat())))
                    }
                    targetDoc.save(outputFile)
                }
            }

            val base = document.displayName.removeSuffix(".pdf").removeSuffix(".PDF")
            Result.success(
                ToolkitPdfResult(
                    tempFilePath = outputFile.absolutePath,
                    suggestedName = "${base}_pages.pdf",
                    sizeBytes = outputFile.length(),
                    pageCount = parsedPages.size
                )
            )
        } catch (e: CancellationException) {
            outputFile.delete()
            throw e
        } catch (e: Exception) {
            outputFile.delete()
            Result.failure(IllegalStateException("Could not extract pages: ${e.message ?: "Error"}", e))
        } finally {
            srcFile.delete()
        }
    }

    suspend fun splitAllPagesToFolder(
        document: PdfDocumentInfo,
        treeUri: Uri,
        onProgress: (Int, Int) -> Unit
    ): Result<List<Uri>> = withContext(Dispatchers.IO) {
        PDFBoxResourceLoader.init(context.applicationContext)
        val srcFile = storageManager.createWorkFile("split_all_src")
        val splitDocs = mutableListOf<PDDocument>()
        val createdUris = mutableListOf<Uri>()
        try {
            storageManager.copyUriToFile(Uri.parse(document.uriString), srcFile)
            val base = document.displayName.removeSuffix(".pdf").removeSuffix(".PDF")

            PDDocument.load(srcFile, MemoryUsageSetting.setupTempFileOnly()).use { sourceDoc ->
                val splitter = Splitter()
                splitter.setSplitAtPage(1)
                splitDocs.addAll(splitter.split(sourceDoc))
                val total = splitDocs.size
                splitDocs.forEachIndexed { index, singleDoc ->
                    currentCoroutineContext().ensureActive()
                    val tempPart = storageManager.createWorkFile("part_${index + 1}")
                    try {
                        singleDoc.save(tempPart)
                        val fileName = "${base}_page_${index + 1}.pdf"
                        val (createdUri, _) = storageManager.writeFileToDocumentTree(tempPart, treeUri, fileName)
                        createdUris.add(createdUri)
                        onProgress(index + 1, total)
                    } finally {
                        tempPart.delete()
                        runCatching { singleDoc.close() }
                    }
                }
                Result.success(createdUris)
            }
        } catch (e: CancellationException) {
            splitDocs.forEach { runCatching { it.close() } }
            throw e
        } catch (e: Exception) {
            splitDocs.forEach { runCatching { it.close() } }
            Result.failure(IllegalStateException("Split failed: ${e.message ?: "Unable to write pages"}", e))
        } finally {
            srcFile.delete()
        }
    }

    suspend fun imagesToPdf(
        imageUris: List<Uri>,
        pageSize: ImagePdfPageSize,
        quality: ImagePdfQuality,
        outputFileName: String,
        onProgress: (Int, Int) -> Unit
    ): Result<ToolkitPdfResult> = withContext(Dispatchers.IO) {
        if (imageUris.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Select at least 1 image."))
        }
        PDFBoxResourceLoader.init(context.applicationContext)

        val outputFile = storageManager.createWorkFile("img2pdf")
        try {
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                imageUris.forEachIndexed { index, uri ->
                    currentCoroutineContext().ensureActive()
                    val bitmap = decodeScaledOrientedBitmap(uri, quality.maxDimPx)
                        ?: throw IllegalStateException("Could not decode image #${index + 1}.")

                    try {
                        val pageRect = when (pageSize) {
                            ImagePdfPageSize.FIT_IMAGE -> PDRectangle(bitmap.width.toFloat(), bitmap.height.toFloat())
                            ImagePdfPageSize.A4 -> PDRectangle.A4
                            ImagePdfPageSize.LETTER -> PDRectangle.LETTER
                        }
                        val page = PDPage(pageRect)
                        doc.addPage(page)

                        val jpegXObj = JPEGFactory.createFromImage(doc, bitmap, quality.jpegQuality / 100f)
                        PDPageContentStream(doc, page).use { cs ->
                            if (pageSize == ImagePdfPageSize.FIT_IMAGE) {
                                cs.drawImage(jpegXObj, 0f, 0f, pageRect.width, pageRect.height)
                            } else {
                                val margin = 24f
                                val availW = (pageRect.width - margin * 2).coerceAtLeast(10f)
                                val availH = (pageRect.height - margin * 2).coerceAtLeast(10f)
                                val scale = min(availW / bitmap.width.toFloat(), availH / bitmap.height.toFloat())
                                val drawW = bitmap.width * scale
                                val drawH = bitmap.height * scale
                                val x = (pageRect.width - drawW) / 2f
                                val y = (pageRect.height - drawH) / 2f
                                cs.drawImage(jpegXObj, x, y, drawW, drawH)
                            }
                        }
                    } finally {
                        bitmap.recycle()
                    }
                    onProgress(index + 1, imageUris.size)
                }
                doc.save(outputFile)
            }

            val cleanName = if (outputFileName.lowercase().endsWith(".pdf")) {
                outputFileName
            } else {
                "$outputFileName.pdf"
            }

            Result.success(
                ToolkitPdfResult(
                    tempFilePath = outputFile.absolutePath,
                    suggestedName = cleanName,
                    sizeBytes = outputFile.length(),
                    pageCount = imageUris.size
                )
            )
        } catch (e: CancellationException) {
            outputFile.delete()
            throw e
        } catch (e: Exception) {
            outputFile.delete()
            Result.failure(IllegalStateException("Could not create PDF from images: ${e.message}", e))
        }
    }

    private fun decodeScaledOrientedBitmap(uri: Uri, maxDimPx: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        while (max(rawW / sampleSize, rawH / sampleSize) > maxDimPx * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        val rotationDegrees = context.contentResolver.openInputStream(uri)?.use { stream ->
            runCatching {
                when (ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }.getOrDefault(0f)
        } ?: 0f

        val rotated = if (rotationDegrees != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDegrees) }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val maxSide = max(rotated.width, rotated.height)
        val scaled = if (maxSide > maxDimPx) {
            val ratio = maxDimPx.toFloat() / maxSide.toFloat()
            val w = (rotated.width * ratio).toInt().coerceAtLeast(1)
            val h = (rotated.height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(rotated, w, h, true).also {
                if (it !== rotated) rotated.recycle()
            }
        } else {
            rotated
        }

        // Flatten onto crisp white background for clean PDF JPEG embedding
        val flat = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(flat)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(scaled, 0f, 0f, null)
        scaled.recycle()
        return flat
    }

    companion object {
        fun parsePageRanges(expression: String, maxPage: Int): List<Int>? {
            if (expression.isBlank() || maxPage <= 0) return null
            val pages = linkedSetOf<Int>()
            val tokens = expression.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return null

            for (token in tokens) {
                if (token.contains("-")) {
                    val parts = token.split("-").map { it.trim() }
                    if (parts.size != 2) return null
                    val start = parts[0].toIntOrNull() ?: return null
                    val end = parts[1].toIntOrNull() ?: return null
                    if (start < 1 || end > maxPage || start > end) return null
                    for (p in start..end) pages.add(p)
                } else {
                    val single = token.toIntOrNull() ?: return null
                    if (single < 1 || single > maxPage) return null
                    pages.add(single)
                }
            }
            return pages.toList().takeIf { it.isNotEmpty() }
        }
    }
}
