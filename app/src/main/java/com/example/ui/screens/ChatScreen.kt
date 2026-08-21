package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.db.ConversationEntity
import com.example.ui.components.GlassPanel
import com.example.ui.theme.*
import com.example.utils.StorageInfo
import com.example.viewmodels.ChatMessage
import com.example.viewmodels.ChatViewModel
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreenComposable(
    viewModel: ChatViewModel = viewModel(),
    onNavigateToDownloads: () -> Unit,
    onNavigateToDownloadManager: () -> Unit
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var inputText by remember { mutableStateOf("") }
    
    val messages by viewModel.messages.collectAsState()
    val currentModel by viewModel.currentModel.collectAsState()
    val conversations by viewModel.conversations.collectAsState(initial = emptyList())
    val storageInfo by viewModel.storageInfo.collectAsState()

    // Refresh storage and selected model when entering screen or drawer opens
    LaunchedEffect(Unit) {
        viewModel.refreshSelectedModel()
    }

    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            viewModel.updateStorageInfo()
            viewModel.refreshSelectedModel()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = Transparent,
                modifier = Modifier.width(300.dp)
            ) {
                SidebarContent(
                    conversations = conversations,
                    storageInfo = storageInfo,
                    onNewChat = {
                        viewModel.startNewChat()
                        scope.launch { drawerState.close() }
                    },
                    onLoadChat = { convId ->
                        viewModel.loadConversation(convId)
                        scope.launch { drawerState.close() }
                    },
                    onNavigateToDownloads = onNavigateToDownloads,
                    onNavigateToDownloadManager = onNavigateToDownloadManager,
                    onCloseDrawer = { scope.launch { drawerState.close() } }
                )
            }
        },
        scrimColor = Color.Black.copy(alpha = 0.5f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) {
            // Header
            Header(
                modelName = currentModel ?: "No Model",
                onOpenDrawer = { scope.launch { drawerState.open() } }
            )
            
            // Messages
            if (messages.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No conversations yet.\n\nStart a new conversation to begin.",
                        color = CoolGrey,
                        textAlign = TextAlign.Center,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    reverseLayout = false
                ) {
                    items(messages) { message ->
                        MessageBubble(message)
                    }
                }
            }
            
            // Input Area
            InputArea(
                text = inputText,
                onTextChange = { inputText = it },
                onSend = {
                    if (inputText.isNotBlank()) {
                        viewModel.sendMessage(inputText)
                        inputText = ""
                    }
                }
            )
        }
    }
}

@Composable
fun Header(modelName: String, onOpenDrawer: () -> Unit) {
    GlassPanel(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .height(80.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Default.Menu, contentDescription = "Menu", tint = SoftWhite)
            }
            
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "LocalMind AI",
                    color = SoftWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "$modelName",
                    color = CoolGrey,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
            
            Spacer(modifier = Modifier.width(48.dp)) // Balance the menu icon
        }
    }
}

@Composable
fun MessageBubble(message: ChatMessage) {
    val alignment = if (message.isUser) Alignment.CenterEnd else Alignment.CenterStart
    val bgColor = if (message.isUser) GlassDark else GlassMedium
    val borderColor = if (message.isUser) Transparent else GlassBorder
    
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = alignment
    ) {
        GlassPanel(
            modifier = Modifier.widthIn(max = 300.dp),
            backgroundColor = bgColor,
            borderColor = borderColor,
            shape = RoundedCornerShape(8.dp)
        ) {
            if (message.isGenerating && message.text.isEmpty()) {
                Text(
                    text = "LocalMind is thinking...",
                    color = IcyBlue.copy(alpha = 0.7f),
                    modifier = Modifier.padding(16.dp),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
            } else {
                Text(
                    text = message.text,
                    color = SoftWhite,
                    modifier = Modifier.padding(16.dp),
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InputArea(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit
) {
    GlassPanel(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = text,
                onValueChange = onTextChange,
                modifier = Modifier
                    .weight(1f)
                    .background(Color.Transparent),
                placeholder = { Text("Type a message...", color = CoolGrey) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = SoftWhite,
                    unfocusedTextColor = SoftWhite,
                ),
                maxLines = 4
            )
            
            IconButton(onClick = onSend) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = IcyBlue)
            }
        }
    }
}

@Composable
fun SidebarContent(
    conversations: List<ConversationEntity>,
    storageInfo: StorageInfo?,
    onNewChat: () -> Unit,
    onLoadChat: (Long) -> Unit,
    onNavigateToDownloads: () -> Unit,
    onNavigateToDownloadManager: () -> Unit,
    onCloseDrawer: () -> Unit
) {
    GlassPanel(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp),
        backgroundColor = GlassDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
                .systemBarsPadding()
        ) {
            // New Chat Button
            GlassPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable { onNewChat() },
                backgroundColor = GlassBorderHighlight.copy(alpha = 0.2f),
                borderColor = IcyBlue.copy(alpha = 0.5f)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = IcyBlue)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("New Chat", color = IcyBlue, fontWeight = FontWeight.Medium)
                }
            }
            
            Spacer(modifier = Modifier.height(32.dp))
            
            Text("RECENT CHATS", color = CoolGrey, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(16.dp))
            
            if (conversations.isEmpty()) {
                Text("No recent chats", color = CoolGrey, fontSize = 14.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
            } else {
                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    items(conversations) { conv ->
                        Text(
                            text = conv.title,
                            color = SoftWhite,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onLoadChat(conv.id) }
                                .padding(vertical = 12.dp)
                        )
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(32.dp))
            HorizontalDivider(color = GlassBorder)
            Spacer(modifier = Modifier.height(32.dp))
            
            Text(
                "Search Hugging Face", 
                color = SoftWhite, 
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .clickable { 
                        onCloseDrawer()
                        onNavigateToDownloads() 
                    }
            )
            Text(
                "Downloaded Models", 
                color = SoftWhite, 
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .clickable {
                        onCloseDrawer()
                        onNavigateToDownloadManager()
                    }
            )
            
            Spacer(modifier = Modifier.weight(1f))
            
            // Storage
            Text("Device Storage", color = CoolGrey, fontSize = 12.sp)
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (storageInfo != null) {
                    val usedGB = storageInfo.totalSpaceGB - storageInfo.availableSpaceGB
                    Text(
                        String.format(Locale.US, "%.1f GB / %.1f GB", usedGB, storageInfo.totalSpaceGB), 
                        color = SoftWhite, 
                        fontSize = 12.sp
                    )
                } else {
                    Text("Loading...", color = SoftWhite, fontSize = 12.sp)
                }
            }
            
            if (storageInfo != null) {
                val progress = ((storageInfo.totalSpaceGB - storageInfo.availableSpaceGB) / storageInfo.totalSpaceGB).toFloat()
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = IcyBlue,
                    trackColor = GlassDark
                )
            }
            
            Spacer(modifier = Modifier.height(32.dp))
            
            Text("Settings", color = SoftWhite, modifier = Modifier.padding(vertical = 12.dp))
        }
    }
}
