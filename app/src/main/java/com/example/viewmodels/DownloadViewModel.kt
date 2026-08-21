package com.example.viewmodels

import android.annotation.SuppressLint
import android.app.Application
import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.HFModel
import com.example.data.db.AppDatabase
import com.example.data.db.LocalModelEntity
import com.example.data.db.ModelStatus
import com.example.manager.ModelManager
import com.example.repository.HuggingFaceRepository
import com.example.utils.SystemInfoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

data class DownloadProgress(val downloadedBytes: Long, val totalBytes: Long, val statusStr: String)

sealed class ImportState {
    object Idle : ImportState()
    object Validating : ImportState()
    data class Confirmation(val uri: Uri, val name: String, val size: Long, val isGguf: Boolean, val storageOk: Boolean) : ImportState()
    data class Importing(val copiedBytes: Long, val totalBytes: Long) : ImportState()
    data class Error(val message: String) : ImportState()
    object Success : ImportState()
}

class DownloadViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = HuggingFaceRepository()
    private val downloadManager = application.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    
    private val db = AppDatabase.getDatabase(application)
    private val modelDao = db.localModelDao()
    private val modelManager = ModelManager(application, modelDao)

    private val _searchResults = MutableStateFlow<List<HFModel>>(emptyList())
    val searchResults: StateFlow<List<HFModel>> = _searchResults

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading
    
    private val _selectedModelFiles = MutableStateFlow<List<String>>(emptyList())
    val selectedModelFiles: StateFlow<List<String>> = _selectedModelFiles
    
    private val _isLoadingFiles = MutableStateFlow(false)
    val isLoadingFiles: StateFlow<Boolean> = _isLoadingFiles
    
    private val _selectedModelName = MutableStateFlow<String?>(null)
    val selectedModelName: StateFlow<String?> = _selectedModelName

    val localModels = modelDao.getAllModels()
    
    // Maps downloadId to live progress
    private val _downloadProgresses = MutableStateFlow<Map<Long, DownloadProgress>>(emptyMap())
    val downloadProgresses: StateFlow<Map<Long, DownloadProgress>> = _downloadProgresses

    private val _importState = MutableStateFlow<ImportState>(ImportState.Idle)
    val importState: StateFlow<ImportState> = _importState

    private val _selectedModelId = MutableStateFlow<String?>(modelManager.getSelectedModelId())
    val selectedModelId: StateFlow<String?> = _selectedModelId

    init {
        searchModels("")
        startProgressTracker()
    }

    
    private fun startProgressTracker() {
        viewModelScope.launch {
            while(true) {
                val query = DownloadManager.Query()
                val cursor = downloadManager.query(query)
                val newProgresses = mutableMapOf<Long, DownloadProgress>()
                
                if (cursor != null && cursor.moveToFirst()) {
                    val idIdx = cursor.getColumnIndex(DownloadManager.COLUMN_ID)
                    val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val bytesDownloadedIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    val bytesTotalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    
                    do {
                        if (idIdx >= 0 && statusIdx >= 0 && bytesDownloadedIdx >= 0 && bytesTotalIdx >= 0) {
                            val id = cursor.getLong(idIdx)
                            val status = cursor.getInt(statusIdx)
                            val bytesDownloaded = cursor.getLong(bytesDownloadedIdx)
                            val bytesTotal = cursor.getLong(bytesTotalIdx)
                            
                            val statusStr = when(status) {
                                DownloadManager.STATUS_RUNNING -> "Downloading..."
                                DownloadManager.STATUS_SUCCESSFUL -> "Complete"
                                DownloadManager.STATUS_FAILED -> "Failed"
                                DownloadManager.STATUS_PENDING -> "Pending..."
                                else -> "Paused"
                            }
                            
                            if (status == DownloadManager.STATUS_FAILED) {
                                viewModelScope.launch {
                                    modelDao.updateStatusByDownloadId(id, ModelStatus.ERROR.name)
                                }
                            }
                            
                            newProgresses[id] = DownloadProgress(bytesDownloaded, bytesTotal, statusStr)
                        }
                    } while (cursor.moveToNext())
                    cursor.close()
                }
                _downloadProgresses.value = newProgresses
                delay(1000) // Poll every second
            }
        }
    }

    fun searchModels(query: String) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                _searchResults.value = repository.searchGgufModels(query)
            } catch (e: Exception) {
                e.printStackTrace()
                _searchResults.value = emptyList() // clear on error
            } finally {
                _isLoading.value = false
            }
        }
    }
    
    fun loadModelFiles(modelId: String) {
        viewModelScope.launch {
            _isLoadingFiles.value = true
            _selectedModelName.value = modelId
            _selectedModelFiles.value = emptyList()
            try {
                _selectedModelFiles.value = repository.getGgufFilesForModel(modelId)
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                _isLoadingFiles.value = false
            }
        }
    }
    
    fun clearSelectedModel() {
        _selectedModelName.value = null
        _selectedModelFiles.value = emptyList()
    }

    @SuppressLint("Range")
    fun downloadModelFile(modelId: String, filename: String) {
        val url = "https://huggingface.co/$modelId/resolve/main/$filename?download=true"
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(filename)
            .setDescription("Downloading AI Model from Hugging Face")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(getApplication(), Environment.DIRECTORY_DOWNLOADS, filename)

        val downloadId = downloadManager.enqueue(request)
        val quantization = modelManager.extractQuantization(filename)
        
        // Save to Room DB
        viewModelScope.launch {
            val entity = LocalModelEntity(
                id = "$modelId/$filename",
                name = filename.substringBeforeLast("."),
                repository = modelId,
                filename = filename,
                localPath = "",
                fileSize = 0L,
                format = "GGUF",
                quantization = quantization,
                status = ModelStatus.DOWNLOADING.name,
                downloadDate = System.currentTimeMillis(),
                lastUsed = 0L,
                downloadId = downloadId
            )
            modelDao.insertModel(entity)
        }
    }
    
    fun selectModel(modelId: String) {
        viewModelScope.launch {
            val model = modelDao.getModelById(modelId) ?: return@launch
            if (model.status != ModelStatus.READY.name) return@launch
            if (model.localPath.isEmpty()) return@launch
            
            val file = File(model.localPath)
            if (!file.exists() || !file.canRead() || file.length() == 0L) return@launch
            
            modelManager.setSelectedModelId(modelId)
            _selectedModelId.value = modelId
            
            // Update lastUsed in Room
            modelDao.updateModel(model.copy(lastUsed = System.currentTimeMillis()))
        }
    }

    fun deleteModel(modelId: String, downloadId: Long) {
        viewModelScope.launch {
            if (downloadId != -1L) {
                downloadManager.remove(downloadId)
            }
            if (modelManager.getSelectedModelId() == modelId) {
                modelManager.setSelectedModelId(null)
                _selectedModelId.value = null
            }
            val model = modelDao.getModelById(modelId)
            if (model != null) {
                modelDao.deleteModel(model)
                // Also delete the actual file
                if (model.localPath.isNotEmpty()) {
                    val file = File(model.localPath)
                    if (file.exists()) file.delete()
                }
            }
        }
    }

    // --- LOCAL GGUF IMPORT LOGIC ---

    fun handleLocalFileSelection(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _importState.value = ImportState.Validating
            val context = getApplication<Application>()
            
            var fileName = "unknown_model.gguf"
            var fileSize = 0L
            
            // 1. Get File Info
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex >= 0) fileName = cursor.getString(nameIndex)
                    if (sizeIndex >= 0) fileSize = cursor.getLong(sizeIndex)
                }
            }

            // 2. Validate GGUF Magic Number (0x46554747 -> 'G' 'G' 'U' 'F')
            var isGguf = false
            try {
                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    val header = ByteArray(4)
                    if (inputStream.read(header, 0, 4) == 4) {
                        isGguf = header[0] == 'G'.code.toByte() &&
                                 header[1] == 'G'.code.toByte() &&
                                 header[2] == 'U'.code.toByte() &&
                                 header[3] == 'F'.code.toByte()
                    }
                }
            } catch (e: Exception) {
                _importState.value = ImportState.Error("Failed to read file: ${e.message}")
                return@launch
            }

            // 3. Storage Check
            val storageInfo = SystemInfoManager.getStorageInfo(context)
            val storageOk = storageInfo.availableSpaceBytes > fileSize

            _importState.value = ImportState.Confirmation(uri, fileName, fileSize, isGguf, storageOk)
        }
    }

    fun confirmImport(uri: Uri, fileName: String, fileSize: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            _importState.value = ImportState.Importing(0L, fileSize)
            val context = getApplication<Application>()
            
            val modelsDir = File(context.filesDir, "models").apply {
                if (!exists()) mkdirs()
            }
            
            val destinationFile = File(modelsDir, fileName)
            
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destinationFile).use { output ->
                        val buffer = ByteArray(8192)
                        var copied = 0L
                        var read: Int
                        
                        while (input.read(buffer).also { read = it } >= 0) {
                            output.write(buffer, 0, read)
                            copied += read
                            
                            // Throttle UI updates to avoid overwhelming Compose
                            if (copied % (1024 * 1024 * 5) < 8192) { // Update roughly every 5MB
                                _importState.value = ImportState.Importing(copied, fileSize)
                            }
                        }
                    }
                }
                
                // Save to Room DB
                val quant = modelManager.extractQuantization(fileName)
                val entity = LocalModelEntity(
                    id = "local/${System.currentTimeMillis()}/$fileName",
                    name = fileName.substringBeforeLast("."),
                    repository = "Local Import",
                    filename = fileName,
                    localPath = destinationFile.absolutePath,
                    fileSize = fileSize,
                    format = "GGUF",
                    quantization = quant,
                    status = ModelStatus.READY.name,
                    downloadDate = System.currentTimeMillis(),
                    lastUsed = 0L,
                    downloadId = -1L
                )
                modelDao.insertModel(entity)
                
                _importState.value = ImportState.Success
            } catch (e: Exception) {
                destinationFile.delete()
                _importState.value = ImportState.Error("Import failed: ${e.message}")
            }
        }
    }

    fun cancelImport() {
        _importState.value = ImportState.Idle
    }
}
