package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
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
import com.example.data.db.LocalModelEntity
import com.example.ui.components.GlassPanel
import com.example.ui.theme.*
import com.example.viewmodels.DownloadProgress
import com.example.viewmodels.DownloadViewModel
import java.util.Locale

@Composable
fun DownloadManagerScreenComposable(
    viewModel: DownloadViewModel = viewModel(),
    onBack: () -> Unit
) {
    val localModels by viewModel.localModels.collectAsState(initial = emptyList())
    val progresses by viewModel.downloadProgresses.collectAsState()
    val selectedModelId by viewModel.selectedModelId.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SoftWhite)
            }
            Spacer(modifier = Modifier.width(16.dp))
            Text("Downloaded Models", color = SoftWhite, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }
        
        if (localModels.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No models installed.\n\nDownload a compatible GGUF model from Hugging Face to start using LocalMind AI offline.",
                    color = CoolGrey,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(32.dp)
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(localModels) { model ->
                    val progress = progresses[model.downloadId]
                    val isSelected = model.id == selectedModelId
                    DownloadCard(
                        model = model,
                        progress = progress,
                        isSelected = isSelected,
                        onSelect = { viewModel.selectModel(model.id) },
                        onDelete = { viewModel.deleteModel(model.id, model.downloadId) }
                    )
                }
            }
        }
    }
}

@Composable
fun DownloadCard(
    model: LocalModelEntity,
    progress: DownloadProgress?,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    GlassPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        borderColor = if (isSelected) IcyBlue.copy(alpha = 0.8f) else GlassBorder
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(model.name, color = SoftWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        if (isSelected) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "(Active)",
                                color = IcyBlue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (model.quantization.isNotEmpty() && model.quantization != "Unknown") {
                        Text(model.quantization, color = IcyBlue.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                
                when (model.status) {
                    "READY" -> Text("Ready", color = IcyBlue, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    "IMPORTING" -> Text("Importing", color = IcyBlue, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    "VALIDATING" -> Text("Validating", color = IcyBlue, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    "ERROR" -> Text("Failed", color = MaterialTheme.colorScheme.error, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    else -> {
                        if (progress != null && progress.totalBytes > 0) {
                            val percentage = (progress.downloadedBytes.toFloat() / progress.totalBytes.toFloat()) * 100f
                            Text(String.format(Locale.US, "%.0f%%", percentage), color = IcyBlue, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(12.dp))
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val statusText = when (model.status) {
                    "IMPORTING" -> "Copying to app private storage..."
                    "VALIDATING" -> "Validating GGUF container..."
                    "READY" -> if (isSelected) "Active for Chat" else "Ready for offline AI"
                    "ERROR" -> "Download or verification failed"
                    else -> progress?.statusStr ?: "Downloading..."
                }
                Text(statusText, color = if (model.status == "ERROR") MaterialTheme.colorScheme.error else CoolGrey, fontSize = 12.sp)
                
                if (model.status == "READY" && model.fileSize > 0) {
                    val sizeMB = model.fileSize / (1024 * 1024f)
                    if (sizeMB >= 1024f) {
                        Text(String.format(Locale.US, "%.2f GB", sizeMB / 1024f), color = CoolGrey, fontSize = 12.sp)
                    } else {
                        Text(String.format(Locale.US, "%.1f MB", sizeMB), color = CoolGrey, fontSize = 12.sp)
                    }
                } else if (progress != null && progress.totalBytes > 0) {
                    val downloadedMB = progress.downloadedBytes / (1024 * 1024f)
                    val totalMB = progress.totalBytes / (1024 * 1024f)
                    Text(String.format(Locale.US, "%.1f MB / %.1f MB", downloadedMB, totalMB), color = CoolGrey, fontSize = 12.sp)
                } else {
                    Text(model.filename, color = CoolGrey, fontSize = 12.sp)
                }
            }
            
            if (model.status == "DOWNLOADING" && progress != null && progress.totalBytes > 0 && progress.statusStr != "Complete") {
                Spacer(modifier = Modifier.height(8.dp))
                val progressFloat = (progress.downloadedBytes.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progressFloat },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                    color = IcyBlue,
                    trackColor = GlassDark
                )
            } else if (model.status == "IMPORTING" || model.status == "VALIDATING") {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                    color = IcyBlue,
                    trackColor = GlassDark
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (model.status == "READY") {
                    if (isSelected) {
                        OutlinedButton(
                            onClick = {},
                            enabled = false,
                            colors = ButtonDefaults.outlinedButtonColors(disabledContentColor = IcyBlue),
                            border = androidx.compose.foundation.BorderStroke(1.dp, IcyBlue)
                        ) {
                            Text("Active Model")
                        }
                    } else {
                        Button(
                            onClick = onSelect,
                            colors = ButtonDefaults.buttonColors(containerColor = IcyBlue, contentColor = Color(0xFF0F172A))
                        ) {
                            Text("Select Model")
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = CoolGrey)
                }
            }
        }
    }
}
