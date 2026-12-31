package com.Hexcode.hexchat.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Hexcode.hexchat.R
import com.Hexcode.hexchat.data.DepoFile
import com.Hexcode.hexchat.data.PublicMessage
import com.Hexcode.hexchat.firebase.FirebaseRepository
import com.Hexcode.hexchat.ui.components.EmptyState
import com.Hexcode.hexchat.webrtc.PublicFileMesh
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun PublicScreen(myUsername: String, repository: FirebaseRepository) {
    var tab by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.public_chat_tab)) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.public_depo_tab)) })
        }
        if (tab == 0) PublicChatTab(myUsername, repository) else PublicDepoTab(myUsername, repository)
    }
}

@Composable
private fun PublicChatTab(myUsername: String, repository: FirebaseRepository) {
    var messages by remember { mutableStateOf<List<PublicMessage>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        repository.observePublicMessages().collectLatest { messages = it }
    }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Scaffold(
        bottomBar = {
            Row(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text(stringResource(R.string.message_input_hint)) },
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    val text = input.trim()
                    if (text.isNotEmpty()) {
                        scope.launch { repository.sendPublicMessage(myUsername, text) }
                        input = ""
                    }
                }) {
                    Icon(Icons.Filled.Send, contentDescription = null)
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Text(
                text = stringResource(R.string.public_chat_hint),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(12.dp, 4.dp)
            )
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(messages, key = { it.id }) { message ->
                    PublicMessageRow(message, isMine = message.username == myUsername)
                }
            }
        }
    }
}

@Composable
private fun PublicMessageRow(message: PublicMessage, isMine: Boolean) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text(
            text = message.username,
            style = MaterialTheme.typography.labelMedium,
            color = if (isMine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
        )
        Text(text = message.text)
    }
}

@Composable
private fun PublicDepoTab(myUsername: String, repository: FirebaseRepository) {
    var files by remember { mutableStateOf<List<DepoFile>>(emptyList()) }
    var onlineCount by remember { mutableStateOf(0) }
    val context = LocalContext.current
    // Depo tab talks to Firestore (presence/signaling only) and to WebRTC
    // callbacks; neither should ever be able to crash the whole app - an
    // uncaught exception here is logged and swallowed instead.
    val exceptionHandler = remember {
        CoroutineExceptionHandler { _, e ->
            android.util.Log.e("HexchatDepo", "Depo mesh error, ignoring", e)
        }
    }
    val scope = remember { kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + exceptionHandler) }

    val mesh = remember {
        PublicFileMesh(
            context = context,
            myUsername = myUsername,
            repository = repository,
            scope = scope,
            onFileReceived = { file -> files = files + file },
            onPeerCountChanged = { onlineCount = it }
        )
    }

    DisposableEffect(Unit) {
        mesh.start()
        onDispose {
            mesh.stop()
            scope.cancel()
        }
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } ?: return@launch
            val name = queryFileName(context, uri) ?: "dosya"
            val sent = mesh.broadcastFile(name, bytes)
            files = files + sent
        }
    }

    Scaffold(
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Text(
                    text = stringResource(R.string.depo_peers_online, onlineCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                androidx.compose.material3.Button(
                    onClick = { pickFile.launch("*/*") },
                    enabled = onlineCount > 0,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.AttachFile, contentDescription = null)
                    Text(" " + stringResource(R.string.depo_upload))
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Text(
                text = stringResource(R.string.depo_live_notice),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(12.dp, 8.dp)
            )
            if (files.isEmpty()) {
                EmptyState(stringResource(R.string.depo_empty))
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(files, key = { it.id }) { file ->
                        DepoFileRow(file)
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun DepoFileRow(file: DepoFile) {
    val context = LocalContext.current
    val formatter = remember { SimpleDateFormat("d MMM HH:mm", Locale.getDefault()) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp, 10.dp)
            .let { base ->
                if (file.localUri != null) base.openFileOnClick(context, file.localUri) else base
            },
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(file.fileName, style = MaterialTheme.typography.titleSmall)
            val who = if (file.isMine) stringResource(R.string.depo_you) else file.sender
            val receivedSuffix = if (!file.isMine) stringResource(R.string.depo_received_suffix) else ""
            Text(
                "$who · ${formatSize(file.sizeBytes)} · ${formatter.format(java.util.Date(file.timestamp))}$receivedSuffix",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatSize(bytes: Long): String {
    val kb = bytes / 1024.0
    return if (kb < 1024) "%.0f KB".format(kb) else "%.1f MB".format(kb / 1024.0)
}

private fun queryFileName(context: android.content.Context, uri: Uri): String? {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && nameIndex >= 0) return cursor.getString(nameIndex)
    }
    return uri.lastPathSegment
}

private fun Modifier.openFileOnClick(context: android.content.Context, path: String): Modifier =
    this.then(
        Modifier.clickable {
            try {
                val file = java.io.File(path)
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    context, "${context.packageName}.fileprovider", file
                )
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, context.contentResolver.getType(uri) ?: "*/*")
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                // No app can open this file type - silently ignore, the file is still saved locally.
            }
        }
    )
