package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.navigation.ChatScreen
import com.example.navigation.DownloadModelsScreen
import com.example.navigation.WelcomeScreen
import com.example.navigation.DownloadManagerScreen
import com.example.ui.screens.ChatScreenComposable
import com.example.ui.screens.DownloadModelsScreenComposable
import com.example.ui.screens.WelcomeScreenComposable
import com.example.ui.theme.LocalMindAITheme
import com.example.ui.screens.DownloadManagerScreenComposable
import android.util.Log

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LocalMindAITheme {
                val navController = rememberNavController()

                Box(modifier = Modifier.fillMaxSize()) {
                    // Universal background
                    val bgId = resources.getIdentifier("custom_bg", "drawable", packageName)
                    if (bgId != 0) {
                        Image(
                            painter = painterResource(id = bgId),
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().blur(radius = 6.dp)
                        )
                    } else {
                         // Fallback background
                        Box(modifier = Modifier.fillMaxSize().background(com.example.ui.theme.MidnightNavy))
                    }

                    NavHost(
                        navController = navController,
                        startDestination = WelcomeScreen
                    ) {
                        composable<WelcomeScreen> {
                            WelcomeScreenComposable(
                                onNavigateToChat = { navController.navigate(ChatScreen) {
                                    popUpTo(WelcomeScreen) { inclusive = true }
                                } }
                            )
                        }
                        composable<ChatScreen> {
                            ChatScreenComposable(
                                onNavigateToDownloads = { navController.navigate(DownloadModelsScreen) },
                                onNavigateToDownloadManager = { navController.navigate(DownloadManagerScreen) }
                            )
                        }
                        composable<DownloadModelsScreen> {
                            DownloadModelsScreenComposable(
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable<DownloadManagerScreen> {
                            DownloadManagerScreenComposable(
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}
