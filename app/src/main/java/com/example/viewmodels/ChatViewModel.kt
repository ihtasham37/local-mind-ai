package com.example.viewmodels

import android.app.Application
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
import com.example.utils.StorageInfo
import com.example.utils.SystemInfoManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File

data class ChatMessage(val isUser: Boolean, val text: String, val isGenerating: Boolean = false)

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
    
    private val _storageInfo = MutableStateFlow<StorageInfo?>(null)
    val storageInfo: StateFlow<StorageInfo?> = _storageInfo
    
    init {
        updateStorageInfo()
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

    fun updateStorageInfo() {
        _storageInfo.value = SystemInfoManager.getStorageInfo(getApplication())
    }
    
    fun startNewChat() {
        currentConversationId = null
        _messages.value = emptyList()
    }
    
    fun loadConversation(id: Long) {
        currentConversationId = id
        viewModelScope.launch {
            chatDao.getMessagesForConversation(id).collectLatest { dbMessages ->
                _messages.value = dbMessages.map { ChatMessage(it.isUser, it.text, false) }
            }
        }
    }
    
    fun sendMessage(text: String) {
        if (text.isBlank()) return
        
        viewModelScope.launch {
            if (currentConversationId == null) {
                val title = if (text.length > 20) text.take(20) + "..." else text
                currentConversationId = chatDao.insertConversation(ConversationEntity(title = title, timestamp = System.currentTimeMillis()))
            }
            
            val convId = currentConversationId!!
            
            // Add user message to DB and state
            chatDao.insertMessage(MessageEntity(conversationId = convId, isUser = true, text = text, timestamp = System.currentTimeMillis()))
            
            val currentList = _messages.value.toMutableList()
            currentList.add(ChatMessage(isUser = true, text = text))
            
            // Add empty AI message placeholder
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

                val responseFlow = engine.generateResponse(
                    messages = _messages.value.filter { !it.isGenerating }.map { ChatMessageData(it.isUser, it.text) },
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
}
