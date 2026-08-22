package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.data.db.ConversationEntity
import com.example.ui.components.GlassPanel
import com.example.ui.theme.*
import com.example.viewmodels.AttachmentDraft
import com.example.viewmodels.AttachmentType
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
    val attachmentDraft by viewModel.attachmentDraft.collectAsState()

    // Activity Result Launchers for File and Photo attachments
    val photoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.handlePhotoSelected(it) }
    }

    val fileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { viewModel.handleFileSelected(it) }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshSelectedModel()
    }

    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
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
                    onNewChat = {
                        viewModel.startNewChat()
                        scope.launch { drawerState.close() }
                    },
                    onLoadChat = { convId ->
                        viewModel.loadConversation(convId)
                        scope.launch { drawerState.close() }
                    },
                    onDeleteChat = { convId -> viewModel.deleteConversation(convId) },
                    onClearAll = { viewModel.clearAllHistory() },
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
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Header
            Header(
                modelName = currentModel ?: "No Model",
                onOpenDrawer = { scope.launch { drawerState.open() } }
            )
            
            // Messages List
            if (messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(), 
                    contentAlignment = Alignment.Center
                ) {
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
            
            // Visible Input Area with Dedicated File & Image Buttons
            InputArea(
                text = inputText,
                attachment = attachmentDraft,
                onTextChange = { inputText = it },
                onAttachFileClick = { fileLauncher.launch(arrayOf("*/*")) },
                onAttachImageClick = { photoLauncher.launch("image/*") },
                onRemoveAttachment = { viewModel.clearAttachment() },
                onSend = {
                    if (inputText.isNotBlank() || attachmentDraft != null) {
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
            IconButton(onClick = onOpenDrawer, modifier = Modifier.testTag("menu_button")) {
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
                    text = modelName,
                    color = CoolGrey,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
            
            Spacer(modifier = Modifier.width(48.dp))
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
            modifier = Modifier.widthIn(max = 320.dp),
            backgroundColor = bgColor,
            borderColor = borderColor,
            shape = RoundedCornerShape(8.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                // Display attachment tag/preview if present on message
                if (message.attachmentName != null) {
                    Surface(
                        color = GlassMedium,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val icon = if (message.attachmentType == "PHOTO") Icons.Default.Image else Icons.Default.Description
                            Icon(icon, contentDescription = "Attachment", tint = IcyBlue, modifier = Modifier.size(18.dp))
                            Text(
                                text = message.attachmentName,
                                color = SoftWhite,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Image preview for photos
                    if (message.attachmentType == "PHOTO" && message.attachmentUri != null) {
                        AsyncImage(
                            model = message.attachmentUri,
                            contentDescription = "Attached photo",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .padding(bottom = 8.dp),
                            contentScale = ContentScale.Crop
                        )
                    }
                }

                if (message.isGenerating && message.text.isEmpty()) {
                    Text(
                        text = "LocalMind is thinking...",
                        color = IcyBlue.copy(alpha = 0.7f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    Text(
                        text = message.text,
                        color = SoftWhite,
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InputArea(
    text: String,
    attachment: AttachmentDraft?,
    onTextChange: (String) -> Unit,
    onAttachFileClick: () -> Unit,
    onAttachImageClick: () -> Unit,
    onRemoveAttachment: () -> Unit,
    onSend: () -> Unit
) {
    var showAttachmentMenu by remember { mutableStateOf(false) }

    GlassPanel(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
            // Attachment preview card in input area
            if (attachment != null) {
                Surface(
                    color = GlassDark,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                val icon = if (attachment.type == AttachmentType.PHOTO) Icons.Default.Image else Icons.Default.Description
                                Icon(icon, contentDescription = "Attached file", tint = IcyBlue)
                                
                                Column {
                                    Text(
                                        text = attachment.name,
                                        color = SoftWhite,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1
                                    )
                                    val sizeKB = attachment.size / 1024f
                                    Text(
                                        text = if (sizeKB > 1024) String.format(Locale.US, "%.1f MB", sizeKB / 1024f) else String.format(Locale.US, "%.1f KB", sizeKB),
                                        color = CoolGrey,
                                        fontSize = 11.sp
                                    )
                                }
                            }

                            IconButton(
                                onClick = onRemoveAttachment, 
                                modifier = Modifier.size(28.dp).testTag("remove_attachment_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Remove attachment", tint = CoolGrey)
                            }
                        }

                        // Preview for photo attachment in draft
                        if (attachment.type == AttachmentType.PHOTO) {
                            AsyncImage(
                                model = attachment.uri,
                                contentDescription = "Selected photo preview",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(6.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }

                        // Warning message if unsupported file or photo with text-only model
                        if (attachment.isUnsupported && attachment.errorMessage != null) {
                            Text(
                                text = attachment.errorMessage,
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            // Visible Composer Row: [TextField with leading + and trailing Send]
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Text Message Input with leading + button
                TextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier
                        .weight(1f)
                        .background(Color.Transparent)
                        .testTag("message_input"),
                    placeholder = { Text("Ask anything...", color = CoolGrey) },
                    leadingIcon = {
                        Box {
                            IconButton(
                                onClick = { showAttachmentMenu = true },
                                modifier = Modifier.testTag("attach_button")
                            ) {
                                Icon(
                                    Icons.Default.Add, 
                                    contentDescription = "Attach", 
                                    tint = IcyBlue
                                )
                            }
                            
                            DropdownMenu(
                                expanded = showAttachmentMenu,
                                onDismissRequest = { showAttachmentMenu = false },
                                modifier = Modifier.background(GlassDark)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Upload Image", color = SoftWhite) },
                                    onClick = {
                                        showAttachmentMenu = false
                                        onAttachImageClick()
                                    },
                                    leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, tint = IcyBlue) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Upload File", color = SoftWhite) },
                                    onClick = {
                                        showAttachmentMenu = false
                                        onAttachFileClick()
                                    },
                                    leadingIcon = { Icon(Icons.Default.Description, contentDescription = null, tint = IcyBlue) }
                                )
                            }
                        }
                    },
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
                
                // Send Button
                IconButton(
                    onClick = onSend,
                    modifier = Modifier.testTag("send_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send, 
                        contentDescription = "Send", 
                        tint = IcyBlue
                    )
                }
            }
        }
    }
}

@Composable
fun SidebarContent(
    conversations: List<ConversationEntity>,
    onNewChat: () -> Unit,
    onLoadChat: (Long) -> Unit,
    onDeleteChat: (Long) -> Unit,
    onClearAll: () -> Unit,
    onNavigateToDownloads: () -> Unit,
    onNavigateToDownloadManager: () -> Unit,
    onCloseDrawer: () -> Unit
) {
    // Grouping conversations
    val calendar = java.util.Calendar.getInstance()
    val now = calendar.timeInMillis
    
    // Set to start of today
    calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
    calendar.set(java.util.Calendar.MINUTE, 0)
    calendar.set(java.util.Calendar.SECOND, 0)
    calendar.set(java.util.Calendar.MILLISECOND, 0)
    val startOfToday = calendar.timeInMillis
    
    // Set to start of yesterday
    calendar.add(java.util.Calendar.DAY_OF_YEAR, -1)
    val startOfYesterday = calendar.timeInMillis

    val todayChats = mutableListOf<ConversationEntity>()
    val yesterdayChats = mutableListOf<ConversationEntity>()
    val previousChats = mutableListOf<ConversationEntity>()

    conversations.sortedByDescending { it.timestamp }.forEach { conv ->
        if (conv.timestamp >= startOfToday) {
            todayChats.add(conv)
        } else if (conv.timestamp >= startOfYesterday) {
            yesterdayChats.add(conv)
        } else {
            previousChats.add(conv)
        }
    }

    GlassPanel(
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .padding(vertical = 16.dp, horizontal = 8.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            // Branding and New Chat
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "LocalMind AI",
                    color = SoftWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onNewChat,
                modifier = Modifier.fillMaxWidth().testTag("new_chat_button"),
                colors = ButtonDefaults.buttonColors(containerColor = GlassMedium)
            ) {
                Icon(Icons.Default.Add, contentDescription = "New Chat", tint = SoftWhite)
                Spacer(modifier = Modifier.width(8.dp))
                Text("New Chat", color = SoftWhite)
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            Divider(color = GlassBorder)
            
            // Main Navigation
            Text(
                "Search from Hugging Face", 
                color = SoftWhite, 
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .clickable { 
                        onCloseDrawer()
                        onNavigateToDownloads() 
                    }
            )
            Text(
                "Download Models / Installed", 
                color = SoftWhite, 
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .clickable {
                        onCloseDrawer()
                        onNavigateToDownloadManager()
                    }
            )
            
            Divider(color = GlassBorder)
            Spacer(modifier = Modifier.height(8.dp))
            
            // Real Chat History
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                if (todayChats.isEmpty() && yesterdayChats.isEmpty() && previousChats.isEmpty()) {
                    item {
                        Text(
                            text = "No conversation history.",
                            color = CoolGrey,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                } else {
                    if (todayChats.isNotEmpty()) {
                        item {
                            Text(
                                text = "TODAY",
                                color = CoolGrey,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                            )
                        }
                        items(todayChats, key = { it.id }) { conv ->
                            ChatHistoryItem(conv, onLoadChat, { onDeleteChat(it) })
                        }
                    }

                    if (yesterdayChats.isNotEmpty()) {
                        item {
                            Text(
                                text = "YESTERDAY",
                                color = CoolGrey,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                            )
                        }
                        items(yesterdayChats, key = { it.id }) { conv ->
                            ChatHistoryItem(conv, onLoadChat, { onDeleteChat(it) })
                        }
                    }

                    if (previousChats.isNotEmpty()) {
                        item {
                            Text(
                                text = "PREVIOUS",
                                color = CoolGrey,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                            )
                        }
                        items(previousChats, key = { it.id }) { conv ->
                            ChatHistoryItem(conv, onLoadChat, { onDeleteChat(it) })
                        }
                    }
                }
            }
            
            if (conversations.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Divider(color = GlassBorder)
                var showClearDialog by remember { mutableStateOf(false) }
                
                Text(
                    text = "Clear All History",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showClearDialog = true }
                        .padding(vertical = 12.dp)
                )

                if (showClearDialog) {
                    AlertDialog(
                        onDismissRequest = { showClearDialog = false },
                        containerColor = GlassDark,
                        title = { Text("Clear all chat history?", color = SoftWhite) },
                        text = { Text("All conversations and messages will be permanently deleted. This action cannot be undone.", color = CoolGrey) },
                        confirmButton = {
                            TextButton(onClick = { 
                                onClearAll()
                                showClearDialog = false 
                            }) {
                                Text("Clear All", color = MaterialTheme.colorScheme.error)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showClearDialog = false }) {
                                Text("Cancel", color = IcyBlue)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun ChatHistoryItem(
    conv: ConversationEntity, 
    onClick: (Long) -> Unit,
    onDelete: (Long) -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick(conv.id) }
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = conv.title,
            color = SoftWhite,
            modifier = Modifier.weight(1f),
            maxLines = 1
        )
        
        Box {
            IconButton(
                onClick = { showMenu = true },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = "Options",
                    tint = CoolGrey,
                    modifier = Modifier.size(18.dp)
                )
            }
            
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                modifier = Modifier.background(GlassDark)
            ) {
                DropdownMenuItem(
                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        showMenu = false
                        showDeleteDialog = true
                    }
                )
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = GlassDark,
            title = { Text("Delete conversation?", color = SoftWhite) },
            text = { Text("This conversation and its messages will be permanently deleted.", color = CoolGrey) },
            confirmButton = {
                TextButton(onClick = { 
                    onDelete(conv.id)
                    showDeleteDialog = false 
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel", color = IcyBlue)
                }
            }
        )
    }
}
