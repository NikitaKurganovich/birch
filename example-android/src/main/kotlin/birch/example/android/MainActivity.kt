package birch.example.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import birch.android.BirchView
import birch.example.samples.DemoSelection

/**
 * Hosts the Birch UI inside a regular Jetpack Compose tree: [BirchView] subcomposes
 * the shared demo gallery into a Birch node tree, then mirrors it into Compose UI.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                BirchView {
                    DemoSelection()
                }
            }
        }
    }
}
