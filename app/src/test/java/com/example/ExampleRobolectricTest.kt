package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.compression.PdfCompressionEngine
import com.example.database.AppDatabase
import com.example.database.CompressionHistory
import com.example.domain.model.CompressionConfig
import com.example.domain.model.CompressionPreset
import com.example.domain.model.CompressionStatus
import com.example.domain.model.ImagePdfPageSize
import com.example.domain.model.ImagePdfQuality
import com.example.domain.model.PdfError
import com.example.domain.repository.CompressionOutcome
import com.example.domain.repository.InspectionOutcome
import com.example.pdf.PdfInspector
import com.example.pdf.PdfStorageManager
import com.example.pdf.PdfToolkitEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    private lateinit var context: Context
    private lateinit var storageManager: PdfStorageManager
    private lateinit var inspector: PdfInspector
    private lateinit var engine: PdfCompressionEngine
    private lateinit var toolkitEngine: PdfToolkitEngine

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        storageManager = PdfStorageManager(context)
        inspector = PdfInspector(context, storageManager)
        engine = PdfCompressionEngine(context, storageManager)
        toolkitEngine = PdfToolkitEngine(context, storageManager)
    }

    @Test
    fun `app name matches PDF Compressor`() {
        val appName = context.getString(R.string.app_name)
        assertEquals("PDF Compressor", appName)
    }

    @Test
    fun `home screen displays 2x2 folder grid without viewer or auto-save and settings holds auto-save`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("select_pdf_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_home").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_history").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_settings").assertIsDisplayed()

        composeTestRule.onNodeWithTag("home_lazy_column")
            .performScrollToNode(hasTestTag("folder_merge_split"))
        composeTestRule.onNodeWithTag("folder_compress").assertIsDisplayed()
        composeTestRule.onNodeWithTag("folder_batch").assertIsDisplayed()
        composeTestRule.onNodeWithTag("folder_merge_split").assertIsDisplayed()
        composeTestRule.onNodeWithTag("folder_images_to_pdf").assertIsDisplayed()

        composeTestRule.onNodeWithTag("folder_viewer").assertDoesNotExist()
        composeTestRule.onNodeWithTag("folder_auto_save").assertDoesNotExist()

        // Auto-Save remains accessible from Settings
        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("choose_auto_save_folder_button").assertIsDisplayed()

        // Navigate back Home and open Batch
        composeTestRule.onNodeWithTag("nav_home").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_lazy_column")
            .performScrollToNode(hasTestTag("folder_batch"))
        composeTestRule.onNodeWithTag("folder_batch").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("batch_add_pdfs_button").assertIsDisplayed()
    }

    @Test
    fun `share helper stages clean PDF filename URI for WhatsApp and other apps`() {
        val tempPdf = File(context.cacheDir, "out_internal_uuid.pdf")
        tempPdf.writeText("%PDF-1.4\n%%EOF")

        val stagedUri = com.example.utils.ShareAndOpenHelper.prepareShareUri(
            context = context,
            tempFilePath = tempPdf.absolutePath,
            desiredDisplayName = "Invoice_compressed"
        )
        assertTrue(stagedUri != null)
        assertTrue(stagedUri.toString().endsWith("Invoice_compressed.pdf"))

        tempPdf.delete()
    }

    @Test
    fun `compresses mixed text and image multi-page PDF and supports target file size`() = runTest {
        val sampleFile = File(context.cacheDir, "test_mixed_sample.pdf")
        createMixedSamplePdf(sampleFile, pageCount = 2)
        val originalBytes = sampleFile.length()
        val sampleUri = Uri.fromFile(sampleFile)

        val inspectOutcome = inspector.inspect(sampleUri)
        assertTrue(inspectOutcome is InspectionOutcome.Success)
        val info = (inspectOutcome as InspectionOutcome.Success).info
        assertEquals(2, info.pageCount)
        assertTrue(info.embeddedImageCount >= 1)

        val targetLimit = (originalBytes * 0.45).toLong().coerceAtLeast(15_000L)
        val compressOutcome = engine.compress(
            documentInfo = info,
            config = CompressionConfig.forPreset(CompressionPreset.TARGET_SIZE, targetLimit),
            onProgress = {}
        )
        assertTrue(compressOutcome is CompressionOutcome.Success)
        val result = (compressOutcome as CompressionOutcome.Success).result

        assertTrue("Expected compressed file to be smaller than $originalBytes, got ${result.compressedSizeBytes}", result.isSmaller)
        assertTrue("Expected originalTempPath for Before/After preview", !result.originalTempPath.isNullOrBlank())

        val outputFile = File(result.tempFilePath)
        assertTrue(outputFile.exists())
        PDDocument.load(outputFile).use { outDoc ->
            assertEquals(2, outDoc.numberOfPages)
            val text = PDFTextStripper().getText(outDoc)
            assertTrue("Expected searchable text preserved, got: $text", text.contains("Invoice #2026"))
        }

        outputFile.delete()
        result.originalTempPath?.let { File(it).delete() }
        sampleFile.delete()
    }

    @Test
    fun `merge split and images to pdf engines produce valid PDFs`() = runTest {
        val pdfA = File(context.cacheDir, "merge_a.pdf")
        val pdfB = File(context.cacheDir, "merge_b.pdf")
        createMixedSamplePdf(pdfA, pageCount = 1)
        createMixedSamplePdf(pdfB, pageCount = 2)

        val infoA = (inspector.inspect(Uri.fromFile(pdfA)) as InspectionOutcome.Success).info
        val infoB = (inspector.inspect(Uri.fromFile(pdfB)) as InspectionOutcome.Success).info

        val mergedRes = toolkitEngine.mergePdfs(listOf(infoA, infoB)) {}
        assertTrue(mergedRes.isSuccess)
        val merged = mergedRes.getOrThrow()
        assertEquals(3, merged.pageCount)

        val mergedInfo = (inspector.inspect(Uri.fromFile(File(merged.tempFilePath))) as InspectionOutcome.Success).info
        val splitRes = toolkitEngine.extractPages(mergedInfo, "1, 3") {}
        assertTrue(splitRes.isSuccess)
        val extracted = splitRes.getOrThrow()
        assertEquals(2, extracted.pageCount)

        // Page range parser check
        assertEquals(listOf(1, 2, 3, 5), PdfToolkitEngine.parsePageRanges("1-3, 5", 6))
        assertNull(PdfToolkitEngine.parsePageRanges("1-9", 6))

        // Images to PDF
        val imgFile = File(context.cacheDir, "sample_img.png")
        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        FileOutputStream(imgFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
        bmp.recycle()

        val imgPdfRes = toolkitEngine.imagesToPdf(
            imageUris = listOf(Uri.fromFile(imgFile)),
            pageSize = ImagePdfPageSize.A4,
            quality = ImagePdfQuality.BALANCED,
            outputFileName = "test_img.pdf",
            onProgress = { _, _ -> }
        )
        assertTrue(imgPdfRes.isSuccess)
        assertEquals(1, imgPdfRes.getOrThrow().pageCount)

        File(imgPdfRes.getOrThrow().tempFilePath).delete()
        File(extracted.tempFilePath).delete()
        File(merged.tempFilePath).delete()
        imgFile.delete()
        pdfA.delete()
        pdfB.delete()
    }

    @Test
    fun `rejects password-protected PDF with clear error`() = runTest {
        val protectedFile = File(context.cacheDir, "test_protected.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            val policy = StandardProtectionPolicy("owner", "user", AccessPermission())
            policy.encryptionKeyLength = 128
            doc.protect(policy)
            doc.save(protectedFile)
        }

        val outcome = inspector.inspect(Uri.fromFile(protectedFile))
        assertTrue(outcome is InspectionOutcome.Error)
        assertEquals(PdfError.PasswordProtected, (outcome as InspectionOutcome.Error).error)
        protectedFile.delete()
    }

    @Test
    fun `rejects corrupted or non-PDF file cleanly`() = runTest {
        val fakePdf = File(context.cacheDir, "corrupted.pdf")
        fakePdf.writeText("Not actually a PDF header or structure")

        val outcome = inspector.inspect(Uri.fromFile(fakePdf))
        assertTrue(outcome is InspectionOutcome.Error)
        assertEquals(PdfError.UnsupportedFormat, (outcome as InspectionOutcome.Error).error)
        fakePdf.delete()
    }

    @Test
    fun `room compression history dao inserts queries and deletes records`() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.compressionHistoryDao()

        val id = dao.insert(
            CompressionHistory(
                filename = "report_compressed.pdf",
                originalFileName = "report.pdf",
                fileSize = 600_000L,
                originalSizeBytes = 2_000_000L,
                spaceSavedBytes = 1_400_000L,
                compressionPercentage = 70.0,
                compressionMode = "Recommended Compression",
                pageCount = 5,
                timestamp = 123456789L,
                managedFilePath = null,
                exportedUriString = null
            )
        )
        val loaded = dao.getById(id)
        assertEquals("report_compressed.pdf", loaded?.filename)
        assertEquals(600_000L, loaded?.fileSize)
        assertEquals(123456789L, loaded?.timestamp)
        assertEquals("Recommended Compression", loaded?.compressionMode)

        val records = dao.observeAll().first()
        assertEquals(1, records.size)
        assertEquals("report_compressed.pdf", records.first().filename)

        dao.deleteById(id)
        assertTrue(dao.observeAll().first().isEmpty())
        db.close()
    }

    @Test
    fun `tiny text-only PDF reports LARGER_THAN_ORIGINAL rather than fake savings`() = runTest {
        val textFile = File(context.cacheDir, "test_tiny_text.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(50f, 700f)
                cs.showText("Hello World")
                cs.endText()
            }
            doc.save(textFile)
        }

        val info = (inspector.inspect(Uri.fromFile(textFile)) as InspectionOutcome.Success).info
        val outcome = engine.compress(
            documentInfo = info,
            config = CompressionConfig.forPreset(CompressionPreset.RECOMMENDED),
            onProgress = {}
        )
        assertTrue(outcome is CompressionOutcome.Success)
        val result = (outcome as CompressionOutcome.Success).result
        if (!result.isSmaller) {
            assertEquals(CompressionStatus.LARGER_THAN_ORIGINAL, result.status)
            assertTrue(result.spaceSavedBytes <= 0L)
        }
        File(result.tempFilePath).delete()
        result.originalTempPath?.let { File(it).delete() }
        textFile.delete()
    }

    private fun createMixedSamplePdf(file: File, pageCount: Int) {
        val width = 1200
        val height = 1200
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        var seed = 1337
        for (y in 0 until height) {
            for (x in 0 until width) {
                seed = seed * 1664525 + 1013904223
                val noise = (seed ushr 24) and 0x3F
                val r = ((x * 255) / width + noise).coerceIn(0, 255)
                val g = ((y * 255) / height + (noise / 2)).coerceIn(0, 255)
                val b = (((x xor y) and 0xFF) + noise).coerceIn(0, 255)
                pixels[y * width + x] = Color.rgb(r, g, b)
            }
        }
        bmp.setPixels(pixels, 0, width, 0, 0, width, height)

        PDDocument().use { doc ->
            val xImage = LosslessFactory.createFromImage(doc, bmp)
            repeat(pageCount) { idx ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(xImage, 60f, 360f, 460f, 400f)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                    cs.newLineAtOffset(60f, 300f)
                    cs.showText("Invoice #2026 Page ${idx + 1}")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        bmp.recycle()
    }
}
