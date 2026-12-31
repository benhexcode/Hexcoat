package com.Hexcode.hexchat.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "hexchat_prefs")

/** Stores only the chosen nickname and a UI preference locally on the device.
 *  No account, no phone number, no email is ever collected. */
class UserPreferences(private val context: Context) {

    private val usernameKey = stringPreferencesKey("username")
    private val darkThemeKey = booleanPreferencesKey("dark_theme")

    val usernameFlow: Flow<String?> = context.dataStore.data.map { it[usernameKey] }
    val darkThemeFlow: Flow<Boolean?> = context.dataStore.data.map { it[darkThemeKey] }

    suspend fun getUsernameOnce(): String? = usernameFlow.first()

    suspend fun setUsername(username: String) {
        context.dataStore.edit { it[usernameKey] = username }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[darkThemeKey] = enabled }
    }
}
