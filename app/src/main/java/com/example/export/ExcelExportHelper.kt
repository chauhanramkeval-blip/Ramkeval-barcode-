package com.example.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.ScanRecordEntity
import com.example.domain.XlsxWorkbookEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

data class ExportResult(
    val fileName: String,
    val shareUri: Uri,
    val savedLocationLabel: String,
    val totalRowsWritten: Int
)

object ExcelExportHelper {

    const val DEFAULT_FILE_PREFIX = "Ramkeval_chauhan_Data"

    fun buildFileName(prefix: String): String {
        val cleanPrefix = prefix.replace(Regex("[^A-Za-z0-9_\\- ]"), "").trim()
            .ifBlank { DEFAULT_FILE_PREFIX }
        return "$cleanPrefix.xlsx"
    }

    /**
     * Generates a real .xlsx file, saves it to Downloads as `Ramkeval_chauhan_Data.xlsx`
     * (zero permissions on API 29+) or app Documents on older devices, and also caches
     * a FileProvider URI for instant sharing.
     */
    suspend fun exportNewWorkbook(
        context: Context,
        records: List<ScanRecordEntity>,
        filePrefix: String
    ): Result<ExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = buildFileName(filePrefix)
            val bytes = ByteArrayOutputStream().use { out ->
                XlsxWorkbookEngine.writeWorkbook(records, out)
                out.toByteArray()
            }

            // Always write shareable cache copy for reliable FileProvider permissions
            val cacheFile = writeShareCacheFile(context, fileName, bytes)
            val shareUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                cacheFile
            )

            // Save persistent copy to Downloads/PalletLog (API 29+) or app Documents (API 24-28)
            val locationLabel = saveToPublicDownloadsOrDocuments(context, fileName, bytes)

            ExportResult(
                fileName = fileName,
                shareUri = shareUri,
                savedLocationLabel = locationLabel,
                totalRowsWritten = records.size
            )
        }
    }

    /**
     * Reads an existing .xlsx picked via SAF, appends [records], and writes back a freshly styled .xlsx.
     */
    suspend fun appendToExistingWorkbook(
        context: Context,
        targetUri: Uri,
        records: List<ScanRecordEntity>
    ): Result<ExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = queryDisplayName(context, targetUri) ?: "${DEFAULT_FILE_PREFIX}_Appended.xlsx"
            val existingRows = context.contentResolver.openInputStream(targetUri)?.use { input ->
                XlsxWorkbookEngine.readRecords(input)
            } ?: emptyList()

            val combined = existingRows + records
            val bytes = ByteArrayOutputStream().use { out ->
                XlsxWorkbookEngine.writeWorkbook(combined, out)
                out.toByteArray()
            }

            // Overwrite target document via SAF write permission
            val outStream = context.contentResolver.openOutputStream(targetUri, "wt")
                ?: throw IllegalStateException("Cannot write to the selected file.")
            outStream.use { it.write(bytes) }

            val cacheFile = writeShareCacheFile(context, displayName, bytes)
            val shareUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                cacheFile
            )

            ExportResult(
                fileName = displayName,
                shareUri = shareUri,
                savedLocationLabel = displayName,
                totalRowsWritten = combined.size
            )
        }
    }

    suspend fun importRowsFromWorkbook(
        context: Context,
        sourceUri: Uri
    ): Result<Pair<String, List<ScanRecordEntity>>> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = queryDisplayName(context, sourceUri) ?: "Imported.xlsx"
            val rows = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                XlsxWorkbookEngine.readRecords(input)
            } ?: throw IllegalStateException("Could not open selected Excel file.")
            displayName to rows
        }
    }

    fun launchShareSheet(context: Context, uri: Uri, fileName: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = XlsxWorkbookEngine.MIME_TYPE_XLSX
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            putExtra(Intent.EXTRA_TEXT, "Exported scan log: $fileName")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share Excel File").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun writeShareCacheFile(context: Context, fileName: String, bytes: ByteArray): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeBytes(bytes)
        return file
    }

    private fun saveToPublicDownloadsOrDocuments(
        context: Context,
        fileName: String,
        bytes: ByteArray
    ): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            // Replace any previous copy with the exact same name created by this app
            runCatching {
                val projection = arrayOf(MediaStore.Downloads._ID)
                val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.RELATIVE_PATH} = ?"
                val args = arrayOf(fileName, "${Environment.DIRECTORY_DOWNLOADS}/")
                resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection, args, null)
                    ?.use { cursor ->
                        while (cursor.moveToNext()) {
                            val id = cursor.getLong(0)
                            val existingUri = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id.toString())
                            resolver.delete(existingUri, null, null)
                        }
                    }
            }

            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, XlsxWorkbookEngine.MIME_TYPE_XLSX)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Unable to create file in Downloads.")
            resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                ?: throw IllegalStateException("Unable to write Excel file.")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Downloads/$fileName"
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
            dir.mkdirs()
            val file = File(dir, fileName)
            file.writeBytes(bytes)
            "Documents/$fileName"
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }
}
