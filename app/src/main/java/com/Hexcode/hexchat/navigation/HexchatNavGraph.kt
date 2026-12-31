package com.Hexcode.hexchat.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.Hexcode.hexchat.AppContainer
import com.Hexcode.hexchat.R
import com.Hexcode.hexchat.data.PrivateChat
import com.Hexcode.hexchat.ui.screens.ChatListScreen
import com.Hexcode.hexchat.ui.screens.NewChatScreen
import com.Hexcode.hexchat.ui.screens.OnboardingScreen
import com.Hexcode.hexchat.ui.screens.PrivateChatScreen
import com.Hexcode.hexchat.ui.screens.PublicScreen
import com.Hexcode.hexchat.ui.screens.SettingsScreen
import kotlinx.coroutines.flow.first

private object Routes {
    const val ONBOARDING = "onboarding"
    const val MAIN = "main"
    const val NEW_CHAT = "new_chat"
    const val PRIVATE_CHAT = "private_chat/{chatId}/{peer}/{caller}"
    fun privateChat(chatId: String, peer: String, caller: Boolean) = "private_chat/$chatId/$peer/$caller"
}

@Composable
fun HexchatApp(container: AppContainer, darkTheme: Boolean, onDarkThemeChanged: (Boolean) -> Unit) {
    val navController = rememberNavController()
    var username by remember { mutableStateOf<String?>(null) }
    var checkedOnboarding by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        username = container.userPreferences.usernameFlow.first()
        checkedOnboarding = true
    }

    if (!checkedOnboarding) return

    NavHost(
        navController = navController,
        startDestination = if (username == null) Routes.ONBOARDING else Routes.MAIN
    ) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(userPreferences = container.userPreferences) { newName ->
                username = newName
                navController.navigate(Routes.MAIN) {
                    popUpTo(Routes.ONBOARDING) { inclusive = true }
                }
            }
        }

        composable(Routes.MAIN) {
            username?.let { myName ->
                MainScaffold(
                    myUsername = myName,
                    container = container,
                    darkTheme = darkTheme,
                    onDarkThemeChanged = onDarkThemeChanged,
                    onOpenChat = { chat ->
                        navController.navigate(Routes.privateChat(chat.chatId, chat.peerUsername, chat.iInitiated))
                    },
                    onNewChat = { navController.navigate(Routes.NEW_CHAT) }
                )
            }
        }

        composable(Routes.NEW_CHAT) {
            username?.let { myName ->
                NewChatScreen(
                    myUsername = myName,
                    repository = container.firebaseRepository,
                    onBack = { navController.popBackStack() },
                    onRequestSent = { navController.popBackStack() }
                )
            }
        }

        composable(
            route = Routes.PRIVATE_CHAT,
            arguments = listOf(
                navArgument("chatId") { type = NavType.StringType },
                navArgument("peer") { type = NavType.StringType },
                navArgument("caller") { type = NavType.BoolType }
            )
        ) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId") ?: return@composable
            val peer = backStackEntry.arguments?.getString("peer") ?: return@composable
            val caller = backStackEntry.arguments?.getBoolean("caller") ?: true
            username?.let { myName ->
                PrivateChatScreen(
                    chatId = chatId,
                    peerUsername = peer,
                    myUsername = myName,
                    iAmCaller = caller,
                    repository = container.firebaseRepository,
                    database = container.messageDatabase,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

@Composable
private fun MainScaffold(
    myUsername: String,
    container: AppContainer,
    darkTheme: Boolean,
    onDarkThemeChanged: (Boolean) -> Unit,
    onOpenChat: (PrivateChat) -> Unit,
    onNewChat: () -> Unit
) {
    var tab by remember { mutableStateOf(0) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Chat, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_chats)) }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Filled.Public, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_public)) }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_settings)) }
                )
            }
        }
    ) { padding ->
        androidx.compose.foundation.layout.Box(
            modifier = androidx.compose.ui.Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            when (tab) {
                0 -> ChatListScreen(
                    myUsername = myUsername,
                    repository = container.firebaseRepository,
                    onOpenChat = onOpenChat,
                    onNewChat = onNewChat
                )
                1 -> PublicScreen(myUsername = myUsername, repository = container.firebaseRepository)
                else -> SettingsScreen(
                    myUsername = myUsername,
                    userPreferences = container.userPreferences,
                    database = container.messageDatabase,
                    darkTheme = darkTheme,
                    onDarkThemeChanged = onDarkThemeChanged
                )
            }
        }
    }
}
