package com.localmind.departmentai.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.localmind.departmentai.LocalMindApp
import com.localmind.departmentai.domain.model.AppColorTheme
import com.localmind.departmentai.ui.auth.UserLoginScreen
import com.localmind.departmentai.ui.chat.ChatScreen
import com.localmind.departmentai.ui.chat.ChatViewModel
import com.localmind.departmentai.ui.documents.DocumentsScreen
import com.localmind.departmentai.ui.documents.DocumentsViewModel
import com.localmind.departmentai.ui.settings.SettingsScreen
import com.localmind.departmentai.ui.settings.SettingsViewModel
import com.localmind.departmentai.ui.theme.LinearTheme

enum class LocalMindDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    CHAT("chat", "Chat", Icons.Outlined.ChatBubbleOutline),
    DOCUMENTS("documents", "Documents", Icons.Outlined.Description),
    SETTINGS("settings", "Settings", Icons.Outlined.Settings)
}

@Suppress("UNCHECKED_CAST")
private fun viewModelFactory(
    app: LocalMindApp,
    onThemeChanged: (AppColorTheme) -> Unit
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(ChatViewModel::class.java) -> ChatViewModel(app) as T
        modelClass.isAssignableFrom(DocumentsViewModel::class.java) -> DocumentsViewModel(app) as T
        modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(app, onThemeChanged) as T
        else -> error("Unknown ViewModel class: ${modelClass.name}")
    }
}

@Composable
fun LocalMindNavGraph(
    app: LocalMindApp,
    onThemeChanged: (AppColorTheme) -> Unit
) {
    val managedUsers by app.userAuthManager.users.collectAsStateWithLifecycle()
    val currentUser by app.userAuthManager.currentUser.collectAsStateWithLifecycle()
    if (managedUsers.isNotEmpty() && currentUser == null) {
        UserLoginScreen(app = app)
        return
    }

    val tokens = LinearTheme.tokens
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: LocalMindDestination.CHAT.route

    val factory = viewModelFactory(app, onThemeChanged)
    val chatViewModel: ChatViewModel = viewModel(factory = factory)
    val documentsViewModel: DocumentsViewModel = viewModel(factory = factory)
    val settingsViewModel: SettingsViewModel = viewModel(factory = factory)

    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Scaffold(
        containerColor = tokens.background,
        bottomBar = {
            if (!imeVisible) {
                Column(modifier = Modifier.background(tokens.surface)) {
                    HorizontalDivider(thickness = 1.dp, color = tokens.border)
                    NavigationBar(
                        containerColor = tokens.surface,
                        tonalElevation = 0.dp
                    ) {
                        LocalMindDestination.entries.forEach { dest ->
                            NavigationBarItem(
                                selected = currentRoute == dest.route,
                                onClick = {
                                    if (currentRoute != dest.route) {
                                        navController.navigate(dest.route) {
                                            popUpTo(LocalMindDestination.CHAT.route) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = tokens.text,
                                    selectedTextColor = tokens.text,
                                    unselectedIconColor = tokens.textMuted,
                                    unselectedTextColor = tokens.textMuted,
                                    indicatorColor = tokens.interactive
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = LocalMindDestination.CHAT.route,
            modifier = Modifier.padding(padding)
        ) {
            composable(LocalMindDestination.CHAT.route) {
                ChatScreen(
                    viewModel = chatViewModel,
                    onNavigateToSettings = {
                        navController.navigate(LocalMindDestination.SETTINGS.route) {
                            popUpTo(LocalMindDestination.CHAT.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable(LocalMindDestination.DOCUMENTS.route) {
                DocumentsScreen(documentsViewModel)
            }
            composable(LocalMindDestination.SETTINGS.route) {
                SettingsScreen(viewModel = settingsViewModel)
            }
        }
    }
}
