package com.example.manager

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import com.example.data.db.LocalModelDao
import com.example.data.db.LocalModelEntity
import com.example.data.db.ModelStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

/**
 * Manages the local storage lifecycle of AI models.
 * Responsible for moving downloaded models from public storage to app-private storage,
 * and checking system constraints like RAM and storage space.
 */
class ModelManager(
    private val context: Context,
    private val modelDao: LocalModelDao
) {
    private val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    // App-private directory for storing GGUF files: /data/user/0/com.example/files/models
    private val modelsDir = File(context.filesDir, "models").apply {
        if (!exists()) mkdirs()
    }

    /**
     * Handles DownloadManager completion event.
     * Flow: DOWNLOADING -> IMPORTING -> VALIDATING -> READY (or ERROR on failure).
     */
    suspend fun handleDownloadCompleted(downloadId: Long): Boolean = withContext(Dispatchers.IO) {
        val entity = modelDao.getModelByDownloadId(downloadId) ?: return@withContext false

        val query = DownloadManager.Query().setFilterById(downloadId)
        val cursor = downloadManager.query(query)
        if (cursor == null || !cursor.moveToFirst()) {
            cursor?.close()
            modelDao.updateModelStatus(entity.id, ModelStatus.ERROR.name)
            return@withContext false
        }

        val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
        val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else -1

        if (status != DownloadManager.STATUS_SUCCESSFUL) {
            cursor.close()
            modelDao.updateModelStatus(entity.id, ModelStatus.ERROR.name)
            return@withContext false
        }

        val uriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
        val localUriStr = if (uriIdx >= 0) cursor.getString(uriIdx) else null
        val bytesTotalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
        val totalBytes = if (bytesTotalIdx >= 0) cursor.getLong(bytesTotalIdx) else 0L
        cursor.close()

        val sourceUri: Uri? = localUriStr?.let { Uri.parse(it) } ?: downloadManager.getUriForDownloadedFile(downloadId)
        if (sourceUri == null) {
            modelDao.updateModelStatus(entity.id, ModelStatus.ERROR.name)
            return@withContext false
        }

        // 1. Verify extension
        if (!entity.filename.endsWith(".gguf", ignoreCase = true)) {
            modelDao.updateModelStatus(entity.id, ModelStatus.ERROR.name)
            return@withContext false
        }

        // 2. Validate GGUF magic bytes from source
        if (!validateGgufMagic(sourceUri)) {
            modelDao.updateModelStatus(entity.id, ModelStatus.ERROR.name)
            return@withContext false
        }

        // 3. Check available storage
        val requiredBytes = if (totalBytes > 0) totalBytes else 1024L * 1024L
        if (!checkAvailableStorage(requiredBytes)) {
            modelDao.updateModelStatus(entity.id, ModelStatus.ERROR.name)
            return@withContext false
        }

        // 4. Set status = IMPORTING
        modelDao.updateModelStatus(entity.id, ModelStatus.IMPORTING.name)

        // 5. Copy to private storage
        val destinationFile = File(modelsDir, entity.filename)
        try {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(destinationFile).use { output ->
                    input.copyTo(output)
                }
            } ?: run {
                modelDao.updateModelStatus(entity.id, ModelStatus.ERROR.name)
                return@withContext false
            }
        } catch (e: Exception) {
            if (destinationFile.exists()) destinationFile.delete()
            modelDao.updateModelStatus(entity.id, ModelStatus.ERROR.name)
            return@withContext false
        }

        // 6. Set status = VALIDATING
        modelDao.updateModelStatus(entity.id, ModelStatus.VALIDATING.name)

        // 7. Validate copied file
        val isValidCopied = destinationFile.exists() &&
                destinationFile.isFile &&
                destinationFile.length() > 0 &&
                validateGgufMagic(destinationFile)

        if (!isValidCopied) {
            if (destinationFile.exists()) destinationFile.delete()
            modelDao.updateModelStatus(entity.id, ModelStatus.ERROR.name)
            return@withContext false
        }

        // 8. Update entity to READY
        val finalSize = destinationFile.length()
        val quant = extractQuantization(entity.filename)
        val updatedEntity = entity.copy(
            localPath = destinationFile.absolutePath,
            fileSize = finalSize,
            quantization = quant,
            status = ModelStatus.READY.name
        )
        modelDao.updateModel(updatedEntity)

        // 9. Remove temporary public Downloads copy if safe
        try {
            downloadManager.remove(downloadId)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return@withContext true
    }

    /**
     * Imports a downloaded file from a local Uri to private app storage.
     */
    suspend fun importModelToPrivateStorage(
        sourceUri: Uri,
        modelId: String,
        filename: String,
        repoName: String,
        fileSize: Long
    ): Boolean = withContext(Dispatchers.IO) {
        val entity = LocalModelEntity(
            id = modelId,
            name = filename.substringBeforeLast("."),
            repository = repoName,
            filename = filename,
            localPath = "",
            fileSize = fileSize,
            format = "GGUF",
            quantization = extractQuantization(filename),
            status = ModelStatus.IMPORTING.name,
            downloadDate = System.currentTimeMillis(),
            lastUsed = 0L,
            downloadId = -1L
        )
        modelDao.insertModel(entity)

        if (!checkAvailableStorage(fileSize)) {
            modelDao.updateModelStatus(modelId, ModelStatus.ERROR.name)
            return@withContext false
        }

        val destinationFile = File(modelsDir, filename)
        try {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(destinationFile).use { output ->
                    input.copyTo(output)
                }
            } ?: run {
                modelDao.updateModelStatus(modelId, ModelStatus.ERROR.name)
                return@withContext false
            }

            modelDao.updateModelStatus(modelId, ModelStatus.VALIDATING.name)

            if (destinationFile.exists() && destinationFile.length() > 0 && validateGgufMagic(destinationFile)) {
                modelDao.updateModel(
                    entity.copy(
                        localPath = destinationFile.absolutePath,
                        fileSize = destinationFile.length(),
                        status = ModelStatus.READY.name
                    )
                )
                return@withContext true
            } else {
                if (destinationFile.exists()) destinationFile.delete()
                modelDao.updateModelStatus(modelId, ModelStatus.ERROR.name)
                return@withContext false
            }
        } catch (e: Exception) {
            if (destinationFile.exists()) destinationFile.delete()
            modelDao.updateModelStatus(modelId, ModelStatus.ERROR.name)
            return@withContext false
        }
    }

    fun getModelsDirectory(): File = modelsDir

    fun checkAvailableStorage(requiredBytes: Long): Boolean {
        val availableBytes = modelsDir.usableSpace
        return availableBytes > requiredBytes
    }

    fun validateGgufMagic(file: File): Boolean {
        if (!file.exists() || !file.canRead() || file.length() < 4) return false
        return try {
            FileInputStream(file).use { input ->
                validateGgufStream(input)
            }
        } catch (e: Exception) {
            false
        }
    }

    fun validateGgufMagic(uri: Uri): Boolean {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                validateGgufStream(input)
            } ?: false
        } catch (e: Exception) {
            false
        }
    }

    private fun validateGgufStream(input: InputStream): Boolean {
        val header = ByteArray(4)
        return if (input.read(header, 0, 4) == 4) {
            header[0] == 'G'.code.toByte() &&
            header[1] == 'G'.code.toByte() &&
            header[2] == 'U'.code.toByte() &&
            header[3] == 'F'.code.toByte()
        } else false
    }

    fun extractQuantization(filename: String): String {
        val regex = Regex("([Qq][0-9]_[Kk_0-9A-Za-z]+|[Ii][Qq][0-9]_[A-Za-z0-9_]+|[Bb]?[Ff]16|[Ff]32)")
        val match = regex.find(filename)
        return match?.value?.uppercase() ?: "Unknown"
    }

    fun getSelectedModelId(): String? {
        val prefs = context.getSharedPreferences("localmind_prefs", Context.MODE_PRIVATE)
        return prefs.getString("selected_model_id", null)
    }

    fun setSelectedModelId(modelId: String?) {
        val prefs = context.getSharedPreferences("localmind_prefs", Context.MODE_PRIVATE)
        if (modelId == null) {
            prefs.edit().remove("selected_model_id").apply()
        } else {
            prefs.edit().putString("selected_model_id", modelId).apply()
        }
    }

    suspend fun getSelectedModel(): LocalModelEntity? = withContext(Dispatchers.IO) {
        val selectedId = getSelectedModelId() ?: return@withContext null
        modelDao.getModelById(selectedId)
    }
}
