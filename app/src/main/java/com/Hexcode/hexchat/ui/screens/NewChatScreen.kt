package com.Hexcode.hexchat.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Hexcode.hexchat.R
import com.Hexcode.hexchat.firebase.FirebaseRepository
import kotlinx.coroutines.launch

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun NewChatScreen(
    myUsername: String,
    repository: FirebaseRepository,
    onBack: () -> Unit,
    onRequestSent: () -> Unit
) {
    var peerUsername by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.new_chat_title)) })
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            OutlinedTextField(
                value = peerUsername,
                onValueChange = { peerUsername = it.filter { c -> c.isLetterOrDigit() || c == '_' }; sent = false; error = null },
                label = { Text(stringResource(R.string.new_chat_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(8.dp))
            Button(
                onClick = {
                    val peer = peerUsername.trim()
                    if (peer.isEmpty() || peer == myUsername || sending) return@Button
                    sending = true
                    scope.launch {
                        try {
                            repository.sendChatRequest(myUsername, peer)
                            sent = true
                            onRequestSent()
                        } catch (e: Exception) {
                            error = e.message
                        } finally {
                            sending = false
                        }
                    }
                },
                enabled = peerUsername.trim().isNotEmpty() && !sending,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.new_chat_send_request))
            }
            if (sent) {
                Text(stringResource(R.string.request_sent), modifier = Modifier.padding(top = 12.dp))
            }
            error?.let {
                Text(it, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}
