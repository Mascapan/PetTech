package cl.pettech.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.pettech.app.data.access.AccessAlerts
import cl.pettech.app.ui.navigation.PetTechRoot
import cl.pettech.app.ui.theme.PetTechTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AccessAlerts.handleIntent(intent)
        val container = (application as PetTechApp).container
        setContent {
            val theme by container.themeStore.theme.collectAsStateWithLifecycle()
            PetTechTheme(appTheme = theme) {
                PetTechRoot(sessionManager = container.sessionManager)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        AccessAlerts.handleIntent(intent)
    }
}
