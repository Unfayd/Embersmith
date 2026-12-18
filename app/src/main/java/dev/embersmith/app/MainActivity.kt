package dev.embersmith.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.embersmith.app.ui.nav.EmbersmithNav
import dev.embersmith.app.ui.theme.EmbersmithTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            EmbersmithTheme {
                EmbersmithNav()
            }
        }
    }
}
