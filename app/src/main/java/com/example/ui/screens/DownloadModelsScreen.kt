package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.HFModel
import com.example.ui.components.GlassPanel
import com.example.ui.theme.*
import com.example.viewmodels.DownloadViewModel
import com.example.viewmodels.ImportState
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadModelsScreenComposable(
    viewModel: DownloadViewModel = viewModel(),
    onBack: () -> Unit
) {
    val searchResults by viewModel.searchResults.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val isLoadingFiles by viewModel.isLoadingFiles.collectAsState()
    val selectedModelFiles by viewModel.selectedModelFiles.collectAsState()
    val selectedModelName by viewModel.selectedModelName.collectAsState()
    val importState by viewModel.importState.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.handleLocalFileSelection(it) }
    }

    // Debounce search
    LaunchedEffect(searchQuery) {
        delay(500)
        viewModel.searchModels(searchQuery)
    }

    // Import Dialogs
    when (val state = importState) {
        is ImportState.Validating -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = MidnightNavy,
                title = { Text("Validating File...", color = SoftWhite) },
                text = { CircularProgressIndicator(color = IcyBlue) },
                confirmButton = {}
            )
        }
        is ImportState.Confirmation -> {
            AlertDialog(
                onDismissRequest = { viewModel.cancelImport() },
                containerColor = MidnightNavy,
                title = { Text("Import Model", color = SoftWhite, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Name: ${state.name}", color = SoftWhite, fontSize = 14.sp)
                        Text(String.format(Locale.US, "Size: %.2f GB", state.size / (1024f * 1024f * 1024f)), color = SoftWhite, fontSize = 14.sp)
                        
                        if (!state.isGguf) {
                            Text("Warning: File does not have a valid GGUF header. It may not work.", color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
                        } else {
                            Text("Format: Valid GGUF", color = IcyBlue, fontSize = 14.sp)
                        }
                        
                        if (!state.storageOk) {
                            Text("Error: Not enough device storage.", color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { viewModel.confirmImport(state.uri, state.name, state.size) },
                        enabled = state.storageOk,
                        colors = ButtonDefaults.buttonColors(containerColor = IcyBlue, contentColor = MidnightNavy)
                    ) {
                        Text("Import")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.cancelImport() }) {
                        Text("Cancel", color = CoolGrey)
                    }
                }
            )
        }
        is ImportState.Importing -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = MidnightNavy,
                title = { Text("Importing Model...", color = SoftWhite) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        val progress = if (state.totalBytes > 0) state.copiedBytes.toFloat() / state.totalBytes.toFloat() else 0f
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                            color = IcyBlue,
                            trackColor = GlassDark
                        )
                        val copiedMB = state.copiedBytes / (1024f * 1024f)
                        val totalMB = state.totalBytes / (1024f * 1024f)
                        Text(String.format(Locale.US, "%.1f MB / %.1f MB", copiedMB, totalMB), color = CoolGrey)
                    }
                },
                confirmButton = {}
            )
        }
        is ImportState.Error -> {
            AlertDialog(
                onDismissRequest = { viewModel.cancelImport() },
                containerColor = MidnightNavy,
                title = { Text("Failed", color = MaterialTheme.colorScheme.error) },
                text = { Text(state.message, color = SoftWhite) },
                confirmButton = {
                    TextButton(onClick = { viewModel.cancelImport() }) { Text("OK", color = IcyBlue) }
                }
            )
        }
        is ImportState.Success -> {
            AlertDialog(
                onDismissRequest = { viewModel.cancelImport() },
                containerColor = MidnightNavy,
                title = { Text("Success", color = IcyBlue) },
                text = { Text("Model imported successfully.", color = SoftWhite) },
                confirmButton = {
                    TextButton(onClick = { viewModel.cancelImport() }) { Text("OK", color = IcyBlue) }
                }
            )
        }
        ImportState.Idle -> {}
    }

    // Modal or Dialog for selecting file
    if (selectedModelName != null) {
        AlertDialog(
            onDismissRequest = { viewModel.clearSelectedModel() },
            containerColor = MidnightNavy,
            title = { Text("Available Files", color = SoftWhite) },
            text = {
                if (isLoadingFiles) {
                    CircularProgressIndicator(color = IcyBlue)
                } else if (selectedModelFiles.isEmpty()) {
                    Text("No .gguf files found.", color = CoolGrey)
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 300.dp)
                    ) {
                        items(selectedModelFiles) { file ->
                            Text(
                                text = file,
                                color = IcyBlue,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.downloadModelFile(selectedModelName!!, file)
                                        viewModel.clearSelectedModel()
                                    }
                                    .padding(vertical = 12.dp)
                            )
                            HorizontalDivider(color = GlassBorder)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.clearSelectedModel() }) {
                    Text("Cancel", color = CoolGrey)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Top Bar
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
            Text("Download Models from Hugging Face", color = SoftWhite, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }
        
        // Search and Import Row
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassPanel(
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                TextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxSize(),
                    placeholder = { Text("Search Hugging Face...", color = CoolGrey) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = CoolGrey) },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = SoftWhite,
                    ),
                    singleLine = true
                )
            }
            
            GlassPanel(
                modifier = Modifier
                    .height(56.dp)
                    .clickable { launcher.launch(arrayOf("*/*")) },
                backgroundColor = GlassBorderHighlight.copy(alpha = 0.2f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxHeight().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Import", tint = IcyBlue)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Import GGUF", color = IcyBlue, fontWeight = FontWeight.Medium)
                }
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = IcyBlue)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(searchResults) { model ->
                    ModelCard(model, onClick = { viewModel.loadModelFiles(model.id) })
                }
            }
        }
    }
}

@Composable
fun ModelCard(model: HFModel, onClick: () -> Unit) {
    GlassPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(model.id.split("/").last(), color = SoftWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("GGUF", color = CoolGrey, fontSize = 12.sp)
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Downloads: ${model.downloads}", color = CoolGrey, fontSize = 12.sp)
                Text("Author: ${model.id.split("/").first()}", color = CoolGrey, fontSize = 12.sp)
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(containerColor = IcyBlue.copy(alpha = 0.8f)),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Select & Download", color = MidnightNavy, fontWeight = FontWeight.Bold)
            }
        }
    }
}
