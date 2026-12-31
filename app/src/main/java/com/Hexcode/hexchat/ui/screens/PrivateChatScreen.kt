package com.Hexcode.hexchat.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Hexcode.hexchat.R
import com.Hexcode.hexchat.data.MessageDatabase
import com.Hexcode.hexchat.firebase.FirebaseRepository
import com.Hexcode.hexchat.ui.components.MessageBubble
import com.Hexcode.hexchat.webrtc.ConnectionState
import com.Hexcode.hexchat.webrtc.PrivateChatSession
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PrivateChatScreen(
    chatId: String,
    peerUsername: String,
    myUsername: String,
    iAmCaller: Boolean,
    repository: FirebaseRepository,
    database: MessageDatabase,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var messages by remember { mutableStateOf(database.getMessages(chatId)) }
    var connectionState by remember { mutableStateOf(ConnectionState.CONNECTING) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    val exceptionHandler = remember {
        CoroutineExceptionHandler { _, e ->
            android.util.Log.e("HexchatChat", "Private chat signaling error, ignoring", e)
        }
    }
    val scope = remember { CoroutineScope(SupervisorJob() + exceptionHandler) }

    val session = remember {
        PrivateChatSession(
            context = context,
            chatId = chatId,
            myUsername = myUsername,
            peerUsername = peerUsername,
            iAmCaller = iAmCaller,
            repository = repository,
            database = database,
            scope = scope,
            onMessage = { messages = database.getMessages(chatId) },
            onMessageDeleted = { messages = database.getMessages(chatId) },
            onStateChanged = { connectionState = it }
        )
    }

    DisposableEffect(chatId) {
        session.start()
        onDispose {
            session.stop()
            scope.cancel()
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(peerUsername)
                        Text(
                            text = when (connectionState) {
                                ConnectionState.CONNECTING -> stringResource(R.string.chat_status_connecting)
                                ConnectionState.CONNECTED -> stringResource(R.string.chat_status_connected)
                                ConnectionState.DISCONNECTED -> stringResource(R.string.chat_status_waiting)
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                }
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text(stringResource(R.string.message_input_hint)) },
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    val text = input.trim()
                    if (text.isNotEmpty()) {
                        session.sendText(text)
                        input = ""
                    }
                }) {
                    Icon(Icons.Filled.Send, contentDescription = stringResource(R.string.message_send))
                }
            }
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            verticalArrangement = Arrangement.Top
        ) {
            items(messages, key = { it.id }) { message ->
                MessageBubble(message = message, onLongPress = {
                    if (message.isMine) pendingDeleteId = message.id
                })
            }
        }
    }

    pendingDeleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text(stringResource(R.string.message_delete_confirm_title)) },
            text = { Text(stringResource(R.string.message_delete_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    session.deleteMessage(id)
                    pendingDeleteId = null
                }) { Text(stringResource(R.string.message_delete_action)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) { Text("İptal") }
            }
        )
    }
}
