package com.Hexcode.hexchat.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Hexcode.hexchat.R
import com.Hexcode.hexchat.data.MessageDatabase
import com.Hexcode.hexchat.data.UserPreferences
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    myUsername: String,
    userPreferences: UserPreferences,
    database: MessageDatabase,
    darkTheme: Boolean,
    onDarkThemeChanged: (Boolean) -> Unit
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(stringResource(R.string.settings_username), style = MaterialTheme.typography.labelMedium)
        Text(myUsername, style = MaterialTheme.typography.titleLarge)

        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.settings_theme))
            Switch(checked = darkTheme, onCheckedChange = {
                onDarkThemeChanged(it)
                scope.launch { userPreferences.setDarkTheme(it) }
            })
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

        Text(stringResource(R.string.settings_privacy_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.settings_privacy_body),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp)
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

        Text(stringResource(R.string.settings_clear_data_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.settings_clear_data_body),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
        )
        Button(onClick = { showClearConfirm = true }) {
            Text(stringResource(R.string.settings_clear_data_action))
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

        Text(
            stringResource(R.string.settings_about),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(stringResource(R.string.settings_clear_data_title)) },
            text = { Text(stringResource(R.string.settings_clear_data_body)) },
            confirmButton = {
                TextButton(onClick = {
                    database.wipeEverything()
                    showClearConfirm = false
                }) { Text(stringResource(R.string.settings_clear_data_action)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("İptal") }
            }
        )
    }
}
