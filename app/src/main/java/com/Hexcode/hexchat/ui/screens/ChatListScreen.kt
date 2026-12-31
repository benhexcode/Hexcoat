package com.Hexcode.hexchat.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Hexcode.hexchat.R
import com.Hexcode.hexchat.data.ChatRequestStatus
import com.Hexcode.hexchat.data.PrivateChat
import com.Hexcode.hexchat.firebase.FirebaseRepository
import com.Hexcode.hexchat.ui.components.EmptyState
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ChatListScreen(
    myUsername: String,
    repository: FirebaseRepository,
    onOpenChat: (PrivateChat) -> Unit,
    onNewChat: () -> Unit
) {
    var chats by remember { mutableStateOf<List<PrivateChat>>(emptyList()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(myUsername) {
        repository.observeMyChats(myUsername).collectLatest { chats = it }
    }

    val incoming = chats.filter { it.status == ChatRequestStatus.PENDING && !it.iInitiated }
    val others = chats.filter { !(it.status == ChatRequestStatus.PENDING && !it.iInitiated) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = onNewChat) {
                Icon(Icons.Filled.Add, contentDescription = null)
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (incoming.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.incoming_requests_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)
                )
                incoming.forEach { chat ->
                    IncomingRequestRow(
                        chat = chat,
                        onAccept = {
                            scope.launch {
                                repository.respondToChatRequest(chat.chatId, true)
                                onOpenChat(chat.copy(status = ChatRequestStatus.ACCEPTED))
                            }
                        },
                        onDecline = {
                            scope.launch { repository.respondToChatRequest(chat.chatId, false) }
                        }
                    )
                }
                HorizontalDivider()
            }

            if (others.isEmpty() && incoming.isEmpty()) {
                EmptyState(stringResource(R.string.chats_empty))
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(others, key = { it.chatId }) { chat ->
                        ChatListRow(chat = chat, onClick = { onOpenChat(chat) })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun IncomingRequestRow(chat: PrivateChat, onAccept: () -> Unit, onDecline: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp, 8.dp)) {
        Text(stringResource(R.string.request_pending_banner, chat.peerUsername))
        Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAccept) { Text(stringResource(R.string.request_accept)) }
            OutlinedButton(onClick = onDecline) { Text(stringResource(R.string.request_decline)) }
        }
    }
}

@Composable
private fun ChatListRow(chat: PrivateChat, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = chat.peerUsername.take(1).uppercase(),
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
            Text(chat.peerUsername, style = MaterialTheme.typography.titleMedium)
            val subtitle = when (chat.status) {
                ChatRequestStatus.PENDING -> stringResource(R.string.chat_status_waiting)
                ChatRequestStatus.ACCEPTED -> chat.lastMessagePreview.ifEmpty { stringResource(R.string.chat_status_connected) }
                ChatRequestStatus.DECLINED -> stringResource(R.string.request_decline)
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
