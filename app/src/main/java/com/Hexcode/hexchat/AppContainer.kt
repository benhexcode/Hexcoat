package com.Hexcode.hexchat

import android.content.Context
import com.Hexcode.hexchat.data.MessageDatabase
import com.Hexcode.hexchat.data.UserPreferences
import com.Hexcode.hexchat.firebase.FirebaseRepository

/** Holds the handful of singletons every screen needs. Created once in
 *  MainActivity and passed down through composition - no DI framework needed
 *  for an app this size. */
class AppContainer(context: Context) {
    val userPreferences = UserPreferences(context)
    val messageDatabase = MessageDatabase(context)
    val firebaseRepository = FirebaseRepository()
}
