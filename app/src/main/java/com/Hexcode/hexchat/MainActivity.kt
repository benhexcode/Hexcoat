package com.Hexcode.hexchat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.Hexcode.hexchat.navigation.HexchatApp
import com.Hexcode.hexchat.ui.theme.HexchatTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var container: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        container = AppContainer(this)

        lifecycleScope.launch {
            // Anonymous Firebase auth only: no email, no phone number, no name.
            // It exists purely so Firestore's security rules can tell "some app
            // install" from "the whole internet" - it carries no identity.
            container.firebaseRepository.ensureSignedIn()
        }

        setContent {
            var darkThemeOverride by remember { mutableStateOf<Boolean?>(null) }
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val effectiveDark = darkThemeOverride ?: systemDark

            androidx.compose.runtime.LaunchedEffect(Unit) {
                darkThemeOverride = container.userPreferences.darkThemeFlow.first()
            }

            HexchatTheme(darkTheme = effectiveDark) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HexchatApp(
                        container = container,
                        darkTheme = effectiveDark,
                        onDarkThemeChanged = { darkThemeOverride = it }
                    )
                }
            }
        }
    }
}
