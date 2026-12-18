package com.example.utils

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object ShareAndOpenHelper {

    fun resolveAccessibleUri(
        context: Context,
        exportedUriString: String?,
        managedFilePath: String?
    ): Uri? {
        if (!managedFilePath.isNullOrBlank()) {
            val file = File(managedFilePath)
            if (file.exists() && file.length() > 0L) {
                return FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
            }
        }
        if (!exportedUriString.isNullOrBlank()) {
            return runCatching { Uri.parse(exportedUriString) }.getOrNull()
        }
        return null
    }

    /**
     * Resolves a shareable content URI with a clean PDF filename so apps like WhatsApp
     * display the real document name instead of an internal UUID temp name.
     */
    fun prepareShareUri(
        context: Context,
        savedUriString: String? = null,
        managedCopyPath: String? = null,
        tempFilePath: String? = null,
        desiredDisplayName: String
    ): Uri? {
        val cleanName = sanitizePdfName(desiredDisplayName)

        // Prefer staging a local file with the exact clean display name
        val localSource = listOfNotNull(managedCopyPath, tempFilePath)
            .map { File(it) }
            .firstOrNull { it.exists() && it.length() > 0L }

        if (localSource != null) {
            val stagedFile = stageFileWithCleanName(context, localSource, cleanName)
            val fileToShare = stagedFile ?: localSource
            return runCatching {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    fileToShare
                )
            }.getOrNull()
        }

        if (!savedUriString.isNullOrBlank()) {
            return runCatching { Uri.parse(savedUriString) }.getOrNull()
        }
        return null
    }

    private fun stageFileWithCleanName(
        context: Context,
        source: File,
        cleanName: String
    ): File? {
        return runCatching {
            val shareDir = File(context.cacheDir, "pdf_share").apply { mkdirs() }
            // Keep cache tidy by removing older staged copies (> 1 hour)
            val cutoff = System.currentTimeMillis() - 3_600_000L
            shareDir.listFiles()?.forEach { old ->
                if (old.lastModified() < cutoff) {
                    old.delete()
                }
            }
            val target = File(shareDir, cleanName)
            if (target.exists() && target.length() == source.length()) {
                return@runCatching target
            }
            source.copyTo(target, overwrite = true)
            target
        }.getOrNull()
    }

    private fun sanitizePdfName(raw: String): String {
        val trimmed = raw.trim().ifBlank { "document.pdf" }
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return if (trimmed.lowercase().endsWith(".pdf")) trimmed else "$trimmed.pdf"
    }

    fun openPdf(
        context: Context,
        uri: Uri
    ): Result<Unit> {
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open PDF with"))
            Result.success(Unit)
        } catch (e: ActivityNotFoundException) {
            Result.failure(IllegalStateException("No PDF viewer app is installed on this device.", e))
        } catch (e: SecurityException) {
            Result.failure(IllegalStateException("Permission to access this external PDF expired. Open the saved copy from your file manager.", e))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Unable to open PDF: ${e.message}", e))
        }
    }

    fun sharePdf(
        context: Context,
        uri: Uri,
        displayName: String
    ): Result<Unit> {
        return try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, displayName)
                putExtra(Intent.EXTRA_TITLE, displayName)
                clipData = ClipData.newRawUri(displayName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share PDF via").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: SecurityException) {
            Result.failure(IllegalStateException("Permission to access this external PDF expired.", e))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Unable to share PDF: ${e.message}", e))
        }
    }

    fun shareMultiplePdfs(
        context: Context,
        uris: List<Uri>,
        subject: String = "Compressed PDFs"
    ): Result<Unit> {
        if (uris.isEmpty()) {
            return Result.failure(IllegalStateException("No PDF files available to share."))
        }
        if (uris.size == 1) {
            return sharePdf(context, uris.first(), subject)
        }
        return try {
            val clip = ClipData.newRawUri(subject, uris.first()).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "application/pdf"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share ${uris.size} PDFs via").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: SecurityException) {
            Result.failure(IllegalStateException("Permission to access one or more PDFs expired.", e))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Unable to share PDFs: ${e.message}", e))
        }
    }
}
