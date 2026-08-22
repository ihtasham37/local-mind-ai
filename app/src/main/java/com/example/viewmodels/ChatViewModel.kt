package com.example.viewmodels

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.AppDatabase
import com.example.data.db.ConversationEntity
import com.example.data.db.MessageEntity
import com.example.data.db.ModelStatus
import com.example.inference.ChatMessageData
import com.example.inference.InferenceError
import com.example.inference.InferenceSettings
import com.example.inference.LocalInferenceEngine
import com.example.inference.NativeInferenceEngine
import com.example.manager.ModelManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

enum class AttachmentType {
    FILE,
    PHOTO
}

data class AttachmentDraft(
    val uri: Uri,
    val name: String,
    val type: AttachmentType,
    val mimeType: String?,
    val size: Long,
    val extractedText: String? = null,
    val isUnsupported: Boolean = false,
    val errorMessage: String? = null
)

data class ChatMessage(
    val isUser: Boolean,
    val text: String,
    val isGenerating: Boolean = false,
    val attachmentName: String? = null,
    val attachmentType: String? = null,
    val attachmentUri: String? = null
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    
    private val db = AppDatabase.getDatabase(application)
    private val chatDao = db.chatDao()
    private val modelDao = db.localModelDao()
    private val modelManager = ModelManager(application, modelDao)

    private val engine: LocalInferenceEngine = NativeInferenceEngine()
    private var loadedModelPath: String? = null
    
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages
    
    val conversations = chatDao.getAllConversations()
    
    private var currentConversationId: Long? = null
    
    private val _currentModel = MutableStateFlow<String?>("No Model Selected")
    val currentModel: StateFlow<String?> = _currentModel
    
    private val _attachmentDraft = MutableStateFlow<AttachmentDraft?>(null)
    val attachmentDraft: StateFlow<AttachmentDraft?> = _attachmentDraft

    init {
        refreshSelectedModel()
    }

    fun refreshSelectedModel() {
        viewModelScope.launch {
            val model = modelManager.getSelectedModel()
            if (model != null && model.status == ModelStatus.READY.name) {
                _currentModel.value = model.name
            } else {
                _currentModel.value = "No Model Selected"
            }
        }
    }
    
    fun startNewChat() {
        currentConversationId = null
        _messages.value = emptyList()
        _attachmentDraft.value = null
    }
    
    fun loadConversation(id: Long) {
        currentConversationId = id
        _attachmentDraft.value = null
        viewModelScope.launch {
            chatDao.getMessagesForConversation(id).collectLatest { dbMessages ->
                _messages.value = dbMessages.map { 
                    ChatMessage(
                        isUser = it.isUser, 
                        text = it.text, 
                        isGenerating = false,
                        attachmentName = it.attachmentName,
                        attachmentType = it.attachmentType,
                        attachmentUri = it.attachmentUri
                    ) 
                }
            }
        }
    }

    fun clearAttachment() {
        _attachmentDraft.value = null
    }

    fun handlePhotoSelected(uri: Uri) {
        val context = getApplication<Application>()
        var fileName = "image.jpg"
        var fileSize = 0L
        
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex != -1) fileName = cursor.getString(nameIndex) ?: fileName
                    if (sizeIndex != -1) fileSize = cursor.getLong(sizeIndex)
                }
            }
        } catch (_: Exception) {}

        val mimeType = context.contentResolver.getType(uri) ?: "image/*"

        _attachmentDraft.value = AttachmentDraft(
            uri = uri,
            name = fileName,
            type = AttachmentType.PHOTO,
            mimeType = mimeType,
            size = fileSize,
            extractedText = null,
            isUnsupported = true,
            errorMessage = "The currently selected local model does not support image input."
        )
    }

    fun handleFileSelected(uri: Uri) {
        val context = getApplication<Application>()
        var fileName = "document.txt"
        var fileSize = 0L

        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex != -1) fileName = cursor.getString(nameIndex) ?: fileName
                    if (sizeIndex != -1) fileSize = cursor.getLong(sizeIndex)
                }
            }
        } catch (_: Exception) {}

        val mimeType = context.contentResolver.getType(uri)
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        
        val supportedExtensions = setOf(
            "txt", "md", "markdown", "json", "csv", "xml", "log", "kt", "java", 
            "py", "c", "cpp", "h", "hpp", "html", "htm", "css", "js", "ts", 
            "yaml", "yml", "sh", "sql", "gradle", "properties", "env", "rst"
        )

        val isTextMime = mimeType?.startsWith("text/") == true || 
                         mimeType == "application/json" || 
                         mimeType == "application/xml" ||
                         mimeType == "application/javascript"

        if (supportedExtensions.contains(ext) || isTextMime) {
            try {
                val rawText = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (rawText != null) {
                    val maxChars = 40000
                    val trimmed = if (rawText.length > maxChars) {
                        rawText.take(maxChars) + "\n\n[...Content truncated for model context window...]"
                    } else {
                        rawText
                    }

                    _attachmentDraft.value = AttachmentDraft(
                        uri = uri,
                        name = fileName,
                        type = AttachmentType.FILE,
                        mimeType = mimeType,
                        size = fileSize,
                        extractedText = trimmed,
                        isUnsupported = false
                    )
                    return
                }
            } catch (_: Exception) {}
        }

        _attachmentDraft.value = AttachmentDraft(
            uri = uri,
            name = fileName,
            type = AttachmentType.FILE,
            mimeType = mimeType,
            size = fileSize,
            extractedText = null,
            isUnsupported = true,
            errorMessage = "Unsupported file format. Please attach plain text or code documents (.txt, .md, .csv, .json, .py, etc.)."
        )
    }
    
    fun sendMessage(inputText: String) {
        val draft = _attachmentDraft.value
        val userPrompt = inputText.trim()
        
        if (userPrompt.isBlank() && draft == null) return

        viewModelScope.launch {
            if (currentConversationId == null) {
                val title = when {
                    userPrompt.isNotBlank() -> if (userPrompt.length > 20) userPrompt.take(20) + "..." else userPrompt
                    draft != null -> "Attach: " + draft.name
                    else -> "New Chat"
                }
                currentConversationId = chatDao.insertConversation(ConversationEntity(title = title, timestamp = System.currentTimeMillis()))
            }
            
            val convId = currentConversationId!!
            
            val displayText = when {
                userPrompt.isNotBlank() -> userPrompt
                draft != null -> "[Attached: ${draft.name}]"
                else -> ""
            }

            // Save user message in DB
            chatDao.insertMessage(
                MessageEntity(
                    conversationId = convId,
                    isUser = true,
                    text = displayText,
                    timestamp = System.currentTimeMillis(),
                    attachmentName = draft?.name,
                    attachmentType = draft?.type?.name,
                    attachmentUri = draft?.uri?.toString()
                )
            )
            
            val currentList = _messages.value.toMutableList()
            currentList.add(
                ChatMessage(
                    isUser = true, 
                    text = displayText,
                    attachmentName = draft?.name,
                    attachmentType = draft?.type?.name,
                    attachmentUri = draft?.uri?.toString()
                )
            )
            
            // Clear attachment draft once ingested
            _attachmentDraft.value = null

            // Handle Photo upload - Selected GGUF model is text-only
            if (draft != null && draft.type == AttachmentType.PHOTO) {
                val errorMsg = "The currently selected local model does not support image input."
                chatDao.insertMessage(MessageEntity(conversationId = convId, isUser = false, text = errorMsg, timestamp = System.currentTimeMillis()))
                currentList.add(ChatMessage(isUser = false, text = errorMsg, isGenerating = false))
                _messages.value = currentList
                return@launch
            }

            // Handle unsupported document
            if (draft != null && draft.isUnsupported) {
                val errorMsg = draft.errorMessage ?: "Unsupported file format."
                chatDao.insertMessage(MessageEntity(conversationId = convId, isUser = false, text = errorMsg, timestamp = System.currentTimeMillis()))
                currentList.add(ChatMessage(isUser = false, text = errorMsg, isGenerating = false))
                _messages.value = currentList
                return@launch
            }

            // Construct prompt for native LLM inference
            val inferencePrompt = if (draft != null && draft.extractedText != null) {
                val promptText = if (userPrompt.isNotBlank()) userPrompt else "Please analyze the attached document."
                "[Attached Document: ${draft.name}]\n---\n${draft.extractedText}\n---\n\n$promptText"
            } else {
                userPrompt
            }

            // Add placeholder for AI response
            currentList.add(ChatMessage(isUser = false, text = "", isGenerating = true))
            _messages.value = currentList

            // 1. Verify a model is selected
            val selectedModelId = modelManager.getSelectedModelId()
            if (selectedModelId == null) {
                val errorMsg = "No AI model is selected. Please select a downloaded GGUF model first."
                chatDao.insertMessage(MessageEntity(conversationId = convId, isUser = false, text = errorMsg, timestamp = System.currentTimeMillis()))
                val errorList = _messages.value.toMutableList()
                errorList[errorList.lastIndex] = ChatMessage(isUser = false, text = errorMsg, isGenerating = false)
                _messages.value = errorList
                return@launch
            }

            // 2. Fetch the selected model entity from Room
            val selectedEntity = modelDao.getModelById(selectedModelId)
            if (selectedEntity == null) {
                val errorMsg = "Selected model is no longer available."
                chatDao.insertMessage(MessageEntity(conversationId = convId, isUser = false, text = errorMsg, timestamp = System.currentTimeMillis()))
                val errorList = _messages.value.toMutableList()
                errorList[errorList.lastIndex] = ChatMessage(isUser = false, text = errorMsg, isGenerating = false)
                _messages.value = errorList
                return@launch
            }

            // 3. Verify status == READY
            if (selectedEntity.status != ModelStatus.READY.name) {
                val errorMsg = "Selected model is not ready for inference."
                chatDao.insertMessage(MessageEntity(conversationId = convId, isUser = false, text = errorMsg, timestamp = System.currentTimeMillis()))
                val errorList = _messages.value.toMutableList()
                errorList[errorList.lastIndex] = ChatMessage(isUser = false, text = errorMsg, isGenerating = false)
                _messages.value = errorList
                return@launch
            }

            // 4. Verify localPath exists and is readable
            val localPath = selectedEntity.localPath
            if (localPath.isBlank()) {
                val errorMsg = "Selected model is no longer available."
                chatDao.insertMessage(MessageEntity(conversationId = convId, isUser = false, text = errorMsg, timestamp = System.currentTimeMillis()))
                val errorList = _messages.value.toMutableList()
                errorList[errorList.lastIndex] = ChatMessage(isUser = false, text = errorMsg, isGenerating = false)
                _messages.value = errorList
                return@launch
            }

            val modelFile = File(localPath)
            if (!modelFile.exists() || !modelFile.canRead() || modelFile.length() == 0L) {
                val errorMsg = "Selected model is no longer available."
                chatDao.insertMessage(MessageEntity(conversationId = convId, isUser = false, text = errorMsg, timestamp = System.currentTimeMillis()))
                val errorList = _messages.value.toMutableList()
                errorList[errorList.lastIndex] = ChatMessage(isUser = false, text = errorMsg, isGenerating = false)
                _messages.value = errorList
                return@launch
            }
            
            // 5. Load the actual model and run inference
            try {
                if (!engine.isModelLoaded() || loadedModelPath != localPath) {
                    if (engine.isModelLoaded()) {
                        engine.unloadModel()
                    }
                    engine.initialize()
                    engine.loadModel(localPath)
                    loadedModelPath = localPath
                }

                val history = _messages.value.filter { !it.isGenerating }.map {
                    if (it == _messages.value[_messages.value.lastIndex - 1]) {
                        ChatMessageData(it.isUser, inferencePrompt)
                    } else {
                        ChatMessageData(it.isUser, it.text)
                    }
                }

                val responseFlow = engine.generateResponse(
                    messages = history,
                    settings = InferenceSettings()
                )
                var currentResponse = ""
                
                responseFlow.collect { chunk ->
                    currentResponse += chunk
                    
                    val updatedList = _messages.value.toMutableList()
                    val lastIndex = updatedList.lastIndex
                    updatedList[lastIndex] = ChatMessage(isUser = false, text = currentResponse, isGenerating = true)
                    _messages.value = updatedList
                }
                
                // Save AI response to DB
                chatDao.insertMessage(MessageEntity(conversationId = convId, isUser = false, text = currentResponse, timestamp = System.currentTimeMillis()))
                
                // Mark generation complete
                val finalList = _messages.value.toMutableList()
                val lastIndex = finalList.lastIndex
                finalList[lastIndex] = ChatMessage(isUser = false, text = currentResponse, isGenerating = false)
                _messages.value = finalList
                
            } catch (e: Exception) {
                val errorMsg = if (e is InferenceError.ModelFailedToLoad && e.message?.contains("Native AI engine is not available in this build") == true) {
                    "Native AI engine is not available in this build."
                } else if (e.message?.contains("Native AI engine is not available in this build") == true) {
                    "Native AI engine is not available in this build."
                } else {
                    e.message ?: "An error occurred during inference."
                }
                chatDao.insertMessage(MessageEntity(conversationId = convId, isUser = false, text = errorMsg, timestamp = System.currentTimeMillis()))
                
                val errorList = _messages.value.toMutableList()
                val lastIndex = errorList.lastIndex
                errorList[lastIndex] = ChatMessage(isUser = false, text = errorMsg, isGenerating = false)
                _messages.value = errorList
            }
        }
    }

    fun deleteConversation(id: Long) {
        viewModelScope.launch {
            chatDao.deleteMessagesForConversation(id)
            chatDao.deleteConversation(id)
            if (currentConversationId == id) {
                startNewChat()
            }
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            chatDao.deleteAllMessages()
            chatDao.deleteAllConversations()
            startNewChat()
        }
    }
}
